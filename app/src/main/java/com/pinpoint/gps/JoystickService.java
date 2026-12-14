package com.pinpoint.gps;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** 다른 앱 위에 떠 있는 조이스틱 */
public class JoystickService extends Service {
    public static volatile boolean showing = false;
    private WindowManager wm;
    private View root;

    @Override public IBinder onBind(Intent i) { return null; }

    @SuppressLint("ClickableViewAccessibility")
    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (root != null) return START_NOT_STICKY;
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "'다른 앱 위에 표시' 권한이 필요합니다", Toast.LENGTH_LONG).show();
            stopSelf();
            return START_NOT_STICKY;
        }
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel("joy", "조이스틱", NotificationManager.IMPORTANCE_MIN);
            getSystemService(NotificationManager.class).createNotificationChannel(ch);
            Notification n = new Notification.Builder(this, "joy").setSmallIcon(R.drawable.ic_notify)
                    .setContentTitle("조이스틱 표시 중").build();
            if (Build.VERSION.SDK_INT >= 34) startForeground(2, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            else startForeground(2, n);
        }

        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        float d = getResources().getDisplayMetrics().density;

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xCC1565C0); bg.setCornerRadius(12 * d);
        bar.setBackground(bg);

        TextView drag = new TextView(this);
        drag.setText("  ✥ 이동  ");
        drag.setTextColor(0xFFFFFFFF);
        drag.setPadding((int) (6 * d), (int) (6 * d), (int) (6 * d), (int) (6 * d));
        TextView close = new TextView(this);
        close.setText("  ✕  ");
        close.setTextColor(0xFFFFFFFF);
        close.setPadding((int) (6 * d), (int) (6 * d), (int) (6 * d), (int) (6 * d));
        close.setOnClickListener(v -> stopSelf());
        bar.addView(drag, new LinearLayout.LayoutParams(0, -2, 1));
        bar.addView(close);

        JoystickView joy = new JoystickView(this);
        int size = (int) (150 * d);
        box.addView(bar, new LinearLayout.LayoutParams(size, -2));
        box.addView(joy, new LinearLayout.LayoutParams(size, size));

        int type = Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(-2, -2, type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = (int) (20 * d);
        lp.y = (int) (300 * d);

        drag.setOnTouchListener(new View.OnTouchListener() {
            float sx, sy; int ox, oy;
            @Override public boolean onTouch(View v, MotionEvent e) {
                if (e.getAction() == MotionEvent.ACTION_DOWN) { sx = e.getRawX(); sy = e.getRawY(); ox = lp.x; oy = lp.y; }
                else if (e.getAction() == MotionEvent.ACTION_MOVE) {
                    lp.x = ox + (int) (e.getRawX() - sx);
                    lp.y = oy + (int) (e.getRawY() - sy);
                    wm.updateViewLayout(box, lp);
                }
                return true;
            }
        });

        root = box;
        wm.addView(root, lp);
        showing = true;
        return START_NOT_STICKY;
    }

    @Override public void onDestroy() {
        showing = false;
        MockLocationService.joyX = 0; MockLocationService.joyY = 0;
        if (root != null) try { wm.removeView(root); } catch (Exception ignored) { }
        root = null;
        super.onDestroy();
    }
}
