package no.baatradar;

/** Vanlige maritime VHF-kanaler (simplex/skipsside). */
final class MarineChannels {
    private MarineChannels() {}

    static final String[] NAME = {
            "16", "6", "8", "10", "12", "13", "14", "9", "11", "67", "68", "69", "71", "72", "73", "74", "77", "15", "17"
    };
    static final String[] DESC = {
            "Nød og anrop", "Skip–skip / SAR", "Skip–skip", "Skip–skip", "Havn / los", "Bro–bro (navigasjon)",
            "Havn / trafikksentral", "Havn / marina", "Trafikksentral", "Småbåt / SAR", "Havn", "Havn / fritid",
            "Trafikksentral / havn", "Skip–skip", "Skip–skip", "Havn", "Skip–skip", "Om bord", "Om bord"
    };
    static final int[] HZ = {
            156800000, 156300000, 156400000, 156500000, 156600000, 156650000,
            156700000, 156450000, 156550000, 156375000, 156425000, 156475000,
            156575000, 156625000, 156675000, 156725000, 156875000, 156750000, 156850000
    };

    /** Kanaler som er med i skanning. */
    static final int[] SCAN = {0, 1, 2, 3, 4, 5, 6, 7, 8, 13, 16};

    static String label(int hz) {
        for (int i = 0; i < HZ.length; i++) if (HZ[i] == hz) return "Kanal " + NAME[i] + " – " + DESC[i];
        return String.format(java.util.Locale.US, "%.4f MHz", hz / 1e6);
    }
}
