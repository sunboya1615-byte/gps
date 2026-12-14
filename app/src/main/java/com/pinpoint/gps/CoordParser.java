package com.pinpoint.gps;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 좌표 파일 파서.
 *  - 텍스트/CSV: 한 줄에  "이름  위도  경도"  (공백, 탭, 쉼표, 세미콜론 구분 모두 허용)
 *      양양대치-b5    38.123456 128.123456
 *      양양대치-b5,38.123456,128.123456
 *      38.123456 128.123456 양양대치-b5   (이름이 뒤에 있어도 됨)
 *    경도/위도 순서가 바뀌어 있으면 자동으로 바로잡음 (|값|>90 인 쪽을 경도로 판단)
 *    도분초(DMS) 표기 "38°07'24.5"N 128°33'12.3"E" 도 지원
 *  - KML: <Placemark><name>..</name> ... <coordinates>경도,위도</coordinates>
 *  - GPX: <wpt lat=".." lon=".."><name>..</name>
 */
public class CoordParser {
    public static final String GROUP_MARK = "#@그룹 ";

    private static final Pattern NUM = Pattern.compile("(?<![\\w.])[-+]?\\d{1,3}\\.\\d+(?![\\w.])|(?<![\\w.])[-+]?\\d{1,3}(?![\\w.°'\"])");
    private static final Pattern DMS = Pattern.compile(
            "(\\d{1,3})\\s*[°도]\\s*(\\d{1,2})\\s*['′분]\\s*(\\d{1,2}(?:\\.\\d+)?)\\s*(?:[\"″초]|'')?\\s*([NSEWnsew]?)");

    public static List<Point> parse(String text, String group) {
        String t = text.trim();
        String lower = t.length() > 2000 ? t.substring(0, 2000).toLowerCase() : t.toLowerCase();
        if (lower.contains("<kml")) return parseKml(t, group);
        if (lower.contains("<gpx")) return parseGpx(t, group);
        return parseLines(t, group);
    }

    static List<Point> parseLines(String text, String group) {
        List<Point> out = new ArrayList<>();
        int idx = 0;
        for (String raw : text.split("\\r?\\n|\\r")) {
            String line = raw.replace('\uFEFF', ' ').trim();
            // 내보내기 파일의 그룹 표시:  #@그룹 양양.txt
            if (line.startsWith(GROUP_MARK)) {
                String g = line.substring(GROUP_MARK.length()).trim();
                if (!g.isEmpty()) group = g;
                continue;
            }
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) continue;
            idx++;
            Point p = parseLine(line, group, idx);
            if (p != null) out.add(p);
        }
        return out;
    }

    static Point parseLine(String line, String group, int idx) {
        // 1) 도분초 형식
        Matcher dm = DMS.matcher(line);
        List<double[]> dmsVals = new ArrayList<>(); // value, start, end
        while (dm.find()) {
            double v = Integer.parseInt(dm.group(1)) + Integer.parseInt(dm.group(2)) / 60.0
                    + Double.parseDouble(dm.group(3)) / 3600.0;
            String h = dm.group(4).toUpperCase();
            if (h.equals("S") || h.equals("W")) v = -v;
            dmsVals.add(new double[]{v, dm.start(), dm.end()});
        }
        if (dmsVals.size() >= 2) {
            double a = dmsVals.get(0)[0], b = dmsVals.get(1)[0];
            String name = (line.substring(0, (int) dmsVals.get(0)[1]) + " " + line.substring((int) dmsVals.get(1)[2]));
            return build(a, b, name, group, idx);
        }

        // 2) 십진수 형식: 소수점 있는 숫자 우선
        Matcher m = NUM.matcher(line);
        List<int[]> spans = new ArrayList<>();
        List<Double> vals = new ArrayList<>();
        List<Boolean> dec = new ArrayList<>();
        while (m.find()) {
            spans.add(new int[]{m.start(), m.end()});
            vals.add(Double.parseDouble(m.group()));
            dec.add(m.group().contains("."));
        }
        // 소수점이 있는 연속된 두 숫자 쌍을 뒤에서부터 찾는다 (이름 안에 숫자가 있어도 안전)
        for (int i = vals.size() - 2; i >= 0; i--) {
            if (!dec.get(i) || !dec.get(i + 1)) continue;
            double a = vals.get(i), b = vals.get(i + 1);
            if (!valid(a, b) && !valid(b, a)) continue;
            String name = line.substring(0, spans.get(i)[0]) + " " + line.substring(spans.get(i + 1)[1]);
            return build(a, b, name, group, idx);
        }
        return null;
    }

    private static boolean valid(double lat, double lon) {
        return Math.abs(lat) <= 90 && Math.abs(lon) <= 180 && !(lat == 0 && lon == 0);
    }

    private static Point build(double a, double b, String name, String group, int idx) {
        double lat = a, lon = b;
        if (!valid(a, b) && valid(b, a)) { lat = b; lon = a; }
        name = cleanName(name);
        if (name.isEmpty()) name = "지점 " + idx;
        return new Point(name, lat, lon, group);
    }

    private static String cleanName(String s) {
        s = s.replaceAll("[\"]", " ")
             .replaceAll("[\\t,;|]+", " ")
             .replaceAll("\\s+", " ")
             .trim();
        // 앞뒤에 남은 구분 기호 제거
        s = s.replaceAll("^[\\s:=\\-_/]+|[\\s:=\\-_/]+$", "");
        return s;
    }

    static List<Point> parseKml(String t, String group) {
        List<Point> out = new ArrayList<>();
        Matcher pm = Pattern.compile("<Placemark[^>]*>(.*?)</Placemark>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE).matcher(t);
        int idx = 0;
        while (pm.find()) {
            idx++;
            String body = pm.group(1);
            Matcher nm = Pattern.compile("<name>(?:<!\\[CDATA\\[)?(.*?)(?:\\]\\]>)?</name>", Pattern.DOTALL).matcher(body);
            Matcher cm = Pattern.compile("<coordinates>\\s*([-\\d.]+)\\s*,\\s*([-\\d.]+)", Pattern.DOTALL).matcher(body);
            if (!cm.find()) continue;
            try {
                double lon = Double.parseDouble(cm.group(1)), lat = Double.parseDouble(cm.group(2));
                String name = nm.find() ? nm.group(1).trim() : "지점 " + idx;
                out.add(new Point(name, lat, lon, group));
            } catch (NumberFormatException ignored) { }
        }
        return out;
    }

    static List<Point> parseGpx(String t, String group) {
        List<Point> out = new ArrayList<>();
        Matcher wm = Pattern.compile("<wpt([^>]*)>(.*?)</wpt>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE).matcher(t);
        int idx = 0;
        while (wm.find()) {
            idx++;
            String attrs = wm.group(1), body = wm.group(2);
            Matcher la = Pattern.compile("lat\\s*=\\s*[\"']([-\\d.]+)").matcher(attrs);
            Matcher lo = Pattern.compile("lon\\s*=\\s*[\"']([-\\d.]+)").matcher(attrs);
            if (!la.find() || !lo.find()) continue;
            Matcher nm = Pattern.compile("<name>(?:<!\\[CDATA\\[)?(.*?)(?:\\]\\]>)?</name>", Pattern.DOTALL).matcher(body);
            String name = nm.find() ? nm.group(1).trim() : "지점 " + idx;
            out.add(new Point(name, Double.parseDouble(la.group(1)), Double.parseDouble(lo.group(1)), group));
        }
        return out;
    }

    /** "38.12, 128.5" 같은 사용자가 직접 입력한 좌표 한 쌍 파싱 */
    public static double[] parsePair(String s) {
        Point p = parseLine(s, "", 1);
        return p == null ? null : new double[]{p.lat, p.lon};
    }
}
