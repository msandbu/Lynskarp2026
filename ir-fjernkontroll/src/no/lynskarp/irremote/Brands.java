package no.lynskarp.irremote;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Innebygde koder for vanlige TV-merker. */
public final class Brands {
    private Brands() {}

    public static final String POWER = "Av/På", VOL_UP = "Vol +", VOL_DOWN = "Vol −", MUTE = "Lyd av",
            CH_UP = "Kanal +", CH_DOWN = "Kanal −", SOURCE = "Kilde", UP = "▲", DOWN = "▼",
            LEFT = "◀", RIGHT = "▶", OK = "OK", MENU = "Meny", BACK = "Tilbake", HOME = "Hjem", EXIT = "Avslutt";

    public static final String[] LAYOUT = {
            POWER, SOURCE, MUTE,
            VOL_UP, UP, CH_UP,
            LEFT, OK, RIGHT,
            VOL_DOWN, DOWN, CH_DOWN,
            MENU, HOME, BACK,
            "1", "2", "3",
            "4", "5", "6",
            "7", "8", "9",
            EXIT, "0", ""
    };

    public interface Encoder { IrSignal encode(int cmd); }

    public static class Brand {
        public final String name;
        public final Encoder encoder;
        public final Map<String, Integer> keys = new LinkedHashMap<String, Integer>();
        Brand(String name, Encoder encoder) { this.name = name; this.encoder = encoder; }
        Brand k(String key, int cmd) { keys.put(key, cmd); return this; }
        Brand digits(int[] codes0to9) {
            for (int i = 0; i <= 9; i++) keys.put(String.valueOf(i), codes0to9[i]);
            return this;
        }
        public IrSignal signal(String key) {
            Integer c = keys.get(key);
            return c == null ? null : encoder.encode(c);
        }
    }

    public static List<Brand> all() {
        List<Brand> list = new ArrayList<Brand>();

        list.add(new Brand("Samsung", new Encoder() {
            public IrSignal encode(int c) { return IrProtocols.samsung(0x07, c); }
        }).k(POWER, 0x02).k(VOL_UP, 0x07).k(VOL_DOWN, 0x0B).k(MUTE, 0x0F).k(CH_UP, 0x12).k(CH_DOWN, 0x10)
                .k(SOURCE, 0x01).k(UP, 0x60).k(DOWN, 0x61).k(LEFT, 0x65).k(RIGHT, 0x62).k(OK, 0x68)
                .k(MENU, 0x1A).k(BACK, 0x58).k(HOME, 0x79).k(EXIT, 0x2D)
                .digits(new int[]{0x11, 0x04, 0x05, 0x06, 0x08, 0x09, 0x0A, 0x0C, 0x0D, 0x0E}));

        list.add(new Brand("LG", new Encoder() {
            public IrSignal encode(int c) { return IrProtocols.nec(0x04, c); }
        }).k(POWER, 0x08).k(VOL_UP, 0x02).k(VOL_DOWN, 0x03).k(MUTE, 0x09).k(CH_UP, 0x00).k(CH_DOWN, 0x01)
                .k(SOURCE, 0x0B).k(UP, 0x40).k(DOWN, 0x41).k(LEFT, 0x07).k(RIGHT, 0x06).k(OK, 0x44)
                .k(MENU, 0x43).k(BACK, 0x28).k(HOME, 0x7C).k(EXIT, 0x5B)
                .digits(new int[]{0x10, 0x11, 0x12, 0x13, 0x14, 0x15, 0x16, 0x17, 0x18, 0x19}));

        list.add(new Brand("Sony", new Encoder() {
            public IrSignal encode(int c) { return IrProtocols.sony12(1, c); }
        }).k(POWER, 21).k(VOL_UP, 18).k(VOL_DOWN, 19).k(MUTE, 20).k(CH_UP, 16).k(CH_DOWN, 17)
                .k(SOURCE, 37).k(UP, 116).k(DOWN, 117).k(LEFT, 52).k(RIGHT, 51).k(OK, 101).k(HOME, 96)
                .digits(new int[]{9, 0, 1, 2, 3, 4, 5, 6, 7, 8}));

        list.add(new Brand("Philips (ny, RC6)", new Encoder() {
            public IrSignal encode(int c) { return IrProtocols.rc6(0, c); }
        }).k(POWER, 0x0C).k(VOL_UP, 0x10).k(VOL_DOWN, 0x11).k(MUTE, 0x0D).k(CH_UP, 0x4C).k(CH_DOWN, 0x4D)
                .k(SOURCE, 0x38).k(UP, 0x58).k(DOWN, 0x59).k(LEFT, 0x5A).k(RIGHT, 0x5B).k(OK, 0x5C)
                .k(HOME, 0x54).k(BACK, 0x0A)
                .digits(new int[]{0, 1, 2, 3, 4, 5, 6, 7, 8, 9}));

        list.add(new Brand("Philips (eldre, RC5)", new Encoder() {
            public IrSignal encode(int c) { return IrProtocols.rc5(0, c); }
        }).k(POWER, 12).k(VOL_UP, 16).k(VOL_DOWN, 17).k(MUTE, 13).k(CH_UP, 32).k(CH_DOWN, 33)
                .k(UP, 0x50).k(DOWN, 0x51).k(LEFT, 0x55).k(RIGHT, 0x56).k(OK, 0x57)
                .digits(new int[]{0, 1, 2, 3, 4, 5, 6, 7, 8, 9}));

        list.add(new Brand("Panasonic", new Encoder() {
            public IrSignal encode(int c) { return IrProtocols.panasonic(0x80, 0x00, c); }
        }).k(POWER, 0x3D).k(VOL_UP, 0x20).k(VOL_DOWN, 0x21).k(MUTE, 0x32).k(CH_UP, 0x34).k(CH_DOWN, 0x35)
                .k(SOURCE, 0x05).k(UP, 0x4A).k(DOWN, 0x4B).k(LEFT, 0x4E).k(RIGHT, 0x4F).k(OK, 0x49)
                .k(MENU, 0x52).k(BACK, 0x2B)
                .digits(new int[]{0x19, 0x10, 0x11, 0x12, 0x13, 0x14, 0x15, 0x16, 0x17, 0x18}));

        list.add(new Brand("Toshiba", new Encoder() {
            public IrSignal encode(int c) { return IrProtocols.nec(0x40, c); }
        }).k(POWER, 0x12).k(VOL_UP, 0x1A).k(VOL_DOWN, 0x1E).k(MUTE, 0x10).k(CH_UP, 0x1B).k(CH_DOWN, 0x1F)
                .k(SOURCE, 0x0F)
                .digits(new int[]{0x00, 0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07, 0x08, 0x09}));

        return list;
    }
}
