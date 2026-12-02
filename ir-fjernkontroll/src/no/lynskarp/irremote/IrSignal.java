package no.lynskarp.irremote;

import java.util.ArrayList;
import java.util.List;

/** Et IR-signal: bærefrekvens + mønster i mikrosekunder (mark, space, mark, ...). Starter og slutter med mark. */
public class IrSignal {
    public final int carrierHz;
    public final int[] pattern;

    public IrSignal(int carrierHz, int[] pattern) {
        this.carrierHz = carrierHz;
        this.pattern = pattern;
    }

    public int totalMicros() {
        long t = 0;
        for (int p : pattern) t += p;
        return (int) t;
    }

    /** Hjelper for å bygge mønstre der like nivåer slås sammen. */
    static class Builder {
        private final List<Integer> list = new ArrayList<Integer>();
        private boolean lastIsMark = false;

        Builder mark(int us) { add(true, us); return this; }
        Builder space(int us) { add(false, us); return this; }

        private void add(boolean mark, int us) {
            if (us <= 0) return;
            if (list.isEmpty()) {
                if (!mark) return; // mønster må starte med mark
                list.add(us);
                lastIsMark = true;
                return;
            }
            if (mark == lastIsMark) {
                list.set(list.size() - 1, list.get(list.size() - 1) + us);
            } else {
                list.add(us);
                lastIsMark = mark;
            }
        }

        IrSignal build(int carrier) {
            if (!list.isEmpty() && !lastIsMark) list.remove(list.size() - 1);
            int[] arr = new int[list.size()];
            for (int i = 0; i < arr.length; i++) arr[i] = list.get(i);
            return new IrSignal(carrier, arr);
        }
    }
}
