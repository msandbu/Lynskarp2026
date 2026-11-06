package no.baatradar;

/**
 * Smalbånds-FM for maritim VHF-tale. 240 kS/s, signalet ligger +60 kHz over senter
 * (unngår DC-toppen til RTL-SDR). Ut: 48 kHz PCM med squelch og de-emfase.
 */
final class NfmDemodulator implements SampleSink {
    static final int FS = 240000, OFFSET = 60000, AUDIO_FS = 48000;

    interface AudioOut {
        void write(short[] pcm, int n);
    }

    private static final float DE_A = (float) (1 - Math.exp(-1.0 / (AUDIO_FS * 530e-6)));
    private static final float AUDIO_SCALE = (float) (AUDIO_FS / (2 * Math.PI * 5000.0));

    private final DecimFir fir = new DecimFir(Dsp.lowpass(101, 8500, FS), 5);
    private final AudioOut out;
    private final short[] pcm = new short[960];
    private int pcmN, ph, noiseCnt;
    private float pI = 1, pQ = 0, lastD, de, hpX, hpY, noiseAcc;
    private volatile int skip;

    /** Squelch-terskel (0 = av). Lavere = strengere. */
    volatile float squelch = 0.45f;
    volatile float volume = 1f;
    volatile boolean open;
    /** 0..1 signalkvalitet. */
    volatile float quality;
    volatile float lastNoise;

    NfmDemodulator(AudioOut out) {
        this.out = out;
    }

    /** Kalles etter ny frekvens: demp i ~80 ms. */
    void retuned() {
        open = false;
        skip = AUDIO_FS / 12;
    }

    @Override
    public void process(byte[] buf, int len) {
        final float[] u8 = Dsp.U8;
        for (int k = 0; k + 1 < len; k += 2) {
            float x = u8[buf[k] & 0xff], y = u8[buf[k + 1] & 0xff], i, q;
            switch (ph) {
                case 0: i = x; q = y; break;
                case 1: i = y; q = -x; break;
                case 2: i = -x; q = -y; break;
                default: i = -y; q = x; break;
            }
            ph = (ph + 1) & 3;
            if (!fir.push(i, q)) continue;
            float fi = fir.outI, fq = fir.outQ;
            float re = fi * pI + fq * pQ, im = fq * pI - fi * pQ;
            pI = fi;
            pQ = fq;
            float d = (float) Math.atan2(im, re);
            if (skip > 0) {
                skip--;
                noiseAcc = 0;
                noiseCnt = 0;
                lastD = d;
                emit(0);
                continue;
            }
            noiseAcc += Math.abs(d - lastD);
            lastD = d;
            if (++noiseCnt == 960) {
                float nz = noiseAcc / 960f;
                lastNoise = nz;
                noiseAcc = 0;
                noiseCnt = 0;
                float qy = 1f - (nz - 0.08f) / 0.52f;
                quality = qy < 0 ? 0 : (qy > 1 ? 1 : qy);
                float th = squelch;
                if (th <= 0) open = true;
                else if (open) open = nz < th * 1.15f;
                else open = nz < th;
            }
            float a = d * AUDIO_SCALE;
            de += DE_A * (a - de);
            float hp = de - hpX + 0.995f * hpY;
            hpX = de;
            hpY = hp;
            emit(open ? hp * volume * 4f : 0f);
        }
    }

    private void emit(float s) {
        if (s > 1f) s = 1f; else if (s < -1f) s = -1f;
        pcm[pcmN++] = (short) (s * 32000);
        if (pcmN == pcm.length) {
            if (out != null) out.write(pcm, pcmN);
            pcmN = 0;
        }
    }
}
