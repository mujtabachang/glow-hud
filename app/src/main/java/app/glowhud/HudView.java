package app.glowhud;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.view.View;

/** Draws the display: glowing lines on pure black, so that only the lines show in the glass. */
final class HudView extends View {
    private static final Typeface NARROW = Typeface.create("sans-serif-condensed", Typeface.BOLD);
    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final Typeface WIDE = Typeface.create("sans-serif-black", Typeface.NORMAL);
    private static final Typeface ITALIC = Typeface.create("sans-serif-black", Typeface.ITALIC);
    private static final int L = 0, C = 1, R = 2, RED = 0xFFFF3B4E, AMBER = 0xFFFFC533;
    private static final Paint.Align[] ALIGN = {Paint.Align.LEFT, Paint.Align.CENTER, Paint.Align.RIGHT};

    HudData.Source source;
    int layout, color = Prefs.COLORS[0];
    boolean mirror;
    /** Text shown the right way up for whoever holds the phone, or null. */
    String[] hint;

    private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG), pic = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Path path = new Path(), path2 = new Path(), path3 = new Path();
    private final RectF box = new RectF();
    private float u, w, h, m;       // u is 1/100 of the height, m the side margin
    private HudData d;
    private long now;
    private final Runnable tick = this::invalidate;

    HudView(Context c) {
        super(c);
        setBackgroundColor(Color.BLACK);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
    }

    @Override protected void onDraw(Canvas c) {
        now = SystemClock.elapsedRealtime();
        w = getWidth(); h = getHeight();
        u = Math.min(h / 100, w / 170);
        m = Math.max(5 * u, w * 0.045f);
        if (source != null) {
            d = source.frame(now);
            c.save();
            if (mirror) c.scale(1, -1, 0, h / 2);
            c.translate(0, (h - 100 * u) / 2);
            h = 100 * u;
            switch (layout) {
                case 1: classic(c); break;
                case 2: sport(c); break;
                case 3: street(c); break;
                default: runway(c);
            }
            frame(c);
            c.restore();
        }
        if (hint != null) {
            h = getHeight();
            fill.setShader(null);
            fill.setColor(0xD0000000);
            c.drawRect(0, 0, w, h, fill);
            for (int i = 0; i < hint.length; i++)
                text(c, hint[i], w / 2, h / 2 + (i - (hint.length - 1) / 2f) * 12 * u + 2 * u, (i == 0 ? 8 : 6) * u, MEDIUM, i == 0 ? color : 0xFFFFFFFF, C);
        }
        removeCallbacks(tick);
        postDelayed(tick, 30);
    }

    // ---- pieces every layout shares ----

    private static int dim(int c, float a) { return (c & 0xFFFFFF) | Math.round((c >>> 24) * a) << 24; }

    private float text(Canvas c, String s, float x, float y, float size, Typeface f, int col, int align) {
        if (s == null || s.isEmpty()) return 0;
        tp.setTypeface(f);
        tp.setTextSize(size);
        tp.setTextAlign(ALIGN[align]);
        tp.setColor(col);
        tp.setShadowLayer(Math.min(24, size * 0.25f), 0, 0, dim(col, 0.8f));
        c.drawText(s, x, y, tp);
        return tp.measureText(s);
    }

    private String fit(String s, float size, Typeface f, float width) {
        if (s == null) return "";
        tp.setTypeface(f);
        tp.setTextSize(size);
        return TextUtils.ellipsize(s, tp, width, TextUtils.TruncateAt.END).toString();
    }

    /** A line with a soft wide pass under a sharp one. */
    private void glow(Canvas c, Path s, float width, int col) {
        p.setShader(null);
        p.setColor(dim(col, 0.13f)); p.setStrokeWidth(width * 4); c.drawPath(s, p);
        p.setColor(dim(col, 0.28f)); p.setStrokeWidth(width * 2.1f); c.drawPath(s, p);
        p.setColor(col); p.setStrokeWidth(width); c.drawPath(s, p);
    }

    private void solid(Canvas c, Path s, int col) {
        fill.setShader(null);
        fill.setColor(col);
        c.drawPath(s, fill);
    }

    private void frame(Canvas c) {
        String clock = DateFormat.getTimeFormat(getContext()).format(System.currentTimeMillis());
        text(c, clock, m, 9 * u, 5.4f * u, MEDIUM, color, L);
        Nav n = d.nav;
        if (n != null) {
            float r = w - m;
            if (n.remain != null) r -= text(c, n.remain, r, 9 * u, 5.4f * u, MEDIUM, dim(color, 0.62f), R) + 2.5f * u;
            if (n.eta != null) text(c, n.eta, r, 9 * u, 5.4f * u, MEDIUM, color, R);
        }
        String top = d.note != null ? d.note : d.here;
        text(c, fit(top, 5.4f * u, MEDIUM, w * 0.42f), w / 2, 9 * u, 5.4f * u, MEDIUM, d.note != null ? AMBER : color, C);

        float y = 97 * u;
        if (d.song != null) {
            text(c, "♪", m, y, 5 * u, MEDIUM, color, L);
            String s = fit(d.song, 4.4f * u, MEDIUM, w * 0.2f);
            float sw = text(c, s, m + 6 * u, y, 4.4f * u, MEDIUM, color, L);
            if (d.artist != null) text(c, fit(d.artist, 4.4f * u, MEDIUM, w * 0.14f), m + 8 * u + sw, y, 4.4f * u, MEDIUM, dim(color, 0.55f), L);
            if (d.songAt >= 0) {
                float x0 = m + 6 * u, x1 = m + w * 0.36f;
                p.setStrokeWidth(0.5f * u);
                p.setColor(dim(color, 0.25f)); c.drawLine(x0, y + 1.9f * u, x1, y + 1.9f * u, p);
                p.setColor(color); c.drawLine(x0, y + 1.9f * u, x0 + (x1 - x0) * d.songAt, y + 1.9f * u, p);
            }
        }
        float r = w - m;
        if (!Double.isNaN(d.volts)) r -= text(c, String.format(java.util.Locale.US, "%.1f V", d.volts), r, y, 4.6f * u, MEDIUM, color, R) + 5 * u;
        if (!Double.isNaN(d.temp)) {
            boolean hot = d.temp > 112;
            text(c, d.miles ? Math.round(d.temp * 1.8 + 32) + " °F" : Math.round(d.temp) + " °C", r, y, 4.6f * u, MEDIUM, hot ? RED : color, R);
        }
        // Classic and Sport have the speed at the top, so the warning goes below it there.
        if (d.alert != 0) alert(c, layout == 1 ? w * 0.45f : w / 2, (layout == 1 ? 84 : layout == 2 ? 83 : 21.5f) * u);
    }

    private int speedColor() { return d.over() && now % 900 < 600 ? RED : color; }
    private String speedText() { return d.speed < 0 ? "--" : String.valueOf(Fmt.speed(d.speed, d.miles)); }
    private String unit() { return d.miles ? "MPH" : "km/h"; }

    /** The sign used where the car is: a plate with mph, a red ring with km/h. */
    private void limit(Canvas c, float cx, float cy, float s, int kmh) {
        if (kmh <= 0) return;
        String v = String.valueOf(Fmt.limit(kmh, d.miles));
        if (d.miles) {
            box.set(cx - s * 0.42f, cy - s * 0.5f, cx + s * 0.42f, cy + s * 0.5f);
            path3.rewind();
            path3.addRoundRect(box, s * 0.1f, s * 0.1f, Path.Direction.CW);
            glow(c, path3, s * 0.045f, color);
            text(c, "SPEED", cx, cy - s * 0.25f, s * 0.15f, MEDIUM, color, C);
            text(c, "LIMIT", cx, cy - s * 0.09f, s * 0.15f, MEDIUM, color, C);
            text(c, v, cx, cy + s * 0.36f, s * (v.length() > 2 ? 0.38f : 0.46f), WIDE, color, C);
        } else {
            path3.rewind();
            path3.addCircle(cx, cy, s * 0.46f, Path.Direction.CW);
            glow(c, path3, s * 0.075f, RED);
            text(c, v, cx, cy + s * 0.16f, s * (v.length() > 2 ? 0.36f : 0.46f), WIDE, color, C);
        }
    }

    private void alert(Canvas c, float cx, float y) {
        boolean cam = d.alert == HudData.CAMERA;
        float s = 13 * u, x = cx - 21 * u;
        fill.setShader(null);
        fill.setColor(0xE6000000);
        if (d.alert >= Levels.UP) { level(c, x, cx, y, s); return; }
        c.drawRect(x - s * 0.7f, y - s * 0.62f, cx + 34 * u, y + s * 0.66f, fill);
        int edge = cam ? RED : AMBER;
        box.set(x - s / 2, y - s / 2, x + s / 2, y + s / 2);
        path.rewind();
        if (cam) {
            path.addRoundRect(box, s * 0.24f, s * 0.24f, Path.Direction.CW);
            glow(c, path, now % 800 < 500 ? 1.1f * u : 0.6f * u, edge);
            camera(c, x, y, s * 0.54f, color);
        } else {
            path.moveTo(x, y - s * 0.5f); path.lineTo(x + s * 0.55f, y + s * 0.45f); path.lineTo(x - s * 0.55f, y + s * 0.45f); path.close();
            glow(c, path, 0.9f * u, edge);
            path.rewind();
            path.moveTo(x - s * 0.3f, y + s * 0.26f); path.quadTo(x, y - s * 0.24f, x + s * 0.3f, y + s * 0.26f); path.close();
            solid(c, path, edge);
        }
        float tx = x + s * 0.8f;
        text(c, cam ? "SPEED CAM" : "BUMP", tx, y - 3.2f * u, 3.8f * u, MEDIUM, color, L);
        text(c, Fmt.dist(d.alertIn, d.miles, false), tx, y + 4.6f * u, 7.6f * u, MEDIUM, color, L);
        float x1 = tx + 25 * u, k = (float) Math.max(0, Math.min(1, 1 - d.alertIn / d.alertFrom));
        p.setStrokeWidth(0.9f * u);
        p.setColor(dim(color, 0.3f)); c.drawLine(tx, y + 7.4f * u, x1, y + 7.4f * u, p);
        p.setColor(color); c.drawLine(tx, y + 7.4f * u, tx + (x1 - tx) * k, y + 7.4f * u, p);
        if (cam) limit(c, x1 + 8 * u, y, 14 * u, d.alertLimit > 0 ? d.alertLimit : d.limit);
    }

    /** Which way to go where a flyover or an underpass splits off: the way to take is bright, the other one faint. */
    private void level(Canvas c, float x, float cx, float y, float s) {
        boolean fly = d.alert == Levels.UP || d.alert == Levels.UNDER, take = d.alert == Levels.UP || d.alert == Levels.DOWN;
        c.drawRect(x - s, y - s * 0.75f, cx + 40 * u, y + s * 0.75f, fill);
        float l = x - s * 0.75f, r = x + s * 0.5f, base = y + (fly ? s * 0.42f : -s * 0.36f), far = y + (fly ? -s * 0.36f : s * 0.42f);
        for (int pass = 0; pass < 2; pass++) {
            boolean ramp = (pass == 1) == take;         // the bright one is drawn last
            float end = ramp ? far : base;
            path.rewind();
            path.moveTo(l, base);
            if (ramp) path.cubicTo(x - s * 0.1f, base, x - s * 0.3f, far, r, far); else path.lineTo(r, base);
            if (pass == 0) { line(c, path, 0.9f * u, dim(color, 0.35f)); continue; }
            glow(c, path, (now % 900 < 600 ? 1.9f : 1.4f) * u, color);
            path.rewind();
            path.moveTo(r + s * 0.3f, end); path.lineTo(r - s * 0.06f, end - s * 0.24f); path.lineTo(r - s * 0.06f, end + s * 0.24f); path.close();
            solid(c, path, color);
        }
        String[] t = Levels.sign(d.alert);
        float tx = x + s * 1.02f;
        text(c, t[0], tx, y - 1.2f * u, 6.6f * u, NARROW, color, L);
        text(c, t[1], tx, y + 3.4f * u, 3.6f * u, MEDIUM, dim(color, 0.75f), L);
        text(c, Fmt.dist(d.alertIn, d.miles, false), tx, y + 8.8f * u, 5 * u, MEDIUM, color, L);
    }

    private void camera(Canvas c, float x, float y, float s, int col) {
        path2.rewind();
        path2.setFillType(Path.FillType.EVEN_ODD);
        box.set(x - s * 0.55f, y - s * 0.3f, x + s * 0.55f, y + s * 0.42f);
        path2.addRoundRect(box, s * 0.12f, s * 0.12f, Path.Direction.CW);
        path2.addCircle(x, y + s * 0.05f, s * 0.25f, Path.Direction.CW);
        path2.addCircle(x, y + s * 0.05f, s * 0.14f, Path.Direction.CW);
        solid(c, path2, col);
        path2.rewind();
        path2.setFillType(Path.FillType.WINDING);
        path2.moveTo(x - s * 0.26f, y - s * 0.31f); path2.lineTo(x - s * 0.16f, y - s * 0.46f);
        path2.lineTo(x + s * 0.16f, y - s * 0.46f); path2.lineTo(x + s * 0.26f, y - s * 0.31f); path2.close();
        solid(c, path2, col);
    }

    /** The next-turn arrow in a square: Google Maps' own picture in the display colour, or a drawn one. */
    private void arrow(Canvas c, Nav n, float cx, float cy, float s) {
        if (n.icon != null) {
            pic.setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN));
            float r = s * 0.62f;    // the picture has a margin of its own
            box.set(cx - r, cy - r, cx + r, cy + r);
            c.drawBitmap(n.icon, null, box, pic);
        } else glyph(c, n.turn, cx, cy, s, color, true);
    }

    private void glyph(Canvas c, int turn, float cx, float cy, float s, int col, boolean glow) {
        int kind = Turn.kind(turn);
        if (kind == Turn.NONE) return;
        path.rewind();
        float t = s * 0.15f, hx, hy, a;
        if (kind == Turn.ARRIVE) {
            path.addCircle(cx, cy - s * 0.14f, s * 0.26f, Path.Direction.CW);
            path.moveTo(cx, cy + s * 0.12f); path.lineTo(cx, cy + s * 0.46f);
            if (glow) glow(c, path, t * 0.8f, col); else line(c, path, t * 0.8f, col);
            path2.rewind(); path2.addCircle(cx, cy - s * 0.14f, s * 0.1f, Path.Direction.CW);
            solid(c, path2, col);
            return;
        }
        if ((turn & Turn.ROUNDABOUT) != 0) {
            a = (float) Math.toRadians(Turn.angle(turn));
            float r = s * 0.2f, sin = (float) Math.sin(a), cos = (float) Math.cos(a);
            path.addCircle(cx, cy, r, Path.Direction.CW);
            path.moveTo(cx, cy + r); path.lineTo(cx, cy + s * 0.5f);
            path.moveTo(cx + sin * r, cy - cos * r);
            hx = cx + sin * s * 0.32f; hy = cy - cos * s * 0.32f;
            path.lineTo(hx, hy);
            t *= 0.75f;
        } else if (kind == Turn.UTURN_LEFT || kind == Turn.UTURN_RIGHT) {
            float k = kind == Turn.UTURN_LEFT ? 1 : -1, r = s * 0.2f;
            path.moveTo(cx + k * r, cy + s * 0.5f);
            path.lineTo(cx + k * r, cy - s * 0.12f);
            path.cubicTo(cx + k * r, cy - s * 0.42f, cx - k * r, cy - s * 0.42f, cx - k * r, cy - s * 0.12f);
            hx = cx - k * r; hy = cy + s * 0.08f;
            path.lineTo(hx, hy);
            a = (float) Math.PI;
        } else {
            a = (float) Math.toRadians(Turn.angle(turn));
            float sin = (float) Math.sin(a), cos = (float) Math.cos(a);
            float bx = cx - sin * s * 0.24f, by = cy - s * 0.08f + (1 - cos) * -s * 0.06f, leg = kind == Turn.STRAIGHT ? s * 0.18f : s * 0.36f;
            path.moveTo(bx, cy + s * 0.5f);
            path.lineTo(bx, by + s * 0.14f);
            path.quadTo(bx, by, bx + sin * s * 0.14f, by - cos * s * 0.14f);
            hx = bx + sin * leg; hy = by - cos * leg;
            path.lineTo(hx, hy);
        }
        if (glow) glow(c, path, t, col); else line(c, path, t, col);
        float sin = (float) Math.sin(a), cos = (float) Math.cos(a), len = t * 1.75f, wide = t * 1.75f;
        path2.rewind();
        path2.moveTo(hx + sin * len, hy - cos * len);
        path2.lineTo(hx + cos * wide, hy + sin * wide);
        path2.lineTo(hx - cos * wide, hy - sin * wide);
        path2.close();
        solid(c, path2, col);
    }

    private void line(Canvas c, Path s, float width, int col) {
        p.setShader(null); p.setStrokeWidth(width); p.setColor(col); c.drawPath(s, p);
    }

    /** Number big, unit small, right edge or left edge at x. */
    private void distance(Canvas c, String s, float x, float y, float size, Typeface f, int align) {
        if (s == null) return;
        int cut = s.lastIndexOf(' ');
        String num = cut > 0 ? s.substring(0, cut) : s, unit = cut > 0 ? s.substring(cut + 1) : "";
        if (align == R) {
            float uw = text(c, unit, x, y, size * 0.45f, f, color, R);
            text(c, num, x - uw - size * 0.12f, y, size, f, color, R);
        } else {
            float nw = text(c, num, x, y, size, f, color, L);
            text(c, unit, x + nw + size * 0.12f, y, size * 0.45f, f, color, L);
        }
    }

    private void lanes(Canvas c, int[] lanes, float right, float cy, float s) {
        float step = s * 1.15f, x = right - step * lanes.length + step / 2;
        for (int i = 0; i < lanes.length; i++, x += step) {
            boolean ok = (lanes[i] & Nav.LANE_OK) != 0;
            glyph(c, lanes[i] & ~Nav.LANE_OK, x, cy, s, dim(color, ok ? 1 : 0.35f), ok);
            if (i > 0) {
                p.setStrokeWidth(0.35f * u); p.setColor(dim(color, 0.35f));
                for (int k = -1; k <= 1; k++) c.drawLine(x - step / 2, cy + k * s * 0.35f - s * 0.1f, x - step / 2, cy + k * s * 0.35f + s * 0.1f, p);
            }
        }
    }

    // ---- the road in 3D ----

    private float rcx, horizon, depth, focal;
    private double sin, cos;
    private static final double EYE = 22;           // metres the viewpoint sits behind the car
    private final float[] q = new float[2];

    /** World metres to the screen. False when the point is behind the viewer. */
    private boolean project(double x, double y) {
        double dx = x - d.ex, dy = y - d.ey;
        return project2(dx * cos - dy * sin, dx * sin + dy * cos);
    }

    private boolean project2(double right, double ahead) {
        double z = ahead + EYE;
        if (z < 6) return false;
        q[0] = (float) (rcx + focal * right / z);
        q[1] = (float) (horizon + depth * EYE / z);
        return true;
    }

    private void aim() {
        double a = Math.toRadians(d.eh);
        sin = Math.sin(a);
        cos = Math.cos(a);
    }

    private void road3d(Canvas c, float cx, float top, float bottom, float half) {
        rcx = cx; horizon = top; depth = bottom - top; focal = depth * 1.5f;
        aim();
        c.save();
        c.clipRect(cx - half, top - 14 * u, cx + half, bottom + u);
        // side streets
        p.setShader(null);
        p.setStrokeCap(Paint.Cap.BUTT);     // round ends would show as dots where pieces overlap
        float[] s = d.streets;
        for (int i = 0; i + 3 < s.length; i += 4) {
            double x1 = s[i] - d.ex, y1 = s[i + 1] - d.ey, x2 = s[i + 2] - d.ex, y2 = s[i + 3] - d.ey;
            double r1 = x1 * cos - y1 * sin, f1 = x1 * sin + y1 * cos, r2 = x2 * cos - y2 * sin, f2 = x2 * sin + y2 * cos;
            double near = 7 - EYE;
            if (f1 < near && f2 < near) continue;
            if (f1 < near) { r1 += (r2 - r1) * (near - f1) / (f2 - f1); f1 = near; }
            if (f2 < near) { r2 += (r1 - r2) * (near - f2) / (f1 - f2); f2 = near; }
            double mid = Math.max(0, (f1 + f2) / 2);
            if (mid > 420) continue;
            project2(r1, f1);
            float ax = q[0], ay = q[1];
            project2(r2, f2);
            p.setStrokeWidth((float) (0.7 - mid / 900) * u);
            p.setColor(dim(color, (float) (0.4 - mid / 1300)));
            c.drawLine(ax, ay, q[0], q[1], p);
        }
        p.setStrokeCap(Paint.Cap.ROUND);
        if (d.path != null && d.path.n > 1) ribbon(c);
        for (double[] b : d.bumps) post(c, b, false);
        for (double[] b : d.cams) post(c, b, true);
        c.restore();
        // the car
        float y = bottom - 9 * u, k = 5.2f * u;
        path.rewind();
        path.moveTo(cx, y - k); path.lineTo(cx + k * 0.8f, y + k * 0.75f); path.lineTo(cx, y + k * 0.35f); path.lineTo(cx - k * 0.8f, y + k * 0.75f); path.close();
        p.setStrokeWidth(2.4f * u); p.setColor(0xFF000000); c.drawPath(path, p);
        solid(c, path, color);
    }

    private final float[] lx = new float[160], ly = new float[160], rx = new float[160], ry = new float[160];

    private void ribbon(Canvas c) {
        Line l = d.path;
        double at = l.project(d.ex, d.ey)[0];
        int n = 0;
        double wide = 2.7;
        for (double s = at - 14; s < at + 420 && s < l.len() && n < lx.length; s += Math.max(2.5, (s - at) * 0.035)) {
            // averaging a few metres rounds the corners
            double x0 = l.xAt(s - 7), y0 = l.yAt(s - 7), x1 = l.xAt(s + 7), y1 = l.yAt(s + 7);
            double x = (x0 + x1 + 2 * (l.xAt(s - 3.5) + l.xAt(s) + l.xAt(s + 3.5))) / 8, y = (y0 + y1 + 2 * (l.yAt(s - 3.5) + l.yAt(s) + l.yAt(s + 3.5))) / 8;
            double tx = x1 - x0, ty = y1 - y0, len = Math.max(0.01, Math.hypot(tx, ty));
            double ox = ty / len * wide, oy = -tx / len * wide;
            if (!project(x - ox, y - oy)) continue;
            lx[n] = q[0]; ly[n] = q[1];
            if (!project(x + ox, y + oy)) continue;
            rx[n] = q[0]; ry[n++] = q[1];
        }
        if (n < 2) return;
        path.rewind(); path2.rewind(); path3.rewind();
        path.moveTo(lx[0], ly[0]); path2.moveTo(lx[0], ly[0]); path3.moveTo(rx[0], ry[0]);
        for (int i = 1; i < n; i++) { path.lineTo(lx[i], ly[i]); path2.lineTo(lx[i], ly[i]); path3.lineTo(rx[i], ry[i]); }
        for (int i = n - 1; i >= 0; i--) path.lineTo(rx[i], ry[i]);
        path.close();
        float bottom = horizon + depth;
        fill.setColor(0xFFFFFFFF);
        fill.setShader(new LinearGradient(0, horizon, 0, bottom, new int[]{dim(color, 0.5f), dim(color, 0.3f), dim(color, 0.02f)}, new float[]{0, 0.6f, 1}, Shader.TileMode.CLAMP));
        c.drawPath(path, fill);
        fill.setShader(null);
        Shader fade = new LinearGradient(0, horizon, 0, bottom, new int[]{color, color, dim(color, 0)}, new float[]{0, 0.72f, 1}, Shader.TileMode.CLAMP);
        for (Path e : new Path[]{path2, path3}) {
            p.setShader(fade); p.setColor(0xFFFFFFFF);
            p.setAlpha(45); p.setStrokeWidth(3.4f * u); c.drawPath(e, p);
            p.setAlpha(255); p.setStrokeWidth(0.85f * u); c.drawPath(e, p);
        }
        p.setShader(null);
        // moving marks on the road
        for (double s = at + 20 - d.travelled % 20; s < at + 170; s += 20) {
            if (s - at < 8 || s > l.len()) continue;
            double t = Math.toRadians(l.headingAt(s)), x = l.xAt(s), y = l.yAt(s), sx = Math.cos(t) * 1.7, sy = -Math.sin(t) * 1.7;
            path.rewind();
            if (!project(x - sx, y - sy)) continue;
            path.moveTo(q[0], q[1]);
            project(x + Math.sin(t) * 2.4, y + Math.cos(t) * 2.4); path.lineTo(q[0], q[1]);
            project(x + sx, y + sy); path.lineTo(q[0], q[1]);
            line(c, path, (float) Math.max(0.25, 0.8 - (s - at) / 260) * u, dim(color, (float) Math.max(0.2, 0.9 - (s - at) / 220)));
        }
        // chevrons over the turn
        if (d.turnAt > at && d.turnAt - at < 420 && d.nav != null && Turn.bends(d.nav.turn) && project(l.xAt(d.turnAt), l.yAt(d.turnAt))) {
            boolean left = Turn.angle(d.nav.turn) < 0;
            float s = Math.max(3 * u, Math.min(11 * u, (float) (focal * 5.5 / (d.turnAt - at + EYE)))), cy = q[1] - s * 1.15f, k = left ? -1 : 1;
            for (int i = 0; i < 3; i++) {
                float x = q[0] + k * (i - 1) * s * 0.62f;
                path.rewind();
                path.moveTo(x - k * s * 0.22f, cy - s * 0.5f); path.lineTo(x + k * s * 0.22f, cy); path.lineTo(x - k * s * 0.22f, cy + s * 0.5f);
                line(c, path, s * 0.19f, dim(color, (now / 220) % 4 > i ? 1 : 0.35f));
            }
        }
    }

    private void post(Canvas c, double[] b, boolean cam) {
        double dx = b[0] - d.ex, dy = b[1] - d.ey, ahead = dx * sin + dy * cos;
        if (ahead < 4 || ahead > 380 || !project(b[0], b[1])) return;
        float s = Math.max(2.2f * u, Math.min(8 * u, (float) (focal * 3 / (ahead + EYE)))), x = q[0], y = q[1];
        p.setStrokeWidth(0.4f * u); p.setColor(cam ? RED : AMBER);
        c.drawLine(x, y, x, y - s, p);
        if (cam) { camera(c, x, y - s * 1.5f, s, RED); return; }
        path.rewind();
        path.moveTo(x, y - s * 1.9f); path.lineTo(x + s * 0.5f, y - s); path.lineTo(x - s * 0.5f, y - s); path.close();
        line(c, path, 0.45f * u, AMBER);
    }

    /** The road from above with the car near the bottom. */
    private void map2d(Canvas c, float cx, float carY, float metresPerU, float lineWidth) {
        aim();
        float k = u / metresPerU;
        p.setShader(null);
        p.setStrokeWidth(0.45f * u); p.setColor(dim(color, 0.4f));
        float[] s = d.streets;
        for (int i = 0; i + 3 < s.length; i += 4) {
            double x1 = s[i] - d.ex, y1 = s[i + 1] - d.ey, x2 = s[i + 2] - d.ex, y2 = s[i + 3] - d.ey;
            c.drawLine(cx + (float) (x1 * cos - y1 * sin) * k, carY - (float) (x1 * sin + y1 * cos) * k,
                    cx + (float) (x2 * cos - y2 * sin) * k, carY - (float) (x2 * sin + y2 * cos) * k, p);
        }
        if (d.path != null && d.path.n > 1) {
            double at = d.path.project(d.ex, d.ey)[0];
            path.rewind();
            path.moveTo(cx, carY);
            for (double t = at + 4; t < at + 900 && t < d.path.len(); t += 8) {
                double x = d.path.xAt(t) - d.ex, y = d.path.yAt(t) - d.ey;
                path.lineTo(cx + (float) (x * cos - y * sin) * k, carY - (float) (x * sin + y * cos) * k);
            }
            glow(c, path, lineWidth, color);
        }
        float t = 3.4f * u;
        path.rewind();
        path.moveTo(cx, carY - t); path.lineTo(cx + t * 0.8f, carY + t * 0.75f); path.lineTo(cx, carY + t * 0.35f); path.lineTo(cx - t * 0.8f, carY + t * 0.75f); path.close();
        p.setStrokeWidth(1.8f * u); p.setColor(0xFF000000); c.drawPath(path, p);
        solid(c, path, color);
    }

    // ---- the four layouts ----

    private void runway(Canvas c) {
        road3d(c, w / 2, 24 * u, 91 * u, w * 0.23f);
        String s = speedText();
        text(c, s, m, 52 * u, (s.length() > 2 ? 37 : 44) * u, NARROW, speedColor(), L);
        text(c, unit(), m + u, 61 * u, 5.6f * u, MEDIUM, color, L);
        limit(c, m + 9.5f * u, 75.5f * u, 19 * u, d.limit);
        Nav n = d.nav;
        if (n == null) return;
        float r = w - m;
        arrow(c, n, r - 9 * u, 26 * u, 18 * u);
        if (n.then != Turn.NONE) {
            glyph(c, n.then, r - 26 * u, 29 * u, 8 * u, dim(color, 0.75f), false);
            text(c, "then", r - 32 * u, 31 * u, 5.2f * u, MEDIUM, dim(color, 0.75f), R);
        }
        distance(c, n.dist, r, 56 * u, 20 * u, NARROW, R);
        float y = 68 * u;
        if (n.lanes != null) { lanes(c, n.lanes, r, 66 * u, 9 * u); y = 80 * u; }
        text(c, fit(n.road, 5.8f * u, MEDIUM, w * 0.27f), r, y, 5.8f * u, MEDIUM, color, R);
    }

    private void classic(Canvas c) {
        String s = speedText();
        float cx = w * 0.45f;
        text(c, s, cx, 60 * u, (s.length() > 2 ? 40 : 48) * u, MEDIUM, speedColor(), C);
        text(c, unit(), cx, 72 * u, 6 * u, MEDIUM, dim(color, 0.8f), C);
        limit(c, cx + 41 * u, 45 * u, 20 * u, d.limit);
        c.save();
        c.clipRect(w * 0.7f, 15 * u, w - m, 88 * u);
        map2d(c, (w * 0.7f + w - m) / 2, 80 * u, 4.2f, 1.1f * u);
        c.restore();
        Nav n = d.nav;
        if (n == null) return;
        arrow(c, n, m + 10 * u, 33 * u, 18 * u);
        distance(c, n.dist, m + 25 * u, 35 * u, 13 * u, MEDIUM, L);
        if (n.then != Turn.NONE) {
            text(c, "then", m + 25 * u, 45 * u, 5 * u, MEDIUM, dim(color, 0.7f), L);
            glyph(c, n.then, m + 41 * u, 43 * u, 7 * u, dim(color, 0.7f), false);
        }
        float room = cx - 32 * u - m;
        text(c, fit(n.road, 6.2f * u, MEDIUM, room), m, 58 * u, 6.2f * u, MEDIUM, color, L);
        if (n.duration != null) text(c, n.duration, m, 67 * u, 5.2f * u, MEDIUM, dim(color, 0.65f), L);
        if (n.lanes != null) lanes(c, n.lanes, m + n.lanes.length * 10.4f * u, 78 * u, 9 * u);
    }

    /** A bar that narrows to the bottom, with numbers beside it. Red marks the top fifth. */
    private void bar(Canvas c, boolean left, double k, String value, String label, int max, boolean warm) {
        float outer = left ? m : w - m, dir = left ? 1 : -1, top = 20 * u, bottom = 74 * u;
        path.rewind();
        path.moveTo(outer + dir * 32 * u, 16 * u); path.lineTo(outer + dir * 3 * u, 16 * u); path.lineTo(outer, 19 * u); path.lineTo(outer, bottom + 2 * u);
        glow(c, path, 0.6f * u, color);
        for (int i = 0; i < 26; i++) {
            float f = i / 25f, y = bottom - (bottom - top) * f, wide = (4 + 14 * f) * u;
            boolean lit = f <= k;
            p.setStrokeWidth(1.2f * u);
            p.setColor(dim(left && f > 0.8f || warm && lit ? RED : color, lit ? 1 : 0.2f));
            c.drawLine(outer + dir * 3 * u, y, outer + dir * (3 * u + wide), y, p);
        }
        for (int i = 0; i <= 4; i++) {
            float f = i / 4f;
            text(c, max > 0 ? String.valueOf(max * i / 4) : i == 0 ? "0" : "0." + i, outer + dir * (13 + 14 * f) * u, bottom - (bottom - top) * f + 1.2f * u, 3.6f * u, MEDIUM, dim(color, 0.7f), left ? L : R);
        }
        text(c, value, outer, 83.5f * u, 8 * u, WIDE, color, left ? L : R);
        text(c, label, outer, 88.5f * u, 3.6f * u, MEDIUM, dim(color, 0.7f), left ? L : R);
    }

    private String forceText = "–";
    private long forceAt;

    private boolean braking() { return d.accel < 0; }

    /** Acceleration or braking as a part of 0.4 g, a firm push in everyday driving; -1 when unknown. */
    private double force() {
        double g = Math.abs(d.accel) / 9.81;
        if (Double.isNaN(g)) { forceText = "–"; return -1; }
        if (now - forceAt > 250 || forceText.equals("–")) {      // calm enough to read
            forceAt = now;
            forceText = String.format(java.util.Locale.US, "%.2f", g);
        }
        return g == 0 ? -1 : g / 0.4;
    }

    private void sport(Canvas c) {
        int top = d.miles ? 120 : 200;
        double v = Math.max(0, d.speed) * (d.miles ? 2.236936 : 3.6);
        if (!Double.isNaN(d.rpm)) bar(c, true, d.rpm / 8000, String.valueOf(Math.round(d.rpm / 10) * 10), "RPM", 8, false);
        else bar(c, true, v / top, speedText(), unit().toUpperCase(java.util.Locale.ROOT), top, false);
        // Only the car itself knows its throttle. Without an adapter, show how hard it speeds up or brakes.
        if (!Double.isNaN(d.throttle)) bar(c, false, d.throttle / 100, String.valueOf(Math.round(d.throttle)), "THROTTLE %", 100, false);
        else bar(c, false, force(), forceText, braking() ? "BRAKE G" : "ACCEL G", -1, braking());
        // lane edges that bend with the road
        rcx = w / 2; horizon = 36 * u; depth = 52 * u; focal = depth * 1.9f;
        aim();
        if (d.path != null && d.path.n > 1) for (int side = -1; side <= 1; side += 2) {
            double at = d.path.project(d.ex, d.ey)[0];
            path.rewind();
            boolean open = false;
            for (double t = at - 6; t < at + 260 && t < d.path.len(); t += 4 + Math.max(0, t - at) * 0.04) {
                double a = Math.toRadians(d.path.headingAt(t)), o = side * 7.5;
                if (!project(d.path.xAt(t) + Math.cos(a) * o, d.path.yAt(t) - Math.sin(a) * o)) continue;
                if (open) path.lineTo(q[0], q[1]); else path.moveTo(q[0], q[1]);
                open = true;
            }
            c.save();
            c.clipRect(w * 0.25f, 34 * u, w * 0.75f, 90 * u);
            glow(c, path, 0.8f * u, color);
            c.restore();
        }
        String s = speedText();
        float sw = text(c, s, w / 2, 32 * u, 23 * u, WIDE, speedColor(), C);
        text(c, unit(), w / 2 + sw / 2 + 2 * u, 32 * u, 5 * u, MEDIUM, dim(color, 0.8f), L);
        limit(c, w / 2 - sw / 2 - 12 * u, 24 * u, 15 * u, d.limit);
        Nav n = d.nav;
        if (n == null) return;
        arrow(c, n, w / 2, 51 * u, 17 * u);
        text(c, n.dist, w / 2, 70 * u, 9 * u, WIDE, color, C);
        if (d.alert != 0) return;       // the warning takes this place
        text(c, fit(n.road, 5 * u, MEDIUM, w * 0.3f), w / 2, 78 * u, 5 * u, MEDIUM, color, C);
        if (n.lanes != null) lanes(c, n.lanes, w / 2 + n.lanes.length * 4.4f * u, 85 * u, 7.5f * u);
    }

    private void street(Canvas c) {
        float cx = w / 2, cy = 54 * u, r = 35 * u;
        double v = Math.max(0, d.speed) * (d.miles ? 2.236936 : 3.6);
        boolean engine = !Double.isNaN(d.rpm);
        double k = engine ? d.rpm / 8000 : v / (d.miles ? 120 : 200);
        for (int i = 0; i <= 54; i++) {
            float f = i / 54f, a = (float) Math.toRadians(135 + 270 * f), s = (float) Math.sin(a), o = (float) Math.cos(a);
            int col = engine && f > 0.8f ? RED : color;
            p.setShader(null);
            p.setStrokeWidth(1.7f * u);
            p.setColor(dim(col, f <= k ? 1 : 0.22f));
            float in = r - (f <= k ? 7 : 5) * u;
            c.drawLine(cx + o * in, cy + s * in, cx + o * r, cy + s * r, p);
        }
        path.rewind();
        box.set(cx - r - 2.6f * u, cy - r - 2.6f * u, cx + r + 2.6f * u, cy + r + 2.6f * u);
        path.addArc(box, 135, 270);
        line(c, path, 0.4f * u, dim(color, 0.6f));
        String s = speedText();
        text(c, s, cx - u, cy + 9 * u, (s.length() > 2 ? 22 : 27) * u, ITALIC, speedColor(), C);
        text(c, unit(), cx, cy + 19 * u, 5 * u, MEDIUM, dim(color, 0.8f), C);
        if (engine) text(c, Math.round(d.rpm / 100) / 10.0 + "k rpm", cx, cy + 27 * u, 4.2f * u, MEDIUM, dim(color, 0.6f), C);

        float bx = w - m;
        limit(c, bx - 9 * u, 25 * u, 18 * u, d.limit);
        boolean car = !Double.isNaN(d.throttle);
        double t = car ? d.throttle / 100 : force();
        for (int i = 0; i < 16; i++) {
            float f = i / 15f, y = 82 * u - f * 42 * u;
            p.setStrokeWidth(1.6f * u);
            p.setColor(dim(!car && braking() && f <= t ? RED : color, f <= t && t > 0 ? 1 : 0.22f));
            c.drawLine(bx - 15 * u, y, bx - 3 * u, y - 1.2f * u, p);
        }
        text(c, car ? "THROTTLE" : braking() ? "BRAKE" : "ACCEL", bx - 9 * u, 89 * u, 3.6f * u, MEDIUM, dim(color, 0.7f), C);

        float mx = m + 20 * u, my = 66 * u, mr = 20 * u;
        c.save();
        path3.rewind();
        path3.addCircle(mx, my, mr, Path.Direction.CW);
        c.clipPath(path3);
        map2d(c, mx, my + 10 * u, 4.5f, 1.4f * u);
        c.restore();
        path3.rewind();
        path3.addCircle(mx, my, mr, Path.Direction.CW);
        glow(c, path3, 0.6f * u, color);

        Nav n = d.nav;
        if (n == null) return;
        float x0 = m, x1 = m + 58 * u, y0 = 15 * u, y1 = 39 * u, skew = 4 * u;
        path3.rewind();
        path3.moveTo(x0 + skew, y0); path3.lineTo(x1, y0); path3.lineTo(x1 - skew, y1); path3.lineTo(x0, y1); path3.close();
        solid(c, path3, dim(color, 0.14f));
        glow(c, path3, 0.5f * u, color);
        arrow(c, n, x0 + 13 * u, 27 * u, 15 * u);
        distance(c, n.dist, x0 + 24 * u, 28 * u, 10.5f * u, ITALIC, L);
        text(c, fit(n.road, 4.6f * u, MEDIUM, 30 * u), x0 + 24 * u, 35.5f * u, 4.6f * u, MEDIUM, dim(color, 0.85f), L);
    }
}
