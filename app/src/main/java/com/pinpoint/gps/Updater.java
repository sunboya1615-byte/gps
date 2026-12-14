package com.pinpoint.gps;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * 업데이트 확인/다운로드.
 * 업데이트 주소(URL)는 두 가지 형식을 지원:
 *  (A) GitHub Releases API:  https://api.github.com/repos/{owner}/{repo}/releases/latest
 *      → 릴리스 태그(v1.0.1)와 첨부된 .apk 파일을 자동 인식
 *  (B) 직접 만든 JSON 파일 (구글드라이브/웹서버 등 어디든):
 *      {"versionCode":2, "versionName":"1.0.1", "apkUrl":"https://.../app.apk", "notes":"변경사항"}
 */
public class Updater {
    public static class Info {
        public int versionCode;      // 0 이면 versionName 으로 비교
        public String versionName = "", apkUrl, notes = "";
        public boolean isNewer() {
            if (versionCode > 0) return versionCode > BuildConfig.VERSION_CODE;
            return compareVersion(versionName, BuildConfig.VERSION_NAME) > 0;
        }
        public int skipKey() { return versionCode > 0 ? versionCode : versionName.hashCode(); }
    }

    public interface Progress { void on(long done, long total); }

    public static Info check(String url) throws Exception {
        JSONObject o = new JSONObject(httpGetString(url));
        Info i = new Info();
        if (o.has("tag_name")) {               // GitHub
            i.versionName = o.optString("tag_name").replaceFirst("^[vV]", "");
            i.notes = o.optString("body", "");
            JSONArray as = o.optJSONArray("assets");
            if (as != null) for (int k = 0; k < as.length(); k++) {
                JSONObject a = as.getJSONObject(k);
                if (a.optString("name").toLowerCase().endsWith(".apk")) { i.apkUrl = a.optString("browser_download_url"); break; }
            }
            // 태그를 "v1.0.1+5" 처럼 쓰면 +뒤 숫자를 versionCode로 사용
            int plus = i.versionName.indexOf('+');
            if (plus > 0) {
                try { i.versionCode = Integer.parseInt(i.versionName.substring(plus + 1)); } catch (Exception ignored) { }
                i.versionName = i.versionName.substring(0, plus);
            }
        } else {
            i.versionCode = o.optInt("versionCode", 0);
            i.versionName = o.optString("versionName", "");
            i.apkUrl = o.optString("apkUrl", null);
            i.notes = o.optString("notes", "");
        }
        if (i.apkUrl == null || i.apkUrl.isEmpty()) throw new Exception("업데이트 정보에 APK 주소가 없습니다");
        return i;
    }

    public static File download(Context c, String url, Progress cb) throws Exception {
        HttpURLConnection con = open(url);
        long total = con.getContentLengthLong();
        File f = new File(c.getCacheDir(), "update.apk");
        try (InputStream in = con.getInputStream(); FileOutputStream out = new FileOutputStream(f)) {
            byte[] buf = new byte[64 * 1024];
            long done = 0; int r;
            while ((r = in.read(buf)) > 0) {
                out.write(buf, 0, r);
                done += r;
                if (cb != null) cb.on(done, total);
            }
        } finally { con.disconnect(); }
        return f;
    }

    private static String httpGetString(String url) throws Exception {
        HttpURLConnection con = open(url);
        try (InputStream in = con.getInputStream()) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192]; int r;
            while ((r = in.read(buf)) > 0) bo.write(buf, 0, r);
            return bo.toString(StandardCharsets.UTF_8.name());
        } finally { con.disconnect(); }
    }

    /** 리다이렉트(http↔https 포함)를 직접 따라감 */
    private static HttpURLConnection open(String url) throws Exception {
        for (int hop = 0; hop < 8; hop++) {
            HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
            con.setConnectTimeout(15000);
            con.setReadTimeout(30000);
            con.setInstanceFollowRedirects(false);
            con.setRequestProperty("User-Agent", "PinGPS-Updater");
            con.setRequestProperty("Accept", "application/json, application/octet-stream, */*");
            int code = con.getResponseCode();
            if (code >= 300 && code < 400) {
                String loc = con.getHeaderField("Location");
                con.disconnect();
                url = new URL(new URL(url), loc).toString();
                continue;
            }
            if (code != 200) { con.disconnect(); throw new Exception("서버 응답 오류 (HTTP " + code + ")"); }
            return con;
        }
        throw new Exception("리다이렉트가 너무 많습니다");
    }

    public static int compareVersion(String a, String b) {
        String[] x = a.split("[^0-9]+"), y = b.split("[^0-9]+");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length && !x[i].isEmpty() ? Integer.parseInt(x[i]) : 0;
            int q = i < y.length && !y[i].isEmpty() ? Integer.parseInt(y[i]) : 0;
            if (p != q) return Integer.compare(p, q);
        }
        return 0;
    }
}
