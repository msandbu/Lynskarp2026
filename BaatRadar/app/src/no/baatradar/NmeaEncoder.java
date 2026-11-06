package no.baatradar;

import java.util.ArrayList;
import java.util.List;

/** Lager !AIVDM NMEA-setninger (til OpenCPN, Navionics, osv. via UDP). */
final class NmeaEncoder {
    private NmeaEncoder() {}

    private static int seq;

    static List<String> encode(byte[] bits, int n, char ch) {
        int pad = (6 - n % 6) % 6;
        int chars = (n + pad) / 6;
        StringBuilder p = new StringBuilder(chars);
        for (int i = 0; i < chars; i++) {
            int v = 0;
            for (int k = 0; k < 6; k++) {
                int idx = i * 6 + k;
                v = (v << 1) | (idx < n ? bits[idx] : 0);
            }
            p.append((char) (v < 40 ? v + 48 : v + 56));
        }
        String payload = p.toString();
        int parts = (payload.length() + 59) / 60;
        String id = "";
        if (parts > 1) {
            seq = (seq + 1) % 10;
            id = String.valueOf(seq);
        }
        List<String> out = new ArrayList<String>();
        for (int i = 0; i < parts; i++) {
            String chunk = payload.substring(i * 60, Math.min(payload.length(), (i + 1) * 60));
            String body = "AIVDM," + parts + "," + (i + 1) + "," + id + "," + ch + "," + chunk + "," + (i == parts - 1 ? pad : 0);
            int cs = 0;
            for (int k = 0; k < body.length(); k++) cs ^= body.charAt(k);
            out.add("!" + body + "*" + String.format("%02X", cs));
        }
        return out;
    }

    /** Dekoder en !AIVDM-nyttelast til bit (brukes i tester). */
    static byte[] decodePayload(String payload, int fill) {
        int n = payload.length() * 6 - fill;
        byte[] b = new byte[n];
        for (int i = 0; i < payload.length(); i++) {
            int v = payload.charAt(i) - 48;
            if (v > 40) v -= 8;
            for (int k = 0; k < 6; k++) {
                int idx = i * 6 + k;
                if (idx < n) b[idx] = (byte) ((v >> (5 - k)) & 1);
            }
        }
        return b;
    }
}
