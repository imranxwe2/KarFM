package app.karfm;

import android.content.Context;
import android.graphics.*;
import android.view.MotionEvent;
import android.view.View;
import java.util.Arrays;

public class CurveView extends View {
    public interface Listener { void changed(int[] points); }
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    private int[] points = VolumeCurve.DEFAULTS.clone();
    private int dragging = -1;
    private Listener listener;
    private float left, right, top, bottom;
    private final Path line = new Path(), fill = new Path();
    private LinearGradient fillGradient;
    private final Typeface axisFont = Typeface.create("sans-serif", Typeface.NORMAL);
    private final String[] speedLabels = {"0", "30", "60", "90", "120"};
    private final String[] boostLabels = {"0%", "10%", "20%", "30%", "40%"};
    private boolean moved;
    private float downY;
    public CurveView(Context context) {
        super(context); density = getResources().getDisplayMetrics().density;
        setContentDescription("Speed to extra volume graph. Tap to open point controls.");
    }
    public void setListener(Listener l) { listener = l; }
    public void setPoints(int[] values) {
        if (!Arrays.equals(points, values)) { points = values.clone(); invalidate(); }
    }
    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        fillGradient = new LinearGradient(0, d(16), 0, h - d(36),
            0x88ff4fa3, 0x1145f3e5, Shader.TileMode.CLAMP);
    }
    private float d(float n) { return n * density; }
    private float x(int i) { return left + (right - left) * i / 4f; }
    private float y(int v) { return bottom - (bottom - top) * v / VolumeCurve.MAX_BOOST; }
    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        left = d(40); right = getWidth() - d(20); top = d(16); bottom = getHeight() - d(36);
        p.setTypeface(axisFont); p.setTextSize(d(11));
        for (int v = 0; v <= 40; v += 10) {
            p.setColor(0xff45305d); p.setStrokeWidth(d(1)); c.drawLine(left, y(v), right, y(v), p);
            p.setColor(0xffc1acd7); p.setTextAlign(Paint.Align.RIGHT); c.drawText(boostLabels[v / 10], left - d(5), y(v) + d(4), p);
        }
        p.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < 5; i++) {
            p.setColor(0xff45305d); c.drawLine(x(i), top, x(i), bottom, p);
            p.setColor(0xffc1acd7); c.drawText(speedLabels[i], x(i), bottom + d(17), p);
        }
        line.reset(); line.moveTo(x(0), y(points[0]));
        for (int i = 1; i < 5; i++) line.lineTo(x(i), y(points[i]));
        fill.set(line); fill.lineTo(right, bottom); fill.lineTo(left, bottom); fill.close();
        p.setShader(fillGradient);
        c.drawPath(fill, p); p.setShader(null);
        p.setColor(0x66ff4fa3); p.setStrokeWidth(d(8)); p.setStyle(Paint.Style.STROKE); c.drawPath(line, p);
        p.setColor(0xff45f3e5); p.setStrokeWidth(d(3)); c.drawPath(line, p);
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 5; i++) c.drawCircle(x(i), y(points[i]), d(i == dragging ? 9 : 6), p);
    }
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            moved = false; downY = e.getY();
            float best = d(35);
            dragging = -1;
            for (int i = 0; i < 5; i++) {
                float distance = (float)Math.hypot(e.getX() - x(i), e.getY() - y(points[i]));
                if (distance < best) { best = distance; dragging = i; }
            }
            if (dragging < 0) return false;
            getParent().requestDisallowInterceptTouchEvent(true); invalidate(); return true;
        }
        if (dragging < 0) return false;
        if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
            if (Math.abs(e.getY() - downY) > d(4)) moved = true;
            int value = Math.round((bottom - e.getY()) * 40 / (bottom - top));
            points[dragging] = VolumeCurve.clampPoint(dragging, value, points);
            if (listener != null) listener.changed(points.clone());
            invalidate(); return true;
        }
        if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
            if (e.getActionMasked() == MotionEvent.ACTION_UP && !moved) performClick();
            dragging = -1; getParent().requestDisallowInterceptTouchEvent(false); invalidate(); return true;
        }
        return true;
    }
    @Override public boolean performClick() { super.performClick(); return true; }
}
