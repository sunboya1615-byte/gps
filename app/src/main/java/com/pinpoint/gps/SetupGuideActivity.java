package com.pinpoint.gps;

import android.app.Activity;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** 단계별 설정 가이드: 각 항목의 상태(✅/❌)를 보여주고 버튼으로 해당 설정 화면을 바로 연다 */
public class SetupGuideActivity extends Activity {
    private LinearLayout box;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Prefs.setGuideShown(this);
        ScrollView sv = new ScrollView(this);
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = dp(14);
        box.setPadding(p, p, p, p);
        sv.addView(box);
        setContentView(sv);
    }

    @Override protected void onResume() { super.onResume(); render(); }

    @Override public void onRequestPermissionsResult(int rc, String[] perms, int[] res) { render(); }

    private void render() {
        box.removeAllViews();
        boolean allOk = SetupChecks.allRequiredOk(this);

        TextView head = new TextView(this);
        head.setTextSize(16);
        head.setTypeface(null, Typeface.BOLD);
        head.setPadding(0, 0, 0, dp(10));
        head.setText(allOk ? "✅ 필수 설정이 모두 완료되었습니다!\n이제 위치 고정을 사용할 수 있습니다."
                : "아래 ❌ 항목을 위에서부터 순서대로 [설정 열기]를 눌러 완료하세요.\n설정 후 뒤로가기로 돌아오면 자동으로 다시 확인합니다.");
        head.setTextColor(allOk ? 0xFF2E7D32 : 0xFFC62828);
        box.addView(head);

        for (SetupChecks.Item it : SetupChecks.list(this)) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(12), dp(10), dp(12), dp(10));
            card.setBackgroundColor(it.ok == null ? 0xFFF5F5F5 : it.ok ? 0xFFE8F5E9 : 0xFFFFEBEE);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = dp(8);

            TextView t = new TextView(this);
            String mark = it.ok == null ? "💡" : it.ok ? "✅" : (it.required ? "❌" : "⚠️");
            t.setText(mark + "  " + it.title + (it.required ? "" : "  (선택)"));
            t.setTextSize(16);
            t.setTypeface(null, Typeface.BOLD);
            t.setTextColor(0xFF111111);
            card.addView(t);

            TextView d = new TextView(this);
            d.setText(it.desc);
            d.setTextSize(13);
            d.setTextColor(0xFF444444);
            d.setPadding(0, dp(4), 0, dp(4));
            card.addView(d);

            if (!Boolean.TRUE.equals(it.ok)) {
                Button btn = new Button(this);
                btn.setText("설정 열기 →");
                btn.setOnClickListener(v -> SetupChecks.open(this, it.key));
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-2, -2);
                blp.gravity = Gravity.END;
                card.addView(btn, blp);
            }
            box.addView(card, lp);
        }

        Button done = new Button(this);
        done.setText("완료 / 돌아가기");
        done.setOnClickListener(v -> finish());
        box.addView(done);
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }
}
