package no.baatradar;

/** Tekster og farger for skipstyper, navigasjonsstatus og flaggstat. */
final class ShipInfo {
    private ShipInfo() {}

    static String type(Vessel v) {
        switch (v.kind) {
            case Vessel.KIND_BASE: return "Basestasjon (land)";
            case Vessel.KIND_ATON: return "Navigasjonsmerke (AtoN)";
            case Vessel.KIND_SAR_AIR: return "Redningsfly/-helikopter (SAR)";
            case Vessel.KIND_SART: {
                String s = String.valueOf(v.mmsi);
                if (s.startsWith("972")) return "MANN OVER BORD (MOB)";
                if (s.startsWith("974")) return "EPIRB nødpeiler";
                return "AIS-SART nødsender";
            }
        }
        int t = v.shipType;
        if (t < 0) return v.kind == Vessel.KIND_SHIP_B ? "Fartøy (klasse B)" : "Fartøy";
        if (t == 30) return "Fiskefartøy";
        if (t == 31 || t == 32) return "Slep";
        if (t == 33) return "Mudring/undervannsarbeid";
        if (t == 34) return "Dykkeoperasjoner";
        if (t == 35) return "Militært fartøy";
        if (t == 36) return "Seilbåt";
        if (t == 37) return "Fritidsbåt";
        if (t >= 40 && t <= 49) return "Hurtiggående fartøy";
        if (t == 50) return "Losbåt";
        if (t == 51) return "Redningsfartøy (SAR)";
        if (t == 52) return "Slepebåt";
        if (t == 53) return "Havnebåt";
        if (t == 54) return "Oljevern";
        if (t == 55) return "Politi/kystvakt";
        if (t == 58) return "Ambulansebåt";
        if (t >= 60 && t <= 69) return "Passasjerskip/ferje";
        if (t >= 70 && t <= 79) return "Lasteskip";
        if (t >= 80 && t <= 89) return "Tankskip";
        if (t >= 20 && t <= 29) return "WIG (bakkeeffekt)";
        return "Annet (" + t + ")";
    }

    static String navStatus(int s) {
        switch (s) {
            case 0: return "Underveis med motor";
            case 1: return "Til ankers";
            case 2: return "Ikke under kommando";
            case 3: return "Begrenset manøvreringsevne";
            case 4: return "Begrenset av dypgang";
            case 5: return "Fortøyd";
            case 6: return "På grunn";
            case 7: return "Driver fiske";
            case 8: return "Underveis med seil";
            case 14: return "AIS-SART aktiv (NØD)";
            default: return "";
        }
    }

    /** ARGB-farge for kart og liste. */
    static int color(Vessel v) {
        switch (v.kind) {
            case Vessel.KIND_SART: return 0xFFFF1744;
            case Vessel.KIND_BASE: return 0xFF9E9E9E;
            case Vessel.KIND_ATON: return 0xFFE040FB;
            case Vessel.KIND_SAR_AIR: return 0xFFFF6D00;
        }
        int t = v.shipType;
        if (t >= 60 && t <= 69) return 0xFF2979FF;
        if (t >= 70 && t <= 79) return 0xFF00C853;
        if (t >= 80 && t <= 89) return 0xFFD50000;
        if (t == 30) return 0xFFFF9100;
        if (t == 36 || t == 37) return 0xFFEC40C0;
        if (t >= 40 && t <= 49) return 0xFFFFD600;
        if (t >= 50 && t <= 59) return 0xFF00B8D4;
        if (t == 35) return 0xFF546E7A;
        return 0xFFB0BEC5;
    }

    static String flag(int mmsi) {
        int mid = mmsi / 1000000;
        if (mmsi < 100000000) return "";
        if (mid >= 970) return "";
        switch (mid) {
            case 257: case 258: case 259: return "Norge";
            case 265: case 266: return "Sverige";
            case 219: case 220: return "Danmark";
            case 230: return "Finland";
            case 231: return "Færøyene";
            case 251: return "Island";
            case 211: case 218: return "Tyskland";
            case 232: case 233: case 234: case 235: return "Storbritannia";
            case 244: case 245: case 246: return "Nederland";
            case 205: return "Belgia";
            case 226: case 227: case 228: return "Frankrike";
            case 224: case 225: return "Spania";
            case 247: return "Italia";
            case 255: return "Portugal (Madeira)";
            case 263: return "Portugal";
            case 261: return "Polen";
            case 273: return "Russland";
            case 276: return "Estland";
            case 275: return "Latvia";
            case 277: return "Litauen";
            case 209: case 210: case 212: return "Kypros";
            case 215: case 229: case 248: case 249: case 256: return "Malta";
            case 236: return "Gibraltar";
            case 237: case 239: case 240: case 241: return "Hellas";
            case 538: return "Marshalløyene";
            case 636: case 637: return "Liberia";
            case 351: case 352: case 353: case 354: case 355: case 356: case 357: case 370: case 371: case 372: case 373: case 374: return "Panama";
            case 308: case 309: case 311: return "Bahamas";
            case 477: return "Hongkong";
            case 563: case 564: case 565: case 566: return "Singapore";
            case 412: case 413: case 414: return "Kina";
            case 431: case 432: return "Japan";
            case 338: case 366: case 367: case 368: case 369: return "USA";
            case 316: return "Canada";
            case 303: return "USA (Alaska)";
            default: return "MID " + mid;
        }
    }

    static String compass(double brg) {
        String[] d = {"N", "NØ", "Ø", "SØ", "S", "SV", "V", "NV"};
        int i = (int) Math.round(((brg % 360) + 360) % 360 / 45.0) % 8;
        return d[i];
    }

    /** Avstand i nautiske mil. */
    static double distNm(double la1, double lo1, double la2, double lo2) {
        double r = 3440.065;
        double p1 = Math.toRadians(la1), p2 = Math.toRadians(la2);
        double dp = p2 - p1, dl = Math.toRadians(lo2 - lo1);
        double a = Math.sin(dp / 2) * Math.sin(dp / 2) + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2) * Math.sin(dl / 2);
        return 2 * r * Math.asin(Math.min(1, Math.sqrt(a)));
    }

    static double bearing(double la1, double lo1, double la2, double lo2) {
        double p1 = Math.toRadians(la1), p2 = Math.toRadians(la2), dl = Math.toRadians(lo2 - lo1);
        double y = Math.sin(dl) * Math.cos(p2);
        double x = Math.cos(p1) * Math.sin(p2) - Math.sin(p1) * Math.cos(p2) * Math.cos(dl);
        return (Math.toDegrees(Math.atan2(y, x)) + 360) % 360;
    }

    static String age(long ms) {
        long s = ms / 1000;
        if (s < 60) return s + " s siden";
        if (s < 3600) return (s / 60) + " min siden";
        return (s / 3600) + " t siden";
    }

    static String latLon(double lat, double lon) {
        return fmt(lat, 'N', 'S') + "  " + fmt(lon, 'Ø', 'V');
    }

    private static String fmt(double v, char pos, char neg) {
        double a = Math.abs(v);
        int d = (int) a;
        double m = (a - d) * 60;
        return String.format(java.util.Locale.US, "%d°%06.3f'%c", d, m, v >= 0 ? pos : neg);
    }
}
