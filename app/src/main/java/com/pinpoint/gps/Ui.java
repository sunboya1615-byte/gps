package com.pinpoint.gps;

import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 코드로 만드는 화면(설정 가이드, 업데이트)용 공통 스타일 */
final class Ui {
    static int dp(Context c, float v) { return (int) (v * c.getResources().getDisplayMetrics().density); }

    static LinearLayout card(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackgroundResource(R.drawable.bg_card);
        l.setElevation(dp(c, 1));
        int p = dp(c, 16);
        l.setPadding(p, p, p, p);
        return l;
    }

    static LinearLayout.LayoutParams cardLp(Context c) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(c, 12);
        return lp;
    }

    static TextView text(Context c, String s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setLineSpacing(dp(c, 2), 1f);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }

    static TextView pill(Context c, String s, int bgRes, int color) {
        TextView t = text(c, s, 12, color, true);
        t.setBackgroundResource(bgRes);
        t.setPadding(dp(c, 10), dp(c, 3), dp(c, 10), dp(c, 3));
        return t;
    }

    /** primary=true 파란 버튼, false 연한 버튼 */
    static TextView button(Context c, String s, boolean primary) {
        TextView t = text(c, s, 15, primary ? 0xFFFFFFFF : 0xFF2563EB, true);
        t.setBackgroundResource(primary ? R.drawable.btn_primary : R.drawable.btn_soft);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(c, 48));
        t.setPadding(dp(c, 18), 0, dp(c, 18), 0);
        t.setClickable(true);
        t.setFocusable(true);
        return t;
    }
}
