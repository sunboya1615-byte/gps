package com.pinpoint.gps;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;

/** 앱 내 업데이트: 새 버전 확인 → APK 다운로드 → 시스템 설치 화면 */
public class UpdateActivity extends Activity {
    public static final String EXTRA_AUTO = "auto";
    private static final String ACTION_INSTALL_STATUS = "com.pinpoint.gps.INSTALL_STATUS";

    private TextView tvStatus;
    private ProgressBar bar;
    private Button btnCheck, btnInstall;
    private EditText etUrl;
    private Updater.Info info;
    private final Handler ui = new Handler(Looper.getMainLooper());

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        int p = dp(16);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(p, p, p, p);

        TextView ver = new TextView(this);
        ver.setTextSize(16);
        ver.setText("현재 버전: " + BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")");
        box.addView(ver);

        TextView l = new TextView(this);
        l.setText("\n업데이트 확인 주소 (GitHub Releases API 또는 version.json)");
        l.setTextSize(12);
        box.addView(l);
        etUrl = new EditText(this);
        etUrl.setText(Prefs.updateUrl(this));
        etUrl.setTextSize(12);
        box.addView(etUrl);

        btnCheck = new Button(this);
        btnCheck.setText("업데이트 확인");
        btnCheck.setOnClickListener(v -> check());
        box.addView(btnCheck);

        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        bar.setVisibility(android.view.View.GONE);
        box.addView(bar);

        tvStatus = new TextView(this);
        tvStatus.setPadding(0, dp(10), 0, dp(10));
        tvStatus.setTextSize(14);
        box.addView(tvStatus);

        btnInstall = new Button(this);
        btnInstall.setText("다운로드 및 설치");
        btnInstall.setEnabled(false);
        btnInstall.setOnClickListener(v -> downloadAndInstall());
        box.addView(btnInstall);

        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(box);
        setContentView(sv);

        if (getIntent().getBooleanExtra(EXTRA_AUTO, false)) check();
        handleInstallStatus(getIntent());
    }

    private void check() {
        String url = etUrl.getText().toString().trim();
        Prefs.setUpdateUrl(this, url);
        if (url.contains("OWNER/REPO")) {
            tvStatus.setText("업데이트 주소가 아직 설정되지 않았습니다.\n배포용 GitHub 저장소 주소(또는 version.json 주소)를 입력하세요.");
            return;
        }
        btnCheck.setEnabled(false);
        tvStatus.setText("확인 중...");
        new Thread(() -> {
            try {
                Updater.Info i = Updater.check(url);
                ui.post(() -> {
                    info = i;
                    btnCheck.setEnabled(true);
                    if (i.isNewer()) {
                        tvStatus.setText("🆕 새 버전 " + i.versionName + " 이(가) 있습니다.\n\n" + i.notes);
                        btnInstall.setEnabled(true);
                    } else {
                        tvStatus.setText("✅ 최신 버전입니다. (서버: " + i.versionName + ")");
                        btnInstall.setEnabled(false);
                    }
                });
            } catch (Exception e) {
                ui.post(() -> { btnCheck.setEnabled(true); tvStatus.setText("확인 실패: " + e.getMessage()); });
            }
        }).start();
    }

    private void downloadAndInstall() {
        if (info == null) return;
        if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
            new AlertDialog.Builder(this)
                    .setTitle("설치 권한 필요")
                    .setMessage("앱 안에서 업데이트를 설치하려면 '이 출처의 앱 설치 허용'을 켜야 합니다.\n켠 뒤 뒤로가기로 돌아와 다시 눌러주세요.")
                    .setPositiveButton("설정 열기", (d, w) -> startActivity(new Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName()))))
                    .setNegativeButton("취소", null).show();
            return;
        }
        btnInstall.setEnabled(false);
        btnCheck.setEnabled(false);
        bar.setVisibility(android.view.View.VISIBLE);
        bar.setProgress(0);
        tvStatus.setText("다운로드 중...");
        new Thread(() -> {
            try {
                File apk = Updater.download(this, info.apkUrl, (done, total) -> ui.post(() -> {
                    if (total > 0) bar.setProgress((int) (done * 1000 / total));
                    tvStatus.setText(String.format("다운로드 중... %.1f MB", done / 1048576.0));
                }));
                ui.post(() -> tvStatus.setText("설치 준비 중..."));
                install(apk);
            } catch (Exception e) {
                ui.post(() -> {
                    tvStatus.setText("실패: " + e.getMessage());
                    btnInstall.setEnabled(true); btnCheck.setEnabled(true);
                    bar.setVisibility(android.view.View.GONE);
                });
            }
        }).start();
    }

    /** PackageInstaller 세션으로 설치 (FileProvider 불필요, 안드로이드 6~14 공통) */
    private void install(File apk) throws Exception {
        PackageInstaller pi = getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(getPackageName());
        if (Build.VERSION.SDK_INT >= 31)
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        int id = pi.createSession(params);
        try (PackageInstaller.Session s = pi.openSession(id)) {
            try (InputStream in = new FileInputStream(apk); OutputStream out = s.openWrite("base.apk", 0, apk.length())) {
                byte[] buf = new byte[65536]; int r;
                while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
                s.fsync(out);
            }
            Intent cb = new Intent(this, UpdateActivity.class).setAction(ACTION_INSTALL_STATUS)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
            int fl = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            PendingIntent pend = PendingIntent.getActivity(this, id, cb, fl);
            s.commit(pend.getIntentSender());
        }
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        handleInstallStatus(i);
    }

    private void handleInstallStatus(Intent i) {
        if (i == null || !ACTION_INSTALL_STATUS.equals(i.getAction())) return;
        int st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = i.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) { tvStatus.setText("설치 확인 화면에서 [업데이트]를 누르세요."); startActivity(confirm); }
        } else if (st == PackageInstaller.STATUS_SUCCESS) {
            tvStatus.setText("✅ 업데이트 완료");
        } else {
            String msg = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
            tvStatus.setText("설치 실패: " + msg + "\n(서명이 다른 APK이거나 버전코드가 낮으면 설치되지 않습니다)");
            btnInstall.setEnabled(true); btnCheck.setEnabled(true);
        }
        bar.setVisibility(android.view.View.GONE);
    }

    /** 메인 화면에서 조용히 호출: 새 버전이 있으면 알림 대화상자 */
    public static void autoCheck(Activity a) {
        String url = Prefs.updateUrl(a);
        if (url.contains("OWNER/REPO")) return;
        if (System.currentTimeMillis() - Prefs.lastUpdateCheck(a) < 3 * 3600_000L) return;
        Prefs.setLastUpdateCheck(a, System.currentTimeMillis());
        Context app = a.getApplicationContext();
        new Thread(() -> {
            try {
                Updater.Info i = Updater.check(url);
                if (!i.isNewer() || Prefs.skippedVersion(app) == i.skipKey()) return;
                a.runOnUiThread(() -> {
                    if (a.isFinishing()) return;
                    new AlertDialog.Builder(a)
                            .setTitle("새 버전 " + i.versionName)
                            .setMessage(i.notes.isEmpty() ? "업데이트가 있습니다." : i.notes)
                            .setPositiveButton("업데이트", (d, w) -> a.startActivity(
                                    new Intent(a, UpdateActivity.class).putExtra(EXTRA_AUTO, true)))
                            .setNeutralButton("이 버전 건너뛰기", (d, w) -> Prefs.setSkippedVersion(app, i.skipKey()))
                            .setNegativeButton("나중에", null).show();
                });
            } catch (Exception ignored) { }
        }).start();
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    static void toast(Context c, String s) { Toast.makeText(c, s, Toast.LENGTH_SHORT).show(); }
}
