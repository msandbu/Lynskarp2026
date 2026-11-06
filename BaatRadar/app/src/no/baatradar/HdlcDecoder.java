package no.baatradar;

/** NRZI + HDLC-dekoder (flagg, bit-destuffing) for én samplingsfase. */
final class HdlcDecoder {
    interface FrameSink {
        void frame(byte[] bits, int nbits);
    }

    private final FrameSink sink;
    private final byte[] bits = new byte[1400];
    private int prev, reg, ones, nbits;
    private boolean inFrame;

    HdlcDecoder(FrameSink sink) {
        this.sink = sink;
    }

    /** Ett symbol (fortegn 0/1) fra demodulatoren. */
    void symbol(int s) {
        int b = (s == prev) ? 1 : 0; // NRZI: ingen endring = 1
        prev = s;
        bit(b);
    }

    void bit(int b) {
        reg = ((reg << 1) | b) & 0xFF;
        if (reg == 0x7E) {
            // De 7 første bitene av flagget (0111111) er allerede lagt til.
            int n = nbits - 7;
            if (inFrame && n >= 56) sink.frame(bits, n);
            inFrame = true;
            nbits = 0;
            ones = 0;
            return;
        }
        if (!inFrame) return;
        if (b == 1) {
            if (++ones >= 7) { inFrame = false; return; } // abort
            add(1);
        } else {
            if (ones == 5) { ones = 0; return; } // stuffet bit
            ones = 0;
            add(0);
        }
    }

    private void add(int b) {
        if (nbits >= bits.length) { inFrame = false; return; }
        bits[nbits++] = (byte) b;
    }

    /** CRC-16/X.25 over alle bit inkl. FCS (LSB først). Gyldig rest er 0xF0B8. */
    static boolean crcOk(byte[] b, int n) {
        int crc = 0xFFFF;
        for (int i = 0; i < n; i++) {
            int x = (crc ^ b[i]) & 1;
            crc >>>= 1;
            if (x != 0) crc ^= 0x8408;
        }
        return crc == 0xF0B8;
    }
}
