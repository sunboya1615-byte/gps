package com.pinpoint.gps;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 좌표 목록 → 텍스트 파일.  다시 불러오면 그룹(파일)별로 그대로 복원된다.
 *   # 핀포인트 GPS 좌표목록 · 2026-12-14 · 12개
 *   #@그룹 양양.txt
 *   양양대치-b5	38.075321	128.618824
 */
public class PointExporter {

    public static String toText(List<Point> pts) {
        StringBuilder sb = new StringBuilder();
        String today = new SimpleDateFormat("yyyy-MM-dd", Locale.KOREA).format(new Date());
        sb.append("# 핀포인트 GPS 좌표목록 · ").append(today).append(" · ").append(pts.size()).append("개\n");
        sb.append("# 형식: 이름<탭>위도<탭>경도  (핀포인트 GPS에서 이 파일을 열면 그대로 불러옵니다)\n");
        String cur = null;
        for (Point p : pts) {
            if (p.group != null && !p.group.equals(cur)) {
                cur = p.group;
                sb.append('\n').append(CoordParser.GROUP_MARK).append(cur).append('\n');
            }
            sb.append(p.name.replace('\t', ' ').replace('\n', ' ')).append('\t')
              .append(String.format(Locale.US, "%.7f\t%.7f", p.lat, p.lon)).append('\n');
        }
        return sb.toString();
    }

    /** 공유용 임시 파일 생성 (cache/export/) */
    public static File writeShareFile(Context c, List<Point> pts, String label) throws Exception {
        File dir = new File(c.getCacheDir(), "export");
        dir.mkdirs();
        File[] old = dir.listFiles();
        if (old != null) for (File f : old) f.delete();
        File f = new File(dir, fileName(label));
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(toText(pts).getBytes(StandardCharsets.UTF_8));
        }
        return f;
    }

    public static String fileName(String label) {
        String d = new SimpleDateFormat("yyMMdd", Locale.KOREA).format(new Date());
        String l = label.replaceAll("\\.(txt|csv|kml|gpx)$", "").replaceAll("[\\\\/:*?\"<>|★\\s]+", "_")
                .replaceAll("^_+|_+$", "");
        if (l.isEmpty()) l = "전체";
        return "좌표목록_" + l + "_" + d + ".txt";
    }
}
