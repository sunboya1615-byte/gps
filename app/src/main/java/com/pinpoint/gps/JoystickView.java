package com.pinpoint.gps;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

/** 원형 조이스틱. 손을 떼면 중앙으로 돌아가고 이동이 멈춘다. */
public class JoystickView extends View {
    private final Paint base = new Paint(Paint.ANTI_ALIAS_FLAG), knob = new Paint(Paint.ANTI_ALIAS_FLAG),
            ring = new Paint(Paint.ANTI_ALIAS_FLAG), txt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float kx, ky; // -1..1

    public JoystickView(Context c) {
        super(c);
        base.setColor(0x66000000);
        ring.setColor(0xAAFFFFFF); ring.setStyle(Paint.Style.STROKE); ring.setStrokeWidth(4);
        knob.setColor(0xEE1565C0);
        txt.setColor(0xDDFFFFFF); txt.setTextAlign(Paint.Align.CENTER);
    }

    @Override protected void onDraw(Canvas c) {
        float cx = getWidth() / 2f, cy = getHeight() / 2f, r = Math.min(cx, cy) - 4;
        c.drawCircle(cx, cy, r, base);
        c.drawCircle(cx, cy, r, ring);
        txt.setTextSize(r * 0.22f);
        c.drawText("N", cx, cy - r * 0.72f, txt);
        float kr = r * 0.38f, travel = r - kr;
        c.drawCircle(cx + kx * travel, cy + ky * travel, kr, knob);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        float cx = getWidth() / 2f, cy = getHeight() / 2f, r = Math.min(cx, cy) - 4;
        float travel = r * 0.62f;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_MOVE:
                float dx = (e.getX() - cx) / travel, dy = (e.getY() - cy) / travel;
                float m = (float) Math.hypot(dx, dy);
                if (m > 1) { dx /= m; dy /= m; }
                kx = dx; ky = dy;
                break;
            default:
                kx = 0; ky = 0;
        }
        MockLocationService.joyX = kx;
        MockLocationService.joyY = ky;
        invalidate();
        return true;
    }
}
