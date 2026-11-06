package no.baatradar;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Syntetiserer AIS-signaler (GMSK, NRZI, HDLC) og VHF-tale, og sjekker at demodulatorene dekoder dem. */
public class AisSelfTest {
    static final Random rnd = new Random(42);

    public static void main(String[] a) throws Exception {
        int fails = 0;
        fails += aisTest(-25000, 0.25, 150, 'A');
        fails += aisTest(+25000, 0.25, -200, 'B');
        fails += aisTest(+25000, 0.07, 0, 'B'); // svakere signal
        fails += nmeaRoundTrip();
        fails += nfmTest();
        System.out.println(fails == 0 ? "ALLE TESTER OK" : ("FEIL: " + fails));
        if (fails != 0) System.exit(1);
    }

    static byte[] payload(String p, int fill) { return NmeaEncoder.decodePayload(p, fill); }

    static int aisTest(int offset, double amp, double ferr, char expCh) {
        final VesselStore store = new VesselStore();
        final List<String> got = new ArrayList<String>();
        AisDemodulator dem = new AisDemodulator(new AisDemodulator.Listener() {
            public void onAisMessage(byte[] bits, int n, char ch) {
                got.add(ch + ":" + AisParser.parse(bits, n, ch, store, 1000));
            }
        });
        byte[] m1 = payload("177KQJ5000G?tO`K>RA1wUbN0TKH", 0);
        byte[] m5 = payload("55?MbV02;H;s<HtKR20EHE:0@T4@Dn2222222216L961O5Gf0NSQEp6ClRp888888888880", 2);
        byte[] m18 = payload("B52K>;h00Fc>jpUlNV@ikwpUoP06", 0);
        List<Double> sig = new ArrayList<Double>();
        double[] phase = {0};
        noise(sig, 20000);
        modulate(sig, m1, offset, ferr, phase);
        noise(sig, 15000);
        modulate(sig, m5, offset, ferr, phase);
        noise(sig, 15000);
        modulate(sig, m18, offset, ferr, phase);
        noise(sig, 20000);
        byte[] iq = toU8(sig, amp, phase);
        for (int i = 0; i < iq.length; i += 16384) dem.process(iq, Math.min(16384, iq.length - i) == 16384 ? 16384 : iq.length - i);
        // NB: process() får offset 0 – kopier blokker
        got.clear();
        AisDemodulator dem2 = new AisDemodulator(new AisDemodulator.Listener() {
            public void onAisMessage(byte[] bits, int n, char ch) {
                got.add(ch + ":" + AisParser.parse(bits, n, ch, store, 1000));
            }
        });
        for (int i = 0; i < iq.length; i += 16384) {
            int n = Math.min(16384, iq.length - i);
            byte[] blk = new byte[n];
            System.arraycopy(iq, i, blk, 0, n);
            dem2.process(blk, n);
        }
        Vessel v1 = store.find(477553000), v5 = store.find(351759000), v18 = store.find(338087471);
        System.out.printf("AIS offset=%d amp=%.2f ferr=%.0f -> %s%n", offset, amp, ferr, got);
        int f = 0;
        if (v1 == null || Math.abs(v1.lat - 47.582833) > 1e-4 || Math.abs(v1.lon + 122.345833) > 1e-4) { System.out.println("  type1 FEIL"); f++; }
        else System.out.printf("  type1 OK: %d %.6f %.6f sog=%.1f%n", v1.mmsi, v1.lat, v1.lon, v1.sog);
        if (v5 == null || !"EVER DIADEM".equals(v5.name)) { System.out.println("  type5 FEIL " + (v5 == null ? null : v5.name)); f++; }
        else System.out.println("  type5 OK: " + v5.name + " / " + v5.callsign + " -> " + v5.destination + " type=" + ShipInfo.type(v5) + " " + v5.length + "x" + v5.width);
        if (v18 == null || !v18.hasPos()) { System.out.println("  type18 FEIL"); f++; }
        else System.out.printf("  type18 OK: %d %.5f %.5f sog=%.1f cog=%.1f%n", v18.mmsi, v18.lat, v18.lon, v18.sog, v18.cog);
        for (String g : got) if (g.charAt(0) != expCh) { System.out.println("  feil kanal"); f++; break; }
        return f;
    }

    static int nmeaRoundTrip() {
        byte[] m5 = payload("55?MbV02;H;s<HtKR20EHE:0@T4@Dn2222222216L961O5Gf0NSQEp6ClRp888888888880", 2);
        List<String> s = NmeaEncoder.encode(m5, m5.length, 'A');
        System.out.println("NMEA: " + s);
        List<String> s1 = NmeaEncoder.encode(payload("177KQJ5000G?tO`K>RA1wUbN0TKH", 0), 168, 'B');
        boolean ok = s1.get(0).equals("!AIVDM,1,1,,B,177KQJ5000G?tO`K>RA1wUbN0TKH,0*5C") && s.size() == 2;
        System.out.println("NMEA " + (ok ? "OK" : "FEIL ") + s1);
        return ok ? 0 : 1;
    }

    static void noise(List<Double> sig, int n) {
        for (int i = 0; i < n; i++) sig.add(Double.NaN);
    }

    /** Bygg AIS-ramme og legg frekvensforløp (Hz) inn i sig. */
    static void modulate(List<Double> sig, byte[] m, int offset, double ferr, double[] ph) {
        int n = m.length;
        List<Integer> raw = new ArrayList<Integer>();
        for (int j = 0; j < n; j += 8) for (int i = 0; i < 8; i++) raw.add((int) m[j + 7 - i]);
        int crc = 0xFFFF;
        for (int b : raw) { int x = (crc ^ b) & 1; crc >>>= 1; if (x != 0) crc ^= 0x8408; }
        int fcs = ~crc & 0xFFFF;
        for (int i = 0; i < 16; i++) raw.add((fcs >> i) & 1);
        List<Integer> bits = new ArrayList<Integer>();
        for (int i = 0; i < 24; i++) bits.add(i & 1);
        int[] flag = {0, 1, 1, 1, 1, 1, 1, 0};
        for (int b : flag) bits.add(b);
        int ones = 0;
        for (int b : raw) {
            bits.add(b);
            if (b == 1) { if (++ones == 5) { bits.add(0); ones = 0; } } else ones = 0;
        }
        for (int b : flag) bits.add(b);
        for (int i = 0; i < 8; i++) bits.add(1);
        int level = 0;
        double[] f = new double[bits.size() * 30];
        for (int k = 0; k < bits.size(); k++) {
            if (bits.get(k) == 0) level ^= 1;
            for (int s = 0; s < 30; s++) f[k * 30 + s] = level == 1 ? 2400 : -2400;
        }
        // Gauss-aktig glatting (BT~0.4)
        double[] g = new double[f.length];
        int w = 20;
        for (int i = 0; i < f.length; i++) {
            double acc = 0, ws = 0;
            for (int k = -w; k <= w; k++) {
                int j = Math.min(f.length - 1, Math.max(0, i + k));
                double wt = Math.exp(-0.5 * (k / 9.0) * (k / 9.0));
                acc += wt * f[j]; ws += wt;
            }
            g[i] = acc / ws;
        }
        for (double v : g) sig.add(v + offset + ferr);
    }

    static byte[] toU8(List<Double> sig, double amp, double[] ph) {
        byte[] out = new byte[sig.size() * 2];
        double p = 0;
        for (int i = 0; i < sig.size(); i++) {
            double f = sig.get(i);
            double I = 0.03 * rnd.nextGaussian(), Q = 0.03 * rnd.nextGaussian();
            if (!Double.isNaN(f)) {
                p += 2 * Math.PI * f / AisDemodulator.FS;
                I += amp * Math.cos(p);
                Q += amp * Math.sin(p);
            }
            out[2 * i] = q8(I);
            out[2 * i + 1] = q8(Q);
        }
        return out;
    }

    static byte q8(double v) {
        long r = Math.round(127.4 + v * 128);
        if (r < 0) r = 0; if (r > 255) r = 255;
        return (byte) r;
    }

    static int nfmTest() {
        final short[] all = new short[48000 * 2];
        final int[] pos = {0};
        NfmDemodulator d = new NfmDemodulator(new NfmDemodulator.AudioOut() {
            public void write(short[] pcm, int n) {
                int c = Math.min(n, all.length - pos[0]);
                System.arraycopy(pcm, 0, all, pos[0], c);
                pos[0] += c;
            }
        });
        int fs = NfmDemodulator.FS;
        // 0.5 s tone (1 kHz, 3 kHz avvik), deretter 0.5 s bare støy
        int n = fs;
        byte[] iq = new byte[n * 2];
        double p = 0;
        for (int i = 0; i < n; i++) {
            double I = 0.05 * rnd.nextGaussian(), Q = 0.05 * rnd.nextGaussian();
            if (i < n / 2) {
                double f = 60000 + 3000 * Math.sin(2 * Math.PI * 1000 * i / fs);
                p += 2 * Math.PI * f / fs;
                I += 0.3 * Math.cos(p); Q += 0.3 * Math.sin(p);
            }
            iq[2 * i] = q8(I); iq[2 * i + 1] = q8(Q);
        }
        float maxQuality = 0;
        boolean openDuringTone = false, closedDuringNoise = false;
        for (int i = 0; i < iq.length; i += 16384) {
            int len = Math.min(16384, iq.length - i);
            byte[] blk = new byte[len];
            System.arraycopy(iq, i, blk, 0, len);
            d.process(blk, len);
            int sampleIdx = (i + len) / 2;
            if (sampleIdx > fs / 8 && sampleIdx < fs * 4 / 10 && d.open) openDuringTone = true;
            if (sampleIdx > fs * 7 / 10 && !d.open) closedDuringNoise = true;
            if (sampleIdx < fs / 2) maxQuality = Math.max(maxQuality, d.quality);
        }
        // tell nullgjennomganger i tone-delen (0.1–0.4 s)
        int zc = 0;
        for (int i = 4800 + 1; i < 19200; i++) if ((all[i - 1] < 0) != (all[i] < 0)) zc++;
        double freq = zc / 2.0 / 0.3;
        int peak = 0;
        for (int i = 4800; i < 19200; i++) peak = Math.max(peak, Math.abs(all[i]));
        System.out.printf("NFM: tonefrekvens=%.0f Hz, topp=%d, kvalitet=%.2f, squelch åpen ved tone=%b, lukket ved støy=%b%n",
                freq, peak, maxQuality, openDuringTone, closedDuringNoise);
        boolean ok = Math.abs(freq - 1000) < 60 && peak > 2000 && openDuringTone && closedDuringNoise;
        System.out.println("NFM " + (ok ? "OK" : "FEIL"));
        return ok ? 0 : 1;
    }
}
