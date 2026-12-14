package com.pinpoint.gps;

import android.content.Context;

import org.json.JSONArray;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/** 불러온 좌표 목록을 앱 내부 저장소(points.json)에 보관 */
public class PointStore {
    public static final String FAV = "★ 즐겨찾기";
    private static List<Point> cache;

    public static synchronized List<Point> all(Context c) {
        if (cache != null) return cache;
        cache = new ArrayList<>();
        File f = new File(c.getFilesDir(), "points.json");
        if (f.exists()) {
            try (FileInputStream in = new FileInputStream(f)) {
                byte[] b = new byte[(int) f.length()];
                int off = 0, r;
                while (off < b.length && (r = in.read(b, off, b.length - off)) > 0) off += r;
                JSONArray a = new JSONArray(new String(b, StandardCharsets.UTF_8));
                for (int i = 0; i < a.length(); i++) cache.add(Point.fromJson(a.getJSONObject(i)));
            } catch (Exception ignored) { }
        }
        return cache;
    }

    public static synchronized void save(Context c) {
        try {
            JSONArray a = new JSONArray();
            for (Point p : all(c)) a.put(p.toJson());
            File tmp = new File(c.getFilesDir(), "points.json.tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(a.toString().getBytes(StandardCharsets.UTF_8));
            }
            tmp.renameTo(new File(c.getFilesDir(), "points.json"));
        } catch (Exception ignored) { }
    }

    /** 같은 그룹(파일명)으로 다시 불러오면 기존 것을 교체 */
    public static synchronized void replaceGroup(Context c, String group, List<Point> pts) {
        List<Point> l = all(c);
        l.removeIf(p -> group.equals(p.group));
        l.addAll(pts);
        save(c);
    }

    public static synchronized void add(Context c, Point p) { all(c).add(p); save(c); }
    public static synchronized void remove(Context c, Point p) { all(c).remove(p); save(c); }
    public static synchronized void removeGroup(Context c, String g) { all(c).removeIf(p -> g.equals(p.group)); save(c); }
    public static synchronized void clear(Context c) { all(c).clear(); save(c); }

    public static synchronized List<String> groups(Context c) {
        LinkedHashSet<String> s = new LinkedHashSet<>();
        for (Point p : all(c)) s.add(p.group);
        return new ArrayList<>(s);
    }
}
