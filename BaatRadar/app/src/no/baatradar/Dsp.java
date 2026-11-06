package no.baatradar;

/** Små DSP-hjelpere. */
final class Dsp {
    private Dsp() {}

    /** Oppslagstabell for 8-bit usignert -> float [-1,1]. */
    static final float[] U8 = new float[256];
    static {
        for (int i = 0; i < 256; i++) U8[i] = (i - 127.4f) / 128f;
    }

    /** Lavpassfilter (vindusbasert sinc, Blackman-vindu), DC-forsterkning 1. */
    static float[] lowpass(int n, double cutoffHz, double fs) {
        float[] h = new float[n];
        double fc = cutoffHz / fs;
        double m = (n - 1) / 2.0;
        double sum = 0;
        for (int i = 0; i < n; i++) {
            double x = i - m;
            double s = (x == 0) ? 2 * fc : Math.sin(2 * Math.PI * fc * x) / (Math.PI * x);
            double w = 0.42 - 0.5 * Math.cos(2 * Math.PI * i / (n - 1)) + 0.08 * Math.cos(4 * Math.PI * i / (n - 1));
            h[i] = (float) (s * w);
            sum += h[i];
        }
        for (int i = 0; i < n; i++) h[i] /= (float) sum;
        return h;
    }
}
