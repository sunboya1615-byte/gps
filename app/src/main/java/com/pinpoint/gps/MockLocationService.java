package com.pinpoint.gps;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.location.Location;
import android.location.LocationManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 모의 위치(Mock Location)를 계속 주입하는 포그라운드 서비스.
 * 고정점 모드에서는 같은 좌표를 0.5초마다 반복 주입해 위치가 튀지 않게 고정한다.
 * 조이스틱 입력이 있으면 설정된 속도로 좌표를 이동시킨다.
 */
public class MockLocationService extends Service {
    public static final String ACTION_START = "start", ACTION_STOP = "stop";
    public static final String EXTRA_LAT = "lat", EXTRA_LON = "lon", EXTRA_NAME = "name";
    public static final String BROADCAST = "com.pinpoint.gps.STATE";
    static final String CH = "mock";
    static final int NID = 1;
    static final long INTERVAL_MS = 500;

    // 상태 (UI/조이스틱과 공유)
    public static volatile boolean running = false;
    public static volatile double lat, lon;
    public static volatile String name = "";
    public static volatile float joyX, joyY;          // -1..1, 위쪽이 북
    public static volatile float speedMps = 1.4f;
    public static volatile String lastError = null;

    public static final String[] SPEED_LABELS = {"걷기 5km/h", "뛰기 10km/h", "자전거 20km/h", "차량 60km/h", "고속 120km/h"};
    public static final float[] SPEED_VALUES = {1.4f, 2.8f, 5.6f, 16.7f, 33.3f};

    private LocationManager lm;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final List<String> providers = new ArrayList<>();
    private long lastTick;
    private float bearing;
    private PowerManager.WakeLock wl;
    private int notifyCounter;

    public static void start(Context c, double lat, double lon, String name) {
        Intent i = new Intent(c, MockLocationService.class).setAction(ACTION_START)
                .putExtra(EXTRA_LAT, lat).putExtra(EXTRA_LON, lon).putExtra(EXTRA_NAME, name);
        Prefs.setLast(c, lat, lon, name);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
    }

    public static void stop(Context c) {
        c.startService(new Intent(c, MockLocationService.class).setAction(ACTION_STOP));
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        lm = (LocationManager) getSystemService(LOCATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CH, "위치 고정", NotificationManager.IMPORTANCE_LOW);
            getSystemService(NotificationManager.class).createNotificationChannel(ch);
        }
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String a = intent == null ? ACTION_START : intent.getAction();
        if (ACTION_STOP.equals(a)) { shutdown(); return START_NOT_STICKY; }

        if (intent != null && intent.hasExtra(EXTRA_LAT)) {
            lat = intent.getDoubleExtra(EXTRA_LAT, lat);
            lon = intent.getDoubleExtra(EXTRA_LON, lon);
            name = intent.getStringExtra(EXTRA_NAME);
        } else { // 시스템이 서비스를 재시작한 경우: 마지막 위치로 복구
            lat = Prefs.lat(this); lon = Prefs.lon(this); name = Prefs.name(this);
        }
        speedMps = SPEED_VALUES[Math.min(Prefs.speedIdx(this), SPEED_VALUES.length - 1)];

        try {
            if (Build.VERSION.SDK_INT >= 34)
                startForeground(NID, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
            else startForeground(NID, buildNotification());
        } catch (Exception e) {
            fail("포그라운드 서비스를 시작할 수 없습니다 (위치 권한 확인): " + e.getMessage());
            return START_NOT_STICKY;
        }

        if (!running) {
            if (!setupProviders()) return START_NOT_STICKY;
            running = true;
            lastError = null;
            if (wl == null) {
                PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
                wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "pingps:mock");
                wl.setReferenceCounted(false);
            }
            wl.acquire();
            lastTick = SystemClock.elapsedRealtime();
            h.post(tick);
        }
        pushAll();
        updateNotification();
        broadcast();
        return START_STICKY;
    }

    @SuppressWarnings("deprecation")
    private boolean setupProviders() {
        providers.clear();
        List<String> wanted = new ArrayList<>();
        wanted.add(LocationManager.GPS_PROVIDER);
        wanted.add(LocationManager.NETWORK_PROVIDER);
        if (Build.VERSION.SDK_INT >= 31) wanted.add(LocationManager.FUSED_PROVIDER);
        for (String p : wanted) {
            try {
                try { lm.removeTestProvider(p); } catch (Exception ignored) { }
                lm.addTestProvider(p, false, false, false, false, true, true, true,
                        1 /* POWER_LOW */, 1 /* ACCURACY_FINE */);
                lm.setTestProviderEnabled(p, true);
                providers.add(p);
            } catch (SecurityException se) {
                fail("모의 위치 앱으로 선택되지 않았습니다.\n[설정 가이드] → '모의 위치 앱 선택'에서 이 앱을 선택하세요.");
                return false;
            } catch (Exception ignored) { /* 일부 기기에서 fused/network 미지원 */ }
        }
        if (providers.isEmpty()) { fail("위치 제공자를 등록할 수 없습니다."); return false; }
        return true;
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!running) return;
            long now = SystemClock.elapsedRealtime();
            double dt = (now - lastTick) / 1000.0;
            lastTick = now;
            float jx = joyX, jy = joyY;
            double mag = Math.min(1, Math.hypot(jx, jy));
            if (mag > 0.05) {
                double dist = speedMps * mag * dt;
                double dirN = -jy / Math.hypot(jx, jy), dirE = jx / Math.hypot(jx, jy);
                lat += dist * dirN / 111320.0;
                lon += dist * dirE / (111320.0 * Math.cos(Math.toRadians(lat)));
                bearing = (float) ((Math.toDegrees(Math.atan2(dirE, dirN)) + 360) % 360);
                if (++notifyCounter % 4 == 0) { updateNotification(); Prefs.setLast(MockLocationService.this, lat, lon, name); }
            }
            pushAll();
            broadcast();
            h.postDelayed(this, mag > 0.05 ? 200 : INTERVAL_MS);
        }
    };

    private void pushAll() {
        boolean moving = Math.hypot(joyX, joyY) > 0.05;
        for (String p : providers) {
            try {
                Location l = new Location(p);
                l.setLatitude(lat);
                l.setLongitude(lon);
                l.setAltitude(30);
                l.setAccuracy(3f);
                l.setTime(System.currentTimeMillis());
                l.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
                l.setSpeed(moving ? speedMps * (float) Math.min(1, Math.hypot(joyX, joyY)) : 0f);
                l.setBearing(bearing);
                if (Build.VERSION.SDK_INT >= 26) {
                    l.setVerticalAccuracyMeters(3f);
                    l.setSpeedAccuracyMetersPerSecond(0.5f);
                    l.setBearingAccuracyDegrees(5f);
                }
                lm.setTestProviderLocation(p, l);
            } catch (SecurityException se) {
                fail("모의 위치 권한이 해제되었습니다. 설정 가이드를 확인하세요.");
                return;
            } catch (Exception ignored) { }
        }
    }

    private void fail(String msg) {
        lastError = msg;
        broadcast();
        shutdown();
    }

    @SuppressWarnings("deprecation")
    private void shutdown() {
        running = false;
        h.removeCallbacks(tick);
        for (String p : providers) {
            try { lm.setTestProviderEnabled(p, false); } catch (Exception ignored) { }
            try { lm.removeTestProvider(p); } catch (Exception ignored) { }
        }
        providers.clear();
        if (wl != null && wl.isHeld()) wl.release();
        stopService(new Intent(this, JoystickService.class));
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE); else stopForeground(true);
        broadcast();
        stopSelf();
    }

    @Override public void onDestroy() {
        if (running) shutdown();
        super.onDestroy();
    }

    private void broadcast() {
        sendBroadcast(new Intent(BROADCAST).setPackage(getPackageName()));
    }

    private Notification buildNotification() {
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, MockLocationService.class).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CH) : new Notification.Builder(this);
        String title = (name == null || name.isEmpty()) ? "위치 고정 중" : "위치 고정 중: " + name;
        return b.setSmallIcon(R.drawable.ic_notify)
                .setContentTitle(title)
                .setContentText(String.format(Locale.US, "%.6f, %.6f", lat, lon))
                .setContentIntent(open)
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(null, "정지", stop).build())
                .build();
    }

    private void updateNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        try { nm.notify(NID, buildNotification()); } catch (Exception ignored) { }
    }
}
