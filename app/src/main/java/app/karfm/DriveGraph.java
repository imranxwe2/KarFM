package app.karfm;

import android.content.Context;
import android.graphics.*;
import android.view.*;

/** Continuous intensity graph with 5 km/h ruler marks. */
public class DriveGraph extends View {
    public interface Listener { void changed(int[] points); }
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path=new Path();
    private final float d;
    private int[] points=DriveCurve.DEFAULT.clone();
    private float speed=-1, left, right, top, bottom;
    private int drag=-1;
    private Listener listener;
    public DriveGraph(Context c) {
        super(c); d=getResources().getDisplayMetrics().density;
        setContentDescription("Continuous speed intensity curve. Drag the five control points.");
    }
    public void listener(Listener l) { listener=l; }
    public void points(int[] p) { if(!java.util.Arrays.equals(points,p)) { points=p.clone(); invalidate(); } }
    public void speed(double s) { float v=(float)s; if(Math.abs(speed-v)>.1f) { speed=v; invalidate(); } }
    private float x(float s) { return left+(right-left)*s/120; }
    private float y(float v) { return bottom-(bottom-top)*v/100; }
    @Override protected void onDraw(Canvas c) {
        left=34*d; right=getWidth()-13*d; top=15*d; bottom=getHeight()-30*d;
        p.setTextSize(10*d); p.setTypeface(Typeface.MONOSPACE); p.setStrokeWidth(d);
        for(int i=0;i<=24;i++) {
            float xx=x(i*5); p.setColor(i%6==0 ? 0xff654674 : 0xff352747);
            c.drawLine(xx,top,xx,bottom,p);
            if(i%6==0) { p.setColor(0xffc1acd7); p.setTextAlign(Paint.Align.CENTER);
                c.drawText(String.valueOf(i*5),xx,bottom+17*d,p); }
        }
        for(int i=0;i<=100;i+=25) {
            p.setColor(0xff45305d); c.drawLine(left,y(i),right,y(i),p);
            p.setColor(0xffc1acd7); p.setTextAlign(Paint.Align.RIGHT);
            c.drawText(i+"%",left-4*d,y(i)+3*d,p);
        }
        path.reset(); path.moveTo(x(0),y(points[0]));
        for(int i=1;i<5;i++) path.lineTo(x(DriveCurve.SPEED[i]),y(points[i]));
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(7*d); p.setColor(0x66ff4fa3); c.drawPath(path,p);
        p.setStrokeWidth(2*d); p.setColor(0xff45f3e5); c.drawPath(path,p); p.setStyle(Paint.Style.FILL);
        for(int i=0;i<5;i++) c.drawCircle(x(DriveCurve.SPEED[i]),y(points[i]),5*d,p);
        if(speed>=0) { p.setColor(0xffff4fa3); c.drawCircle(x(Math.min(120,speed)),
            y((float)(DriveCurve.intensity(speed,points)*100)),6*d,p); }
    }
    @Override public boolean onTouchEvent(MotionEvent e) {
        if(e.getActionMasked()==MotionEvent.ACTION_DOWN) {
            float best=28*d; drag=-1;
            for(int i=0;i<5;i++) {
                float dist=(float)Math.hypot(e.getX()-x(DriveCurve.SPEED[i]),e.getY()-y(points[i]));
                if(dist<best) { best=dist; drag=i; }
            }
            if(drag<0) return false;
            getParent().requestDisallowInterceptTouchEvent(true); return true;
        }
        if(drag<0) return false;
        if(e.getActionMasked()==MotionEvent.ACTION_MOVE) {
            int value=Math.round(100*(bottom-e.getY())/(bottom-top));
            points[drag]=DriveCurve.point(drag,value,points);
            if(listener!=null) listener.changed(points.clone()); invalidate(); return true;
        }
        if(e.getActionMasked()==MotionEvent.ACTION_UP || e.getActionMasked()==MotionEvent.ACTION_CANCEL) {
            drag=-1; getParent().requestDisallowInterceptTouchEvent(false); performClick(); return true;
        }
        return true;
    }
    @Override public boolean performClick() { super.performClick(); return true; }
}
