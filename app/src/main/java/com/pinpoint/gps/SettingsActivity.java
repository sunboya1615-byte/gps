package com.pinpoint.gps;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MenuItem;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** 설정 허브: 세팅 가이드 / 업데이트 / 조이스틱 / 앱 정보 */
public class SettingsActivity extends Activity {
    private LinearLayout box;
    private TextView updSub, updPill;
    private final Handler ui = new Handler(Looper.getMainLooper());

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setTitle("설정");
        if (getActionBar() != null) getActionBar().setDisplayHomeAsUpEnabled(true);
        ScrollView sv = new ScrollView(this);
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 14);
        box.setPadding(p, p, p, p);
        sv.addView(box);
        setContentView(sv);
    }

    @Override public boolean onOptionsItemSelected(MenuItem i) {
        if (i.getItemId() == android.R.id.home) { finish(); return true; }
        return super.onOptionsItemSelected(i);
    }

    @Override protected void onResume() { super.onResume(); render(); checkUpdateQuietly(); }

    private void render() {
        box.removeAllViews();

        // ── 기본 세팅 ──
        section("기본 세팅");
        int req = 0, ok = 0;
        for (SetupChecks.Item it : SetupChecks.list(this)) if (it.required) { req++; if (Boolean.TRUE.equals(it.ok)) ok++; }
        boolean allOk = req == ok;
        row(R.drawable.ic_tune, "세팅 가이드",
                allOk ? "필수 설정이 모두 완료됐어요" : "필수 설정 " + ok + " / " + req + " 완료 · 눌러서 마저 하기",
                allOk ? Ui.pill(this, "완료", R.drawable.bg_pill_green, 0xFF16A34A)
                      : Ui.pill(this, "설정 필요", R.drawable.bg_pill_red, 0xFFDC2626),
                () -> startActivity(new Intent(this, SetupGuideActivity.class)));

        // ── 업데이트 ──
        section("업데이트");
        String nv = Prefs.newVersion(this);
        updPill = nv.isEmpty() ? Ui.pill(this, "확인 중", R.drawable.bg_pill_gray, 0xFF64748B)
                : Ui.pill(this, "새 버전", R.drawable.bg_pill_red, 0xFFDC2626);
        updSub = null;
        row(R.drawable.ic_refresh, "앱 업데이트",
                nv.isEmpty() ? "현재 v" + BuildConfig.VERSION_NAME : "v" + nv + " 설치 가능 · 눌러서 업데이트",
                updPill, () -> startActivity(new Intent(this, UpdateActivity.class).putExtra(UpdateActivity.EXTRA_AUTO, true)));

        // ── 조이스틱 ──
        section("조이스틱");
        int si = Math.min(Prefs.speedIdx(this), MockLocationService.SPEED_LABELS.length - 1);
        row(R.drawable.ic_gamepad, "이동 속도", MockLocationService.SPEED_LABELS[si], null, this::chooseSpeed);

        // ── 앱 정보 ──
        section("앱 정보");
        row(R.drawable.ic_file, "사용 설명서", "기능 설명과 파일 형식 안내 (웹)", null,
                () -> startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/sunboya1615-byte/gps#readme"))));
        row(R.drawable.ic_place, "버전", "핀포인트 GPS v" + BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")", null, null);
    }

    private void section(String title) {
        TextView t = Ui.text(this, title, 13, 0xFF64748B, true);
        t.setPadding(Ui.dp(this, 6), Ui.dp(this, box.getChildCount() == 0 ? 2 : 14), 0, Ui.dp(this, 8));
        box.addView(t);
    }

    /** 아이콘 · 제목/설명 · (배지) · › 로 된 한 줄짜리 카드 */
    private TextView row(int icon, String title, String sub, TextView badge, Runnable onClick) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackgroundResource(R.drawable.item_card);
        int p = Ui.dp(this, 14);
        r.setPadding(p, p, p, p);

        ImageView iv = new ImageView(this);
        iv.setImageResource(icon);
        iv.setImageTintList(android.content.res.ColorStateList.valueOf(0xFF2563EB));
        iv.setBackgroundResource(R.drawable.bg_avatar);
        int ip = Ui.dp(this, 9);
        iv.setPadding(ip, ip, ip, ip);
        r.addView(iv, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));

        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.addView(Ui.text(this, title, 16, 0xFF0F172A, true));
        TextView s = Ui.text(this, sub, 13, 0xFF64748B, false);
        tx.addView(s);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        lp.setMarginStart(Ui.dp(this, 14));
        r.addView(tx, lp);

        if (badge != null) r.addView(badge);
        if (onClick != null) {
            ImageView ch = new ImageView(this);
            ch.setImageResource(R.drawable.ic_chevron);
            ch.setImageTintList(android.content.res.ColorStateList.valueOf(0xFFCBD5E1));
            r.addView(ch, new LinearLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22)));
            r.setOnClickListener(v -> onClick.run());
        }
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
        rl.bottomMargin = Ui.dp(this, 8);
        box.addView(r, rl);
        if (title.equals("앱 업데이트")) updSub = s;
        return s;
    }

    private void chooseSpeed() {
        new AlertDialog.Builder(this).setTitle("조이스틱 이동 속도")
                .setSingleChoiceItems(MockLocationService.SPEED_LABELS, Prefs.speedIdx(this), (d, w) -> {
                    Prefs.setSpeedIdx(this, w);
                    MockLocationService.speedMps = MockLocationService.SPEED_VALUES[w];
                    d.dismiss();
                    render();
                }).show();
    }

    /** 화면을 열 때 서버에 새 버전이 있는지 조용히 확인해서 표시 */
    private void checkUpdateQuietly() {
        String url = Prefs.updateUrl(this);
        new Thread(() -> {
            String nv = null; boolean failed = false;
            try {
                Updater.Info i = Updater.check(url);
                nv = i.isNewer() ? i.versionName : "";
                Prefs.setNewVersion(this, nv);
            } catch (Exception e) { failed = true; }
            final String fv = nv; final boolean ff = failed;
            ui.post(() -> {
                if (isFinishing() || updSub == null || updPill == null) return;
                if (ff) {
                    updSub.setText("현재 v" + BuildConfig.VERSION_NAME + " · 확인 실패 (인터넷 연결 확인)");
                    updPill.setText("오류"); updPill.setBackgroundResource(R.drawable.bg_pill_gray); updPill.setTextColor(0xFF64748B);
                } else if (fv.isEmpty()) {
                    updSub.setText("현재 v" + BuildConfig.VERSION_NAME + " · 최신 버전이에요");
                    updPill.setText("최신"); updPill.setBackgroundResource(R.drawable.bg_pill_green); updPill.setTextColor(0xFF16A34A);
                } else {
                    updSub.setText("v" + fv + " 설치 가능 · 눌러서 업데이트");
                    updPill.setText("새 버전"); updPill.setBackgroundResource(R.drawable.bg_pill_red); updPill.setTextColor(0xFFDC2626);
                }
            });
        }).start();
    }
}
