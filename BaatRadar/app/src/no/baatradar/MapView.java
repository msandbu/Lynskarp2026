package no.baatradar;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.util.LruCache;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Enkelt OpenStreetMap-kart med båter, spor og egen posisjon. */
public class MapView extends View {
    interface Listener {
        void onVesselTap(Vessel v);
    }

    VesselStore store;
    Listener listener;
    double lat = 63.0, lon = 10.0, zoom = 5;
    boolean hasMe;
    double myLat, myLon;
    float myAcc;
    Vessel selected;

    private final float dp;
    private final LruCache<String, Bitmap> cache;
    private final Set<String> pending = Collections.synchronizedSet(new HashSet<String>());
    private final Map<String, Long> failed = new ConcurrentHashMap<String, Long>();
    private final ExecutorService pool = Executors.newFixedThreadPool(3);
    private final File diskDir;
    private final Paint tilePaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path boat = new Path();
    private final RectF dst = new RectF();
    private final Rect src = new Rect();
    private final GestureDetector gd;
    private final ScaleGestureDetector sgd;

    public MapView(Context ctx) {
        super(ctx);
        dp = ctx.getResources().getDisplayMetrics().density;
        int mem = (int) Math.min(Runtime.getRuntime().maxMemory() / 6, 64L * 1024 * 1024);
        cache = new LruCache<String, Bitmap>(mem) {
            @Override
            protected int sizeOf(String k, Bitmap b) {
                return b.getByteCount();
            }
        };
        diskDir = new File(ctx.getCacheDir(), "tiles");
        diskDir.mkdirs();
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(1.5f * dp);
        stroke.setColor(0xFF000000);
        text.setTextSize(11 * dp);
        text.setColor(0xFF000000);
        halo.setTextSize(11 * dp);
        halo.setColor(0xDDFFFFFF);
        halo.setStyle(Paint.Style.STROKE);
        halo.setStrokeWidth(3 * dp);
        track.setStyle(Paint.Style.STROKE);
        track.setStrokeWidth(2 * dp);
        boat.moveTo(0, -11 * dp);
        boat.lineTo(6 * dp, 8 * dp);
        boat.lineTo(0, 4 * dp);
        boat.lineTo(-6 * dp, 8 * dp);
        boat.close();

        gd = new GestureDetector(ctx, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onScroll(MotionEvent e1, MotionEvent e2, float dx, float dy) {
                int zi = zi();
                double sc = Math.pow(2, zoom - zi);
                double cx = wx(lon, zi) + dx / sc, cy = wy(lat, zi) + dy / sc;
                lon = wrapLon(lonOf(cx, zi));
                lat = clampLat(latOf(cy, zi));
                invalidate();
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                zoomAt(e.getX(), e.getY(), 1);
                return true;
            }

            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                Vessel v = hit(e.getX(), e.getY());
                selected = v;
                invalidate();
                if (v != null && listener != null) listener.onVesselTap(v);
                return true;
            }
        });
        sgd = new ScaleGestureDetector(ctx, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector d) {
                zoomAt(d.getFocusX(), d.getFocusY(), Math.log(d.getScaleFactor()) / Math.log(2));
                return true;
            }
        });
    }

    void zoomAt(float fx, float fy, double dz) {
        int zi = zi();
        double sc = Math.pow(2, zoom - zi);
        double cx = wx(lon, zi), cy = wy(lat, zi);
        double fLon = lonOf(cx + (fx - getWidth() / 2.0) / sc, zi);
        double fLat = latOf(cy + (fy - getHeight() / 2.0) / sc, zi);
        zoom = Math.max(2, Math.min(18, zoom + dz));
        zi = zi();
        sc = Math.pow(2, zoom - zi);
        cx = wx(fLon, zi) - (fx - getWidth() / 2.0) / sc;
        cy = wy(fLat, zi) - (fy - getHeight() / 2.0) / sc;
        lon = wrapLon(lonOf(cx, zi));
        lat = clampLat(latOf(cy, zi));
        invalidate();
    }

    void centerOn(double la, double lo, double z) {
        lat = la;
        lon = lo;
        if (z > 0) zoom = z;
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        sgd.onTouchEvent(e);
        if (!sgd.isInProgress()) gd.onTouchEvent(e);
        return true;
    }

    private int zi() {
        return (int) Math.floor(zoom);
    }

    static double wx(double lon, int z) {
        return (lon + 180) / 360 * 256.0 * (1 << z);
    }

    static double wy(double lat, int z) {
        double s = Math.sin(Math.toRadians(clampLat(lat)));
        return (0.5 - Math.log((1 + s) / (1 - s)) / (4 * Math.PI)) * 256.0 * (1 << z);
    }

    static double lonOf(double x, int z) {
        return x / (256.0 * (1 << z)) * 360 - 180;
    }

    static double latOf(double y, int z) {
        double n = Math.PI - 2 * Math.PI * y / (256.0 * (1 << z));
        return Math.toDegrees(Math.atan(Math.sinh(n)));
    }

    static double clampLat(double la) {
        return Math.max(-85.05, Math.min(85.05, la));
    }

    static double wrapLon(double lo) {
        while (lo < -180) lo += 360;
        while (lo > 180) lo -= 360;
        return lo;
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        c.drawColor(0xFFAAD3DF);
        int zi = zi();
        double sc = Math.pow(2, zoom - zi);
        double cx = wx(lon, zi), cy = wy(lat, zi);
        int n = 1 << zi;
        int tx0 = (int) Math.floor((cx - w / 2.0 / sc) / 256), tx1 = (int) Math.floor((cx + w / 2.0 / sc) / 256);
        int ty0 = (int) Math.floor((cy - h / 2.0 / sc) / 256), ty1 = (int) Math.floor((cy + h / 2.0 / sc) / 256);
        float ts = (float) (256 * sc);
        for (int ty = ty0; ty <= ty1; ty++) {
            if (ty < 0 || ty >= n) continue;
            for (int tx = tx0; tx <= tx1; tx++) {
                int x = ((tx % n) + n) % n;
                float sx = (float) (w / 2.0 + (tx * 256 - cx) * sc);
                float sy = (float) (h / 2.0 + (ty * 256 - cy) * sc);
                dst.set(sx, sy, sx + ts + 1, sy + ts + 1);
                Bitmap b = tile(zi, x, ty);
                if (b != null) {
                    c.drawBitmap(b, null, dst, tilePaint);
                } else if (zi > 0) {
                    Bitmap p = cache.get((zi - 1) + "/" + (x / 2) + "/" + (ty / 2));
                    if (p != null) {
                        int ox = (x % 2) * 128, oy = (ty % 2) * 128;
                        src.set(ox, oy, ox + 128, oy + 128);
                        c.drawBitmap(p, src, dst, tilePaint);
                    }
                }
            }
        }

        if (store != null) {
            long now = System.currentTimeMillis();
            List<Vessel> list = store.snapshot();
            // spor
            for (Vessel v : list) {
                if (!v.hasPos() || v.trackN == 0) continue;
                if (zoom < 9 && v != selected) continue;
                track.setColor((ShipInfo.color(v) & 0x00FFFFFF) | 0x99000000);
                float px = sx(v.lon, cx, sc, zi, w), py = sy(v.lat, cy, sc, zi, h);
                for (int k = 0; k < v.trackN; k++) {
                    int idx = (v.trackHead - 1 - k + Vessel.TRACK) % Vessel.TRACK;
                    float qx = sx(v.trackLon[idx], cx, sc, zi, w), qy = sy(v.trackLat[idx], cy, sc, zi, h);
                    c.drawLine(px, py, qx, qy, track);
                    px = qx;
                    py = qy;
                }
            }
            for (Vessel v : list) {
                if (!v.hasPos()) continue;
                float x = sx(v.lon, cx, sc, zi, w), y = sy(v.lat, cy, sc, zi, h);
                if (x < -50 || y < -50 || x > w + 50 || y > h + 50) continue;
                drawVessel(c, v, x, y, now);
            }
        }

        if (hasMe) {
            float x = sx(myLon, cx, sc, zi, w), y = sy(myLat, cy, sc, zi, h);
            double mPerPx = 156543.03 * Math.cos(Math.toRadians(myLat)) / Math.pow(2, zoom);
            float r = (float) (myAcc / mPerPx);
            if (r > 8 * dp) {
                fill.setColor(0x302979FF);
                c.drawCircle(x, y, r, fill);
            }
            fill.setColor(0xFFFFFFFF);
            c.drawCircle(x, y, 8 * dp, fill);
            fill.setColor(0xFF2979FF);
            c.drawCircle(x, y, 6 * dp, fill);
        }

        text.setTextSize(9 * dp);
        String attr = "© OpenStreetMap-bidragsytere";
        float tw = text.measureText(attr);
        fill.setColor(0xB0FFFFFF);
        c.drawRect(w - tw - 8 * dp, h - 14 * dp, w, h, fill);
        c.drawText(attr, w - tw - 4 * dp, h - 4 * dp, text);
        text.setTextSize(11 * dp);
    }

    private float sx(double lo, double cx, double sc, int zi, int w) {
        double d = wx(lo, zi) - cx;
        double world = 256.0 * (1 << zi);
        if (d > world / 2) d -= world; else if (d < -world / 2) d += world;
        return (float) (w / 2.0 + d * sc);
    }

    private float sy(double la, double cy, double sc, int zi, int h) {
        return (float) (h / 2.0 + (wy(la, zi) - cy) * sc);
    }

    private void drawVessel(Canvas c, Vessel v, float x, float y, long now) {
        int col = ShipInfo.color(v);
        boolean stale = now - v.lastSeen > 10 * 60000;
        if (stale) col = (col & 0x00FFFFFF) | 0x80000000;
        fill.setColor(col);
        float dir = v.direction();
        if (v.kind == Vessel.KIND_SART) {
            boolean blink = (now / 500) % 2 == 0;
            fill.setColor(blink ? 0xFFFF1744 : 0xFFFFEB3B);
            c.drawCircle(x, y, 10 * dp, fill);
            c.drawCircle(x, y, 10 * dp, stroke);
            postInvalidateDelayed(500);
        } else if (v.kind == Vessel.KIND_BASE) {
            c.drawRect(x - 5 * dp, y - 5 * dp, x + 5 * dp, y + 5 * dp, fill);
            c.drawRect(x - 5 * dp, y - 5 * dp, x + 5 * dp, y + 5 * dp, stroke);
        } else if (v.kind == Vessel.KIND_ATON) {
            Path p = new Path();
            p.moveTo(x, y - 7 * dp); p.lineTo(x + 7 * dp, y); p.lineTo(x, y + 7 * dp); p.lineTo(x - 7 * dp, y); p.close();
            c.drawPath(p, fill);
            c.drawPath(p, stroke);
        } else if (dir >= 0 && (v.sog > 0.5f || v.heading >= 0)) {
            c.save();
            c.translate(x, y);
            c.rotate(dir);
            if (v.sog > 0.5f) {
                float len = (float) Math.min(60 * dp, (12 + v.sog * 2.5) * dp);
                c.drawLine(0, -11 * dp, 0, -len, stroke);
            }
            if (v.kind == Vessel.KIND_SAR_AIR) {
                c.drawRect(-7 * dp, -2 * dp, 7 * dp, 2 * dp, fill);
                c.drawRect(-2 * dp, -9 * dp, 2 * dp, 9 * dp, fill);
            } else {
                c.drawPath(boat, fill);
                c.drawPath(boat, stroke);
            }
            c.restore();
        } else {
            c.drawCircle(x, y, 6 * dp, fill);
            c.drawCircle(x, y, 6 * dp, stroke);
        }
        if (v == selected) {
            stroke.setColor(0xFFFF1744);
            c.drawCircle(x, y, 16 * dp, stroke);
            stroke.setColor(0xFF000000);
        }
        if (zoom >= 10.5 || v == selected || v.kind == Vessel.KIND_SART) {
            String label = v.displayName();
            if (v.sog > 0.5f) label += String.format(java.util.Locale.US, " %.1f kn", v.sog);
            c.drawText(label, x + 12 * dp, y + 4 * dp, halo);
            c.drawText(label, x + 12 * dp, y + 4 * dp, text);
        }
    }

    private Vessel hit(float tx, float ty) {
        if (store == null) return null;
        int w = getWidth(), h = getHeight();
        int zi = zi();
        double sc = Math.pow(2, zoom - zi);
        double cx = wx(lon, zi), cy = wy(lat, zi);
        Vessel best = null;
        float bestD = 30 * dp;
        for (Vessel v : store.snapshot()) {
            if (!v.hasPos()) continue;
            float dx = sx(v.lon, cx, sc, zi, w) - tx, dy = sy(v.lat, cy, sc, zi, h) - ty;
            float d = (float) Math.sqrt(dx * dx + dy * dy);
            if (d < bestD) {
                bestD = d;
                best = v;
            }
        }
        return best;
    }

    private Bitmap tile(final int z, final int x, final int y) {
        final String key = z + "/" + x + "/" + y;
        Bitmap b = cache.get(key);
        if (b != null) return b;
        Long f = failed.get(key);
        if (f != null && System.currentTimeMillis() - f < 30000) return null;
        if (pending.add(key)) {
            pool.execute(new Runnable() {
                @Override
                public void run() {
                    try {
                        Bitmap bm = load(key);
                        if (bm != null) {
                            cache.put(key, bm);
                            failed.remove(key);
                            postInvalidate();
                        } else {
                            failed.put(key, System.currentTimeMillis());
                        }
                    } finally {
                        pending.remove(key);
                    }
                }
            });
        }
        return null;
    }

    private Bitmap load(String key) {
        File file = new File(diskDir, key.replace('/', '_') + ".png");
        if (file.exists() && System.currentTimeMillis() - file.lastModified() < 30L * 86400000L) {
            Bitmap b = BitmapFactory.decodeFile(file.getPath());
            if (b != null) return b;
        }
        HttpURLConnection con = null;
        try {
            con = (HttpURLConnection) new URL("https://tile.openstreetmap.org/" + key + ".png").openConnection();
            con.setRequestProperty("User-Agent", "BaatRadar/1.0 (Android AIS-mottaker; privat bruk)");
            con.setConnectTimeout(8000);
            con.setReadTimeout(10000);
            if (con.getResponseCode() != 200) return file.exists() ? BitmapFactory.decodeFile(file.getPath()) : null;
            InputStream in = con.getInputStream();
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int r;
            while ((r = in.read(buf)) > 0) bos.write(buf, 0, r);
            in.close();
            byte[] data = bos.toByteArray();
            Bitmap b = BitmapFactory.decodeByteArray(data, 0, data.length);
            if (b != null) {
                try {
                    FileOutputStream fo = new FileOutputStream(file);
                    fo.write(data);
                    fo.close();
                } catch (Exception ignored) { }
            }
            return b;
        } catch (Exception e) {
            return file.exists() ? BitmapFactory.decodeFile(file.getPath()) : null;
        } finally {
            if (con != null) con.disconnect();
        }
    }
}
