package no.baatradar;

/**
 * AIS-mottaker: senterfrekvens 162,000 MHz, 288 kS/s.
 * Kanal A (161,975 MHz, -25 kHz) og B (162,025 MHz, +25 kHz) demoduleres samtidig.
 */
final class AisDemodulator implements SampleSink {
    static final int FS = 288000;
    static final int CENTER_HZ = 162000000;

    interface Listener {
        /** Gyldig ramme (CRC OK). bits = AIS-meldingsbit i riktig rekkefølge. */
        void onAisMessage(byte[] bits, int nbits, char channel);
    }

    private final float[] cosT = new float[288], sinT = new float[288];
    private int ph;
    private final DecimFir firA, firB;
    private final Channel chA, chB;

    AisDemodulator(Listener l) {
        for (int i = 0; i < 288; i++) {
            double a = 2 * Math.PI * 25.0 * i / 288.0; // 25 kHz ved 288 kS/s
            cosT[i] = (float) Math.cos(a);
            sinT[i] = (float) Math.sin(a);
        }
        float[] h = Dsp.lowpass(96, 9000, FS);
        firA = new DecimFir(h, 6);
        firB = new DecimFir(h, 6);
        chA = new Channel('A', l);
        chB = new Channel('B', l);
    }

    @Override
    public void process(byte[] buf, int len) {
        final float[] u8 = Dsp.U8;
        for (int k = 0; k + 1 < len; k += 2) {
            float x = u8[buf[k] & 0xff], y = u8[buf[k + 1] & 0xff];
            float c = cosT[ph], s = sinT[ph];
            if (++ph == 288) ph = 0;
            boolean a = firA.push(x * c - y * s, x * s + y * c); // * e^{+j} : -25 kHz -> 0
            boolean b = firB.push(x * c + y * s, y * c - x * s); // * e^{-j} : +25 kHz -> 0
            if (a) chA.sample(firA.outI, firA.outQ);
            if (b) chB.sample(firB.outI, firB.outQ);
        }
    }

    /** Én AIS-kanal ved 48 kS/s (5 sampler per bit @ 9600 baud). */
    static final class Channel implements HdlcDecoder.FrameSink {
        private final char name;
        private final Listener listener;
        private final HdlcDecoder[] dec = new HdlcDecoder[5];
        private float pI = 1, pQ = 0, d1, d2, dc;
        private int cnt;
        private long lastHash;
        private int sinceLast = 1 << 30;
        private int sampleNo;

        Channel(char name, Listener l) {
            this.name = name;
            this.listener = l;
            for (int i = 0; i < 5; i++) dec[i] = new HdlcDecoder(this);
        }

        void sample(float i, float q) {
            float re = i * pI + q * pQ, im = q * pI - i * pQ;
            pI = i;
            pQ = q;
            float d = (float) Math.atan2(im, re);
            float f = (d + 2 * d1 + d2) * 0.25f;
            d2 = d1;
            d1 = d;
            float fc = f > 0.6f ? 0.6f : (f < -0.6f ? -0.6f : f);
            dc += 0.0005f * (fc - dc);
            dec[cnt].symbol((f - dc) > 0 ? 1 : 0);
            if (++cnt == 5) cnt = 0;
            sampleNo++;
            if (sinceLast < (1 << 30)) sinceLast++;
        }

        @Override
        public void frame(byte[] raw, int n) {
            if (!HdlcDecoder.crcOk(raw, n)) return;
            int m = n - 16;
            if (m <= 0 || (m & 7) != 0) return;
            byte[] out = new byte[m];
            long h = 1469598103934665603L;
            for (int j = 0; j < m; j++) {
                out[j] = raw[(j & ~7) + 7 - (j & 7)];
                h = (h ^ out[j]) * 1099511628211L;
            }
            h ^= m;
            // Samme melding fanges av flere samplingsfaser – fjern duplikater (innen ~40 ms).
            if (h == lastHash && sinceLast < 2000) return;
            lastHash = h;
            sinceLast = 0;
            listener.onAisMessage(out, m, name);
        }
    }
}
