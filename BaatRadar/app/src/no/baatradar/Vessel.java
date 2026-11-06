package no.baatradar;

/** Én AIS-stasjon (skip, basestasjon, navigasjonsmerke, SAR-fly, nødpeiler). */
final class Vessel {
    static final int KIND_SHIP_A = 0, KIND_SHIP_B = 1, KIND_BASE = 2, KIND_ATON = 3, KIND_SAR_AIR = 4, KIND_SART = 5;
    static final int TRACK = 40;

    final int mmsi;
    int kind = KIND_SHIP_A;
    String name = "", callsign = "", destination = "";
    int shipType = -1, navStatus = 15, imo = 0;
    double lat = Double.NaN, lon = Double.NaN;
    float sog = -1, cog = -1, draught = 0;
    int heading = -1, rot = -128, length = 0, width = 0, altitude = -1;
    long lastSeen, lastPos;
    int msgs;
    char channel = '?';
    final double[] trackLat = new double[TRACK], trackLon = new double[TRACK];
    int trackN, trackHead;

    Vessel(int mmsi) {
        this.mmsi = mmsi;
        String s = String.valueOf(mmsi);
        if (s.startsWith("970") || s.startsWith("972") || s.startsWith("974")) kind = KIND_SART;
        else if (s.startsWith("111")) kind = KIND_SAR_AIR;
        else if (s.length() == 9 && s.startsWith("99")) kind = KIND_ATON;
    }

    boolean hasPos() {
        return !Double.isNaN(lat);
    }

    String displayName() {
        if (!name.isEmpty()) return name;
        if (kind == KIND_SART) return "NØDSIGNAL " + mmsi;
        return "MMSI " + mmsi;
    }

    /** Retning for tegning: kurs over grunn foretrekkes når båten er i fart, ellers styrekurs. */
    float direction() {
        if (sog > 0.5f && cog >= 0) return cog;
        if (heading >= 0) return heading;
        return cog;
    }

    void setPos(double la, double lo, long now) {
        if (hasPos()) {
            double dLat = (la - lat) * 111000.0;
            double dLon = (lo - lon) * 111000.0 * Math.cos(Math.toRadians(la));
            if (dLat * dLat + dLon * dLon > 30 * 30) {
                trackLat[trackHead] = lat;
                trackLon[trackHead] = lon;
                trackHead = (trackHead + 1) % TRACK;
                if (trackN < TRACK) trackN++;
            }
        }
        lat = la;
        lon = lo;
        lastPos = now;
    }
}
