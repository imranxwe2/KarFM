package app.karfm;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Original vector artwork drawn at display resolution. */
public class NeonHeader extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path hills = new Path(), sunClip = new Path();
    private final Typeface monoBold = Typeface.create("monospace", Typeface.BOLD);
    private final Typeface mono = Typeface.create("monospace", Typeface.NORMAL);
    private final Typeface title = Typeface.create("sans-serif-condensed", Typeface.BOLD_ITALIC);
    private final float[] peaks = {.0f,.59f,.10f,.48f,.19f,.59f,.28f,.47f,.40f,.62f,.49f,.55f,.59f,.64f,.70f,.57f,.81f,.63f,.91f,.48f,1f,.58f};
    private LinearGradient sky, sun;
    private final float d;
    public NeonHeader(Context context) {
        super(context);
        d = getResources().getDisplayMetrics().density;
        setContentDescription("KarFM drive audio");
    }
    private float dp(float v) { return v * d; }
    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        float cx = w * .77f, cy = h * .39f, r = Math.min(w * .19f, h * .31f);
        sky = new LinearGradient(0, 0, 0, Math.max(1, h), 0xff251043, 0xff100b24, Shader.TileMode.CLAMP);
        sun = new LinearGradient(cx, cy-r, cx, cy+r, 0xffffce68, 0xffff278d, Shader.TileMode.CLAMP);
        sunClip.reset(); sunClip.addCircle(cx, cy, r, Path.Direction.CW);
    }
    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), horizon = h * .65f;
        p.setStyle(Paint.Style.FILL);
        p.setShader(sky);
        c.drawRect(0, 0, w, h, p); p.setShader(null);
        for (int i = 0; i < 38; i++) {
            float x = ((i * 73 + 19) % 997) / 997f * w;
            float y = ((i * 137 + 29) % 389) / 389f * horizon;
            p.setColor(i % 3 == 0 ? 0xff5be9ed : 0xffba8bea);
            c.drawCircle(x, y, dp(i % 5 == 0 ? 1.2f : .65f), p);
        }
        float cx = w * .77f, cy = h * .39f, r = Math.min(w * .19f, h * .31f);
        p.setColor(0x33ff328e); c.drawCircle(cx, cy, r * 1.16f, p);
        p.setColor(0xffffffff);
        p.setShader(sun);
        c.drawCircle(cx, cy, r, p); p.setShader(null);
        int saved = c.save(); c.clipPath(sunClip);
        p.setColor(0xff291245);
        for (int i = 0; i < 5; i++) {
            float y = cy + r * (.10f + i * .17f);
            c.drawRect(cx-r, y, cx+r, y + dp(1 + i * .75f), p);
        }
        c.restoreToCount(saved);
        hills.reset(); hills.moveTo(0, horizon);
        for (int i = 0; i < peaks.length; i += 2) hills.lineTo(peaks[i]*w, peaks[i+1]*h);
        hills.lineTo(w, horizon + dp(3)); hills.lineTo(0, horizon + dp(3)); hills.close();
        p.setColor(0xff160d31); c.drawPath(hills, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(dp(1)); p.setColor(0xffd94dbd); c.drawPath(hills, p);
        p.setColor(0xff573189);
        for (int i = -8; i <= 8; i++) c.drawLine(w*.5f + i*dp(4), horizon, w*.5f + i*w*.13f, h, p);
        for (int i = 1; i <= 6; i++) {
            float f = i / 6f, y = horizon + (h-horizon)*f*f;
            c.drawLine(0, y, w, y, p);
        }
        p.setColor(0xff52f4e5); c.drawLine(0, horizon, w, horizon, p);
        p.setStyle(Paint.Style.FILL);
        p.setTypeface(monoBold); p.setTextSize(dp(10));
        p.setColor(0xff62f3e5); c.drawText("DRIVE AUDIO  /  01", dp(15), dp(23), p);
        p.setTypeface(title);
        p.setTextSize(dp(43)); p.setColor(0x99ff2991); c.drawText("KarFM", dp(15)+dp(2), h*.49f+dp(2), p);
        p.setColor(0xfffce9ff); c.drawText("KarFM", dp(15), h*.49f, p);
        p.setTypeface(mono); p.setTextSize(dp(10));
        p.setColor(0xffd7a6ee); c.drawText("NEON STEREO", dp(16), h*.59f, p);
    }
}
