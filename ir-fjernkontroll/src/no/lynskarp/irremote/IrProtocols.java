package no.lynskarp.irremote;

/** Koding av vanlige IR-protokoller til rå mønstre. */
public final class IrProtocols {
    private IrProtocols() {}

    private static int rc5Toggle = 0;
    private static int rc6Toggle = 0;

    /** NEC. addr <= 0xFF gir standard NEC (addr, ~addr), ellers 16-bit utvidet adresse. Sendes med én repeat-kode. */
    public static IrSignal nec(int addr, int cmd) {
        IrSignal.Builder b = new IrSignal.Builder();
        b.mark(9000).space(4500);
        int lo, hi;
        if (addr <= 0xFF) { lo = addr & 0xFF; hi = (~addr) & 0xFF; }
        else { lo = addr & 0xFF; hi = (addr >> 8) & 0xFF; }
        int[] bytes = { lo, hi, cmd & 0xFF, (~cmd) & 0xFF };
        int used = 9000 + 4500;
        for (int by : bytes) {
            for (int i = 0; i < 8; i++) {
                boolean one = ((by >> i) & 1) == 1;
                b.mark(560).space(one ? 1690 : 560);
                used += 560 + (one ? 1690 : 560);
            }
        }
        b.mark(560);
        used += 560;
        b.space(108000 - used);
        b.mark(9000).space(2250).mark(560); // repeat-kode
        return b.build(38000);
    }

    /** Samsung32 (Samsung-TV). */
    public static IrSignal samsung(int addr, int cmd) {
        IrSignal.Builder b = new IrSignal.Builder();
        b.mark(4500).space(4500);
        int[] bytes = { addr & 0xFF, addr & 0xFF, cmd & 0xFF, (~cmd) & 0xFF };
        for (int by : bytes) {
            for (int i = 0; i < 8; i++) {
                boolean one = ((by >> i) & 1) == 1;
                b.mark(560).space(one ? 1690 : 560);
            }
        }
        b.mark(560);
        return b.build(38000);
    }

    /** Sony SIRC 12-bit (7 bit kommando, 5 bit enhet). Sendes 3 ganger. */
    public static IrSignal sony12(int dev, int cmd) {
        return sony(dev, cmd, 5);
    }

    private static IrSignal sony(int dev, int cmd, int devBits) {
        IrSignal.Builder b = new IrSignal.Builder();
        for (int r = 0; r < 3; r++) {
            int used = 0;
            b.mark(2400).space(600);
            used += 3000;
            int value = (cmd & 0x7F) | (dev << 7);
            int bits = 7 + devBits;
            for (int i = 0; i < bits; i++) {
                boolean one = ((value >> i) & 1) == 1;
                int m = one ? 1200 : 600;
                b.mark(m).space(600);
                used += m + 600;
            }
            if (r < 2) b.space(45000 - used);
        }
        return b.build(40000);
    }

    /** Philips RC5 (36 kHz, Manchester). Støtter kommandoer 0-127 (RC5X). */
    public static IrSignal rc5(int addr, int cmd) {
        rc5Toggle ^= 1;
        IrSignal.Builder b = new IrSignal.Builder();
        int field = (cmd < 64) ? 1 : 0;
        int[] bits = new int[14];
        int k = 0;
        bits[k++] = 1;
        bits[k++] = field;
        bits[k++] = rc5Toggle;
        for (int i = 4; i >= 0; i--) bits[k++] = (addr >> i) & 1;
        for (int i = 5; i >= 0; i--) bits[k++] = (cmd >> i) & 1;
        for (int bit : bits) {
            if (bit == 1) b.space(889).mark(889);
            else b.mark(889).space(889);
        }
        return b.build(36000);
    }

    /** Philips RC6 mode 0 (36 kHz). */
    public static IrSignal rc6(int addr, int cmd) {
        rc6Toggle ^= 1;
        IrSignal.Builder b = new IrSignal.Builder();
        final int t = 444;
        b.mark(6 * t).space(2 * t);
        b.mark(t).space(t); // startbit 1
        for (int i = 0; i < 3; i++) b.space(t).mark(t); // mode 000
        if (rc6Toggle == 1) b.mark(2 * t).space(2 * t); else b.space(2 * t).mark(2 * t);
        int value = ((addr & 0xFF) << 8) | (cmd & 0xFF);
        for (int i = 15; i >= 0; i--) {
            if (((value >> i) & 1) == 1) b.mark(t).space(t); else b.space(t).mark(t);
        }
        return b.build(36000);
    }

    /** Panasonic / Kaseikyo 48-bit. */
    public static IrSignal panasonic(int device, int subdevice, int function) {
        IrSignal.Builder b = new IrSignal.Builder();
        int check = (device ^ subdevice ^ function) & 0xFF;
        int[] bytes = { 0x02, 0x20, device & 0xFF, subdevice & 0xFF, function & 0xFF, check };
        b.mark(3456).space(1728);
        for (int by : bytes) {
            for (int i = 0; i < 8; i++) {
                boolean one = ((by >> i) & 1) == 1;
                b.mark(432).space(one ? 1296 : 432);
            }
        }
        b.mark(432);
        return b.build(36700);
    }

    /** Pronto Hex (rå format 0000). */
    public static IrSignal pronto(String text) {
        String[] parts = text.trim().split("[\\s,]+");
        if (parts.length < 6) throw new IllegalArgumentException("For kort Pronto-kode");
        int[] w = new int[parts.length];
        for (int i = 0; i < parts.length; i++) w[i] = Integer.parseInt(parts[i], 16);
        if (w[0] != 0) throw new IllegalArgumentException("Bare Pronto-format som starter med 0000 støttes");
        if (w[1] == 0) throw new IllegalArgumentException("Ugyldig frekvens");
        double carrier = 1000000.0 / (w[1] * 0.241246);
        double period = 1000000.0 / carrier;
        int once = w[2], rep = w[3];
        int needed = 4 + 2 * (once + rep);
        if (w.length < needed) throw new IllegalArgumentException("Pronto-koden mangler tall");
        IrSignal.Builder b = new IrSignal.Builder();
        int idx = 4;
        for (int i = 0; i < once; i++) {
            b.mark((int) Math.round(w[idx++] * period));
            b.space((int) Math.round(w[idx++] * period));
        }
        int repStart = idx;
        int repeatTimes = (once == 0) ? 2 : 1;
        for (int r = 0; r < repeatTimes && rep > 0; r++) {
            idx = repStart;
            for (int i = 0; i < rep; i++) {
                b.mark((int) Math.round(w[idx++] * period));
                b.space((int) Math.round(w[idx++] * period));
            }
        }
        return b.build((int) Math.round(carrier));
    }
}
