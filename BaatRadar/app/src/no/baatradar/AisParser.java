package no.baatradar;

/** Tolker AIS-meldinger (type 1,2,3,4,5,9,18,19,21,24,27) inn i VesselStore. */
final class AisParser {
    private AisParser() {}

    static final class Bits {
        final byte[] b;
        final int n;

        Bits(byte[] b, int n) { this.b = b; this.n = n; }

        int u(int start, int len) {
            int v = 0;
            for (int i = 0; i < len; i++) {
                int idx = start + i;
                v = (v << 1) | (idx < n ? b[idx] : 0);
            }
            return v;
        }

        int s(int start, int len) {
            int v = u(start, len);
            if ((v & (1 << (len - 1))) != 0) v -= (1 << len);
            return v;
        }

        String str(int start, int len) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i + 6 <= len && start + i + 6 <= n; i += 6) {
                int c = u(start + i, 6);
                sb.append((char) (c < 32 ? c + 64 : c));
            }
            String s = sb.toString();
            int at = s.indexOf('@');
            if (at >= 0) s = s.substring(0, at);
            return s.trim();
        }
    }

    /** Returnerer MMSI for meldingen, eller 0 hvis ukjent. */
    static int parse(byte[] bits, int n, char ch, VesselStore store, long now) {
        if (n < 38) return 0;
        Bits m = new Bits(bits, n);
        int type = m.u(0, 6);
        int mmsi = m.u(8, 30);
        if (mmsi == 0) return 0;
        store.countMessage(ch, now);
        Vessel v;
        switch (type) {
            case 1: case 2: case 3: {
                if (n < 137) return 0;
                v = store.get(mmsi, now);
                synchronized (store) {
                    if (v.kind == Vessel.KIND_SHIP_B) v.kind = Vessel.KIND_SHIP_A;
                    v.channel = ch;
                    v.navStatus = m.u(38, 4);
                    v.rot = m.s(42, 8);
                    setSog(v, m.u(50, 10));
                    setPos(v, m.s(61, 28), m.s(89, 27), now);
                    setCog(v, m.u(116, 12));
                    int hd = m.u(128, 9);
                    v.heading = hd < 360 ? hd : -1;
                }
                return mmsi;
            }
            case 4: case 11: {
                if (n < 134) return 0;
                v = store.get(mmsi, now);
                synchronized (store) {
                    v.kind = Vessel.KIND_BASE;
                    v.channel = ch;
                    if (v.name.isEmpty()) v.name = "Basestasjon " + mmsi;
                    setPos(v, m.s(79, 28), m.s(107, 27), now);
                }
                return mmsi;
            }
            case 5: {
                if (n < 300) return 0;
                v = store.get(mmsi, now);
                synchronized (store) {
                    v.channel = ch;
                    v.imo = m.u(40, 30);
                    v.callsign = m.str(70, 42);
                    String nm = m.str(112, 120);
                    if (!nm.isEmpty()) v.name = nm;
                    v.shipType = m.u(232, 8);
                    v.length = m.u(240, 9) + m.u(249, 9);
                    v.width = m.u(258, 6) + m.u(264, 6);
                    v.draught = m.u(294, 8) / 10f;
                    v.destination = m.str(302, 120);
                }
                return mmsi;
            }
            case 9: {
                if (n < 128) return 0;
                v = store.get(mmsi, now);
                synchronized (store) {
                    v.kind = Vessel.KIND_SAR_AIR;
                    v.channel = ch;
                    v.altitude = m.u(38, 12);
                    int sog = m.u(50, 10);
                    v.sog = sog < 1023 ? sog : -1;
                    setPos(v, m.s(61, 28), m.s(89, 27), now);
                    setCog(v, m.u(116, 12));
                    if (v.name.isEmpty()) v.name = "SAR-fly " + mmsi;
                }
                return mmsi;
            }
            case 18: case 19: {
                if (n < 133) return 0;
                v = store.get(mmsi, now);
                synchronized (store) {
                    if (v.kind == Vessel.KIND_SHIP_A) v.kind = Vessel.KIND_SHIP_B;
                    v.channel = ch;
                    setSog(v, m.u(46, 10));
                    setPos(v, m.s(57, 28), m.s(85, 27), now);
                    setCog(v, m.u(112, 12));
                    int hd = m.u(124, 9);
                    v.heading = hd < 360 ? hd : -1;
                    if (type == 19 && n >= 271) {
                        String nm = m.str(143, 120);
                        if (!nm.isEmpty()) v.name = nm;
                        v.shipType = m.u(263, 8);
                        v.length = m.u(271, 9) + m.u(280, 9);
                        v.width = m.u(289, 6) + m.u(295, 6);
                    }
                }
                return mmsi;
            }
            case 21: {
                if (n < 219) return 0;
                v = store.get(mmsi, now);
                synchronized (store) {
                    v.kind = Vessel.KIND_ATON;
                    v.channel = ch;
                    String nm = m.str(43, 120);
                    if (n > 272) nm = nm + m.str(272, Math.min(84, ((n - 272) / 6) * 6));
                    if (!nm.isEmpty()) v.name = nm;
                    v.shipType = 1000 + m.u(38, 5);
                    setPos(v, m.s(164, 28), m.s(192, 27), now);
                }
                return mmsi;
            }
            case 24: {
                if (n < 160) return 0;
                v = store.get(mmsi, now);
                synchronized (store) {
                    if (v.kind == Vessel.KIND_SHIP_A) v.kind = Vessel.KIND_SHIP_B;
                    v.channel = ch;
                    int part = m.u(38, 2);
                    if (part == 0) {
                        String nm = m.str(40, 120);
                        if (!nm.isEmpty()) v.name = nm;
                    } else if (part == 1) {
                        v.shipType = m.u(40, 8);
                        v.callsign = m.str(90, 42);
                        v.length = m.u(132, 9) + m.u(141, 9);
                        v.width = m.u(150, 6) + m.u(156, 6);
                    }
                }
                return mmsi;
            }
            case 27: {
                if (n < 94) return 0;
                v = store.get(mmsi, now);
                synchronized (store) {
                    v.channel = ch;
                    v.navStatus = m.u(40, 4);
                    int lo = m.s(44, 18), la = m.s(62, 17);
                    if (Math.abs(lo) <= 108000 && Math.abs(la) <= 54000) v.setPos(la / 600.0, lo / 600.0, now);
                    int sog = m.u(79, 6);
                    v.sog = sog < 63 ? sog : -1;
                    int cog = m.u(85, 9);
                    v.cog = cog < 360 ? cog : -1;
                }
                return mmsi;
            }
            default:
                store.get(mmsi, now).channel = ch;
                return mmsi;
        }
    }

    private static void setPos(Vessel v, int lon, int lat, long now) {
        if (Math.abs(lon) > 108000000 || Math.abs(lat) > 54000000) return; // 181 / 91 = ikke tilgjengelig
        if (lon == 0 && lat == 0) return;
        v.setPos(lat / 600000.0, lon / 600000.0, now);
    }

    private static void setSog(Vessel v, int sog) {
        v.sog = sog < 1023 ? sog / 10f : -1;
    }

    private static void setCog(Vessel v, int cog) {
        v.cog = cog < 3600 ? cog / 10f : -1;
    }
}
