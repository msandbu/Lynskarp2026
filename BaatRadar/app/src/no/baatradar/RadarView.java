package no.baatradar;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.SweepGradient;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import java.util.List;
import java.util.Locale;

/** Radarskjerm (PPI) med egen posisjon i sentrum og AIS-mål som ekko. Nord opp. */
public class RadarView extends View {
    static final double[] RANGES = {0.5, 1, 2, 4, 8, 16, 32, 64};

    VesselStore store;
    MapView.Listener listener;
    boolean hasMe;
    double myLat, myLon;
    double fbLat = Double.NaN, fbLon = Double.NaN;
    int rangeIdx = 4;

    private final float dp;
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint blip = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sweep = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();
    private final GestureDetector gd;
    private final ScaleGestureDetector sgd;
    private float scaleAcc = 1;
    private float cx, cy, rad;
    private double lat0, lon0;
    private int sweepColorsFor = -1;

    public RadarView(Context ctx) {
        super(ctx);
        dp = ctx.getResources().getDisplayMetrics().density;
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(1 * dp);
        ring.setColor(0xFF1E7A4A);
        text.setColor(0xFF6BFFB0);
        text.setTextSize(11 * dp);
        gd = new GestureDetector(ctx, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                rangeIdx = (rangeIdx + 1) % RANGES.length;
                invalidate();
                return true;
            }

            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                Vessel v = hit(e.getX(), e.getY());
                if (v != null && listener != null) listener.onVesselTap(v);
                return true;
            }
        });
        sgd = new ScaleGestureDetector(ctx, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector d) {
                scaleAcc *= d.getScaleFactor();
                if (scaleAcc > 1.4f && rangeIdx > 0) { rangeIdx--; scaleAcc = 1; invalidate(); }
                if (scaleAcc < 0.7f && rangeIdx < RANGES.length - 1) { rangeIdx++; scaleAcc = 1; invalidate(); }
                return true;
            }
        });
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        sgd.onTouchEvent(e);
        if (!sgd.isInProgress()) gd.onTouchEvent(e);
        return true;
    }

    private boolean center() {
        if (hasMe) {
            lat0 = myLat;
            lon0 = myLon;
            return true;
        }
        if (!Double.isNaN(fbLat)) {
            lat0 = fbLat;
            lon0 = fbLon;
            return true;
        }
        return false;
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        c.drawColor(0xFF020D08);
        cx = w / 2f;
        cy = h / 2f;
        rad = Math.min(w, h) / 2f - 24 * dp;
        long now = System.currentTimeMillis();
        float sweepAngle = (now % 4000) / 4000f * 360f; // grader fra nord, med klokka

        blip.setColor(0xFF04200F);
        c.drawCircle(cx, cy, rad, blip);
        for (int i = 1; i <= 4; i++) c.drawCircle(cx, cy, rad * i / 4f, ring);
        for (int a = 0; a < 360; a += 30) {
            double r = Math.toRadians(a);
            c.drawLine(cx, cy, cx + (float) (Math.sin(r) * rad), cy - (float) (Math.cos(r) * rad), ring);
        }
        text.setTextAlign(Paint.Align.CENTER);
        text.setTextSize(13 * dp);
        c.drawText("N", cx, cy - rad - 6 * dp, text);
        c.drawText("S", cx, cy + rad + 16 * dp, text);
        c.drawText("Ø", cx + rad + 10 * dp, cy + 5 * dp, text);
        c.drawText("V", cx - rad - 10 * dp, cy + 5 * dp, text);
        text.setTextSize(10 * dp);
        double range = RANGES[rangeIdx];
        for (int i = 1; i <= 4; i++) {
            c.drawText(fmtNm(range * i / 4), cx + 4 * dp, cy - rad * i / 4f + 12 * dp, text);
        }

        // sveip
        if (sweepColorsFor != (int) rad) {
            sweep.setShader(new SweepGradient(0, 0, new int[]{0x00000000, 0x00000000, 0x5533FF99}, new float[]{0f, 0.75f, 1f}));
            sweepColorsFor = (int) rad;
        }
        c.save();
        c.translate(cx, cy);
        c.rotate(sweepAngle - 90);
        oval.set(-rad, -rad, rad, rad);
        c.drawArc(oval, 0, 360, true, sweep);
        c.restore();

        text.setTextAlign(Paint.Align.LEFT);
        text.setTextSize(12 * dp);
        boolean ok = center();
        String info = "Rekkevidde " + fmtNm(range) + "  ·  dobbelttrykk/knip for å endre";
        c.drawText(info, 8 * dp, 16 * dp, text);
        if (!ok) {
            text.setTextAlign(Paint.Align.CENTER);
            c.drawText("Venter på GPS-posisjon eller første båt …", cx, cy + rad / 2, text);
            text.setTextAlign(Paint.Align.LEFT);
        } else {
            c.drawText(hasMe ? "Sentrum: din posisjon" : "Sentrum: kartets midtpunkt (ingen GPS)", 8 * dp, h - 8 * dp, text);
        }

        // egen båt
        blip.setColor(0xFF4FC3F7);
        c.drawCircle(cx, cy, 4 * dp, blip);

        if (ok && store != null) {
            List<Vessel> list = store.snapshot();
            int shown = 0;
            for (Vessel v : list) {
                if (!v.hasPos()) continue;
                double dist = ShipInfo.distNm(lat0, lon0, v.lat, v.lon);
                if (dist > range) continue;
                double brg = ShipInfo.bearing(lat0, lon0, v.lat, v.lon);
                float r = (float) (dist / range * rad);
                float x = cx + (float) (Math.sin(Math.toRadians(brg)) * r);
                float y = cy - (float) (Math.cos(Math.toRadians(brg)) * r);
                // ekko lyser opp når sveipet passerer og blekner deretter
                float since = ((sweepAngle - (float) brg) % 360 + 360) % 360;
                float glow = 1f - since / 360f;
                int a = (int) (90 + 165 * glow);
                int base = v.kind == Vessel.KIND_SART ? 0xFF1744 : (now - v.lastSeen > 600000 ? 0x2E7D57 : 0x6BFFB0);
                blip.setColor((a << 24) | base);
                c.drawCircle(x, y, (v.kind == Vessel.KIND_SART ? 7 : 4.5f) * dp, blip);
                float dir = v.direction();
                if (v.sog > 0.5f && dir >= 0) {
                    // vektor: posisjon om 6 minutter
                    double nm6 = v.sog / 10.0;
                    float vl = (float) (nm6 / range * rad);
                    vl = Math.max(vl, 8 * dp);
                    blip.setStrokeWidth(1.5f * dp);
                    c.drawLine(x, y, x + (float) Math.sin(Math.toRadians(dir)) * vl, y - (float) Math.cos(Math.toRadians(dir)) * vl, blip);
                }
                if (shown < 40 || v.kind == Vessel.KIND_SART) {
                    text.setTextSize(10 * dp);
                    text.setColor((a << 24) | 0x6BFFB0);
                    c.drawText(v.displayName(), x + 7 * dp, y + 3 * dp, text);
                    text.setColor(0xFF6BFFB0);
                    shown++;
                }
            }
        }
        if (getVisibility() == VISIBLE) postInvalidateDelayed(40);
    }

    private Vessel hit(float tx, float ty) {
        if (store == null || !center()) return null;
        double range = RANGES[rangeIdx];
        Vessel best = null;
        float bestD = 30 * dp;
        for (Vessel v : store.snapshot()) {
            if (!v.hasPos()) continue;
            double dist = ShipInfo.distNm(lat0, lon0, v.lat, v.lon);
            if (dist > range) continue;
            double brg = Math.toRadians(ShipInfo.bearing(lat0, lon0, v.lat, v.lon));
            float r = (float) (dist / range * rad);
            float dx = cx + (float) (Math.sin(brg) * r) - tx, dy = cy - (float) (Math.cos(brg) * r) - ty;
            float d = (float) Math.sqrt(dx * dx + dy * dy);
            if (d < bestD) { bestD = d; best = v; }
        }
        return best;
    }

    private static String fmtNm(double nm) {
        if (nm < 1) return String.format(Locale.US, "%.2f nm", nm);
        if (nm == Math.floor(nm)) return String.format(Locale.US, "%.0f nm", nm);
        return String.format(Locale.US, "%.1f nm", nm);
    }
}
