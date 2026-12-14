package com.pinpoint.gps;

import org.json.JSONException;
import org.json.JSONObject;

public class Point {
    public String name;
    public double lat, lon;
    public String group;   // 불러온 파일 이름 또는 "즐겨찾기"

    public Point(String name, double lat, double lon, String group) {
        this.name = name; this.lat = lat; this.lon = lon; this.group = group;
    }

    JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("n", name); o.put("a", lat); o.put("o", lon); o.put("g", group);
        return o;
    }

    static Point fromJson(JSONObject o) {
        return new Point(o.optString("n"), o.optDouble("a"), o.optDouble("o"), o.optString("g"));
    }

    public String coordText() {
        return String.format(java.util.Locale.US, "%.6f, %.6f", lat, lon);
    }
}
