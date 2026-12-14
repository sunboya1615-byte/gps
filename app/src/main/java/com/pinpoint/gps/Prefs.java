package com.pinpoint.gps;

import android.content.Context;
import android.content.SharedPreferences;

public class Prefs {
    static SharedPreferences p(Context c) { return c.getSharedPreferences("pingps", Context.MODE_PRIVATE); }

    public static double lat(Context c) { return Double.longBitsToDouble(p(c).getLong("lat", Double.doubleToLongBits(37.5665))); }
    public static double lon(Context c) { return Double.longBitsToDouble(p(c).getLong("lon", Double.doubleToLongBits(126.9780))); }
    public static String name(Context c) { return p(c).getString("name", ""); }
    public static void setLast(Context c, double lat, double lon, String name) {
        p(c).edit().putLong("lat", Double.doubleToLongBits(lat)).putLong("lon", Double.doubleToLongBits(lon))
                .putString("name", name == null ? "" : name).apply();
    }

    public static int speedIdx(Context c) { return p(c).getInt("speed", 0); }
    public static void setSpeedIdx(Context c, int i) { p(c).edit().putInt("speed", i).apply(); }

    public static String updateUrl(Context c) { return p(c).getString("updateUrl", BuildConfig.DEFAULT_UPDATE_URL); }
    public static void setUpdateUrl(Context c, String u) { p(c).edit().putString("updateUrl", u).apply(); }

    public static long lastUpdateCheck(Context c) { return p(c).getLong("lastCheck", 0); }
    public static void setLastUpdateCheck(Context c, long t) { p(c).edit().putLong("lastCheck", t).apply(); }
    public static int skippedVersion(Context c) { return p(c).getInt("skipVer", 0); }
    public static void setSkippedVersion(Context c, int v) { p(c).edit().putInt("skipVer", v).apply(); }

    public static boolean guideShown(Context c) { return p(c).getBoolean("guideShown", false); }
    public static void setGuideShown(Context c) { p(c).edit().putBoolean("guideShown", true).apply(); }

    /** 마지막으로 확인한 서버 최신 버전 중 '새 버전'인 것 (없으면 "") */
    public static String newVersion(Context c) { return p(c).getString("newVer", ""); }
    public static void setNewVersion(Context c, String v) { p(c).edit().putString("newVer", v == null ? "" : v).apply(); }
}
