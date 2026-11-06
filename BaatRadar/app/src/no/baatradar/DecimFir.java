package no.baatradar;

/** Kompleks FIR-filter med desimering. */
final class DecimFir {
    private final float[] h;
    private final int n, decim;
    private final float[] bi, bq;
    private int pos, phase;
    float outI, outQ;

    DecimFir(float[] taps, int decim) {
        this.h = taps;
        this.n = taps.length;
        this.decim = decim;
        bi = new float[2 * n];
        bq = new float[2 * n];
    }

    /** Legger inn ett sampel. Returnerer true når et nytt utsampel (outI/outQ) er klart. */
    boolean push(float i, float q) {
        bi[pos] = i; bi[pos + n] = i;
        bq[pos] = q; bq[pos + n] = q;
        if (++pos == n) pos = 0;
        if (++phase < decim) return false;
        phase = 0;
        float si = 0, sq = 0;
        final int p = pos;
        final float[] hh = h, ii = bi, qq = bq;
        for (int k = 0; k < n; k++) {
            float c = hh[k];
            si += c * ii[p + k];
            sq += c * qq[p + k];
        }
        outI = si;
        outQ = sq;
        return true;
    }
}
