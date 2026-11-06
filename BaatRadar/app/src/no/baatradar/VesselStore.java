package no.baatradar;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/** Trådsikker samling av alle mottatte AIS-stasjoner + statistikk. */
final class VesselStore {
    private final HashMap<Integer, Vessel> map = new HashMap<Integer, Vessel>();
    private final HashMap<Integer, String[]> nameCache = new HashMap<Integer, String[]>();
    long totalMsgs, msgsA, msgsB;
    private final long[] recent = new long[512];
    private int recentHead;

    synchronized Vessel get(int mmsi, long now) {
        Vessel v = map.get(mmsi);
        if (v == null) {
            v = new Vessel(mmsi);
            String[] c = nameCache.get(mmsi);
            if (c != null) {
                v.name = c[0];
                v.callsign = c[1];
                try { v.shipType = Integer.parseInt(c[2]); } catch (NumberFormatException ignored) { }
            }
            map.put(mmsi, v);
        }
        v.lastSeen = now;
        v.msgs++;
        return v;
    }

    synchronized void countMessage(char ch, long now) {
        totalMsgs++;
        if (ch == 'A') msgsA++; else if (ch == 'B') msgsB++;
        recent[recentHead] = now;
        recentHead = (recentHead + 1) % recent.length;
    }

    synchronized int messagesLastMinute(long now) {
        int n = 0;
        for (long t : recent) if (t != 0 && now - t < 60000) n++;
        return n;
    }

    synchronized List<Vessel> snapshot() {
        return new ArrayList<Vessel>(map.values());
    }

    synchronized Vessel find(int mmsi) {
        return map.get(mmsi);
    }

    synchronized int size() {
        return map.size();
    }

    synchronized void prune(long now, long maxAgeMs) {
        Iterator<Map.Entry<Integer, Vessel>> it = map.entrySet().iterator();
        while (it.hasNext()) {
            Vessel v = it.next().getValue();
            if (now - v.lastSeen > maxAgeMs) {
                remember(v);
                it.remove();
            }
        }
    }

    private void remember(Vessel v) {
        if (!v.name.isEmpty()) nameCache.put(v.mmsi, new String[]{v.name, v.callsign, String.valueOf(v.shipType)});
    }

    /** Serialiserer kjente navn slik at de vises med en gang neste gang appen startes. */
    synchronized String exportNames() {
        for (Vessel v : map.values()) remember(v);
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (Map.Entry<Integer, String[]> e : nameCache.entrySet()) {
            if (n++ > 3000) break;
            String[] c = e.getValue();
            sb.append(e.getKey()).append('\t').append(clean(c[0])).append('\t').append(clean(c[1])).append('\t').append(c[2]).append('\n');
        }
        return sb.toString();
    }

    synchronized void importNames(String s) {
        if (s == null) return;
        for (String line : s.split("\n")) {
            String[] p = line.split("\t", -1);
            if (p.length < 4) continue;
            try {
                nameCache.put(Integer.parseInt(p[0]), new String[]{p[1], p[2], p[3]});
            } catch (NumberFormatException ignored) { }
        }
    }

    private static String clean(String s) {
        return s.replace('\t', ' ').replace('\n', ' ');
    }
}
