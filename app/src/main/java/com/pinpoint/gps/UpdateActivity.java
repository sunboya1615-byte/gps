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
    private TextView btnCheck, btnInstall;
    private EditText etUrl;
    private Updater.Info info;
    private final Handler ui = new Handler(Looper.getMainLooper());

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setTitle("앱 업데이트");
        if (getActionBar() != null) getActionBar().setDisplayHomeAsUpEnabled(true);
        int p = Ui.dp(this, 14);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(p, p, p, p);

        LinearLayout c1 = Ui.card(this);
        c1.addView(Ui.text(this, "현재 버전", 13, 0xFF64748B, false));
        c1.addView(Ui.text(this, "v" + BuildConfig.VERSION_NAME, 26, 0xFF0F172A, true));
        tvStatus = Ui.text(this, "", 14, 0xFF334155, false);
        tvStatus.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        c1.addView(tvStatus);
        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(0xFF2563EB));
        bar.setVisibility(android.view.View.GONE);
        c1.addView(bar, new LinearLayout.LayoutParams(-1, Ui.dp(this, 10)));
        btnCheck = Ui.button(this, "업데이트 확인", false);
        btnCheck.setOnClickListener(v -> check());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dp(this, 8);
        c1.addView(btnCheck, lp);
        btnInstall = Ui.button(this, "다운로드 및 설치", true);
        btnInstall.setOnClickListener(v -> downloadAndInstall());
        btnInstall.setVisibility(android.view.View.GONE);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(-1, -2);
        lp2.topMargin = Ui.dp(this, 10);
        c1.addView(btnInstall, lp2);
        box.addView(c1, Ui.cardLp(this));

        LinearLayout c2 = Ui.card(this);
        c2.addView(Ui.text(this, "업데이트 확인 주소", 13, 0xFF64748B, false));
        etUrl = new EditText(this);
        etUrl.setText(Prefs.updateUrl(this));
        etUrl.setTextSize(12);
        etUrl.setBackgroundResource(R.drawable.bg_input);
        etUrl.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        LinearLayout.LayoutParams lp3 = new LinearLayout.LayoutParams(-1, -2);
        lp3.topMargin = Ui.dp(this, 6);
        c2.addView(etUrl, lp3);
        box.addView(c2, Ui.cardLp(this));

        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(box);
        setContentView(sv);

        if (getIntent().getBooleanExtra(EXTRA_AUTO, false)) check();
        handleInstallStatus(getIntent());
    }

    @Override public boolean onOptionsItemSelected(android.view.MenuItem i) {
        if (i.getItemId() == android.R.id.home) { finish(); return true; }
        return super.onOptionsItemSelected(i);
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
                Prefs.setNewVersion(UpdateActivity.this, i.isNewer() ? i.versionName : "");
                ui.post(() -> {
                    info = i;
                    btnCheck.setEnabled(true);
                    if (i.isNewer()) {
                        tvStatus.setText("새 버전 v" + i.versionName + " 이 있어요\n\n" + i.notes);
                        btnInstall.setVisibility(android.view.View.VISIBLE);
                    } else {
                        tvStatus.setText("최신 버전을 사용 중이에요 (서버: v" + i.versionName + ")");
                        btnInstall.setVisibility(android.view.View.GONE);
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
            tvStatus.setText("업데이트 완료");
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
                Prefs.setNewVersion(app, i.isNewer() ? i.versionName : "");
                a.runOnUiThread(() -> { if (a instanceof MainActivity) ((MainActivity) a).refreshBadge(); });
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
