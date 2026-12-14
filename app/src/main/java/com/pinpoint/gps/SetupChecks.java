package com.pinpoint.gps;

import android.Manifest;
import android.app.Activity;
import android.app.AppOpsManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.os.Process;
import android.provider.Settings;

import java.util.ArrayList;
import java.util.List;

/** 앱 사용에 필요한 시스템 설정 항목과 상태 점검 */
public class SetupChecks {
    public static final int REQ_LOCATION = 101, REQ_NOTIFY = 102;

    public static class Item {
        public final String key, title, desc;
        public final boolean required;
        public Boolean ok;   // null = 확인 불가(권장 사항)
        Item(String key, String title, String desc, boolean required) {
            this.key = key; this.title = title; this.desc = desc; this.required = required;
        }
    }

    public static List<Item> list(Context c) {
        List<Item> l = new ArrayList<>();
        Item i;

        i = new Item("loc_perm", "1. 위치 권한 허용",
                "모의 위치 서비스 실행에 필요합니다. '앱 사용 중에만 허용' 이상을 선택하세요.", true);
        i.ok = granted(c, Manifest.permission.ACCESS_FINE_LOCATION); l.add(i);

        if (Build.VERSION.SDK_INT >= 33) {
            i = new Item("notify", "2. 알림 권한 허용",
                    "위치 고정 중 상단 알림(정지 버튼)을 표시합니다. 알림이 없으면 일부 기기에서 서비스가 종료될 수 있습니다.", true);
            i.ok = granted(c, Manifest.permission.POST_NOTIFICATIONS); l.add(i);
        }

        i = new Item("gps_on", "3. 위치(GPS) 켜기",
                "휴대폰의 위치 기능이 꺼져 있으면 다른 앱이 위치를 받지 못합니다.", true);
        i.ok = locationEnabled(c); l.add(i);

        i = new Item("dev", "4. 개발자 옵션 활성화",
                "[설정 열기] → '소프트웨어 정보'(또는 휴대전화 정보) → '빌드번호'를 7번 연속 탭하세요.\n" +
                "삼성: 설정 > 휴대전화 정보 > 소프트웨어 정보 > 빌드번호", true);
        i.ok = devOptionsEnabled(c); l.add(i);

        i = new Item("mock", "5. 모의 위치 앱 선택 ★중요",
                "[설정 열기] → 개발자 옵션에서 '모의 위치 앱 선택'(Select mock location app)을 찾아 '" +
                        c.getString(R.string.app_name) + "'을 선택하세요.", true);
        i.ok = isMockApp(c); l.add(i);

        i = new Item("overlay", "6. 다른 앱 위에 표시 (조이스틱)",
                "다른 앱 사용 중 조이스틱을 띄우려면 필요합니다. 목록에서 이 앱을 찾아 허용하세요.", false);
        i.ok = Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(c); l.add(i);

        i = new Item("battery", "7. 배터리 최적화 제외",
                "화면이 꺼져도 위치 고정이 풀리지 않도록 '제한 없음/최적화 안 함'으로 설정합니다.", false);
        i.ok = ignoringBattery(c); l.add(i);

        if (Build.VERSION.SDK_INT >= 26) {
            i = new Item("install", "8. 앱 설치 허용 (자동 업데이트)",
                    "앱 안에서 새 버전을 바로 설치하려면 '이 출처 허용'을 켜야 합니다.", false);
            i.ok = c.getPackageManager().canRequestPackageInstalls(); l.add(i);
        }

        i = new Item("accuracy", "9. Google 위치 정확도 끄기 (권장)",
                "[설정 열기] → 위치 서비스 → 'Google 위치 정확도'(또는 Wi-Fi/블루투스 검색)를 끄면 " +
                "실제 위치로 튀는 현상이 줄어듭니다. (자동 확인 불가 항목)", false);
        i.ok = null; l.add(i);

        return l;
    }

    /** 필수 항목이 모두 완료됐는지 */
    public static boolean allRequiredOk(Context c) {
        for (Item i : list(c)) if (i.required && !Boolean.TRUE.equals(i.ok)) return false;
        return true;
    }

    public static void open(Activity a, String key) {
        Intent it = null;
        String pkg = a.getPackageName();
        switch (key) {
            case "loc_perm":
                if (Build.VERSION.SDK_INT >= 23) {
                    a.requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_LOCATION);
                    return;
                }
                break;
            case "notify":
                if (Build.VERSION.SDK_INT >= 33) {
                    a.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFY);
                    return;
                }
                break;
            case "gps_on":
            case "accuracy":
                it = new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS); break;
            case "dev":
                it = new Intent(Settings.ACTION_DEVICE_INFO_SETTINGS); break;
            case "mock":
                it = new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS); break;
            case "overlay":
                it = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + pkg)); break;
            case "battery":
                it = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + pkg)); break;
            case "install":
                if (Build.VERSION.SDK_INT >= 26)
                    it = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + pkg));
                break;
        }
        if (it == null) it = new Intent(Settings.ACTION_SETTINGS);
        try { a.startActivity(it); }
        catch (Exception e) {
            // 일부 제조사 기기에서 특정 화면이 없으면 앱 정보 → 전체 설정 순으로 대체
            try { a.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg))); }
            catch (Exception e2) { a.startActivity(new Intent(Settings.ACTION_SETTINGS)); }
        }
    }

    static boolean granted(Context c, String perm) {
        return Build.VERSION.SDK_INT < 23 || c.checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED;
    }

    static boolean locationEnabled(Context c) {
        LocationManager lm = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 28) return lm.isLocationEnabled();
        return lm.isProviderEnabled(LocationManager.GPS_PROVIDER) || lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER);
    }

    static boolean devOptionsEnabled(Context c) {
        return Settings.Global.getInt(c.getContentResolver(), Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) != 0;
    }

    public static boolean isMockApp(Context c) {
        try {
            AppOpsManager ops = (AppOpsManager) c.getSystemService(Context.APP_OPS_SERVICE);
            return ops.checkOpNoThrow(AppOpsManager.OPSTR_MOCK_LOCATION, Process.myUid(), c.getPackageName())
                    == AppOpsManager.MODE_ALLOWED;
        } catch (Exception e) { return false; }
    }

    static boolean ignoringBattery(Context c) {
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        return pm.isIgnoringBatteryOptimizations(c.getPackageName());
    }
}
