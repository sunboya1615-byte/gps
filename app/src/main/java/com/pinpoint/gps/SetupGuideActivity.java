package com.pinpoint.gps;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MenuItem;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/** 단계별 설정 가이드: 각 항목의 상태를 보여주고 버튼으로 해당 설정 화면을 바로 연다 */
public class SetupGuideActivity extends Activity {
    private LinearLayout box;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Prefs.setGuideShown(this);
        setTitle("설정 가이드");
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

    @Override protected void onResume() { super.onResume(); render(); }
    @Override public void onRequestPermissionsResult(int rc, String[] perms, int[] res) { render(); }

    private void render() {
        box.removeAllViews();
        List<SetupChecks.Item> items = SetupChecks.list(this);
        int req = 0, reqOk = 0;
        for (SetupChecks.Item it : items) if (it.required) { req++; if (Boolean.TRUE.equals(it.ok)) reqOk++; }
        boolean allOk = req == reqOk;

        // 진행 상황 카드
        LinearLayout head = Ui.card(this);
        head.addView(Ui.text(this, allOk ? "준비 완료!" : "필수 설정 " + reqOk + " / " + req, 22, 0xFF0F172A, true));
        TextView sub = Ui.text(this, allOk ? "이제 위치 고정을 사용할 수 있어요." :
                "아래 '필요' 항목을 위에서부터 차례로 완료하세요.\n설정하고 뒤로 돌아오면 자동으로 다시 확인합니다.", 13, 0xFF64748B, false);
        sub.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 12));
        head.addView(sub);
        ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        pb.setMax(req);
        pb.setProgress(reqOk);
        pb.setProgressTintList(android.content.res.ColorStateList.valueOf(allOk ? 0xFF16A34A : 0xFF2563EB));
        head.addView(pb, new LinearLayout.LayoutParams(-1, Ui.dp(this, 8)));
        if (allOk) {
            TextView go = Ui.button(this, "시작하기", true);
            go.setOnClickListener(v -> finish());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = Ui.dp(this, 14);
            head.addView(go, lp);
        }
        box.addView(head, Ui.cardLp(this));

        for (SetupChecks.Item it : items) {
            LinearLayout card = Ui.card(this);
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            TextView title = Ui.text(this, it.title, 16, 0xFF0F172A, true);
            row.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
            TextView pill;
            if (Boolean.TRUE.equals(it.ok)) pill = Ui.pill(this, "완료", R.drawable.bg_pill_green, 0xFF16A34A);
            else if (it.ok == null) pill = Ui.pill(this, "권장", R.drawable.bg_pill_gray, 0xFF64748B);
            else if (it.required) pill = Ui.pill(this, "필요", R.drawable.bg_pill_red, 0xFFDC2626);
            else pill = Ui.pill(this, "선택", R.drawable.bg_pill_gray, 0xFF64748B);
            row.addView(pill);
            card.addView(row);

            if (!Boolean.TRUE.equals(it.ok)) {
                TextView d = Ui.text(this, it.desc, 13, 0xFF475569, false);
                d.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 10));
                card.addView(d);
                TextView btn = Ui.button(this, "설정 열기", it.required && it.ok != null);
                btn.setOnClickListener(v -> SetupChecks.open(this, it.key));
                card.addView(btn, new LinearLayout.LayoutParams(-1, -2));
            } else {
                card.setAlpha(0.75f);
            }
            box.addView(card, Ui.cardLp(this));
        }
    }
}
