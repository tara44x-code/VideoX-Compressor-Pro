package com.mohannadsatlink.videox;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

/** ثلاث بطاقات: ضغط عالي ومتوسط وخفيف، وكل بطاقة تعرض الحجم المتوقع لهذا الفيديو بالذات. */
final class LevelPicker extends LinearLayout {
    interface Listener { void onPicked(FrameMath.Level level); }

    private static final int[] COLORS = {Color.rgb(255, 120, 73), Color.rgb(35, 142, 255), Color.rgb(52, 218, 140)};
    private final LinearLayout[] cards = new LinearLayout[3];
    private final TextView[] details = new TextView[3], results = new TextView[3];
    private final String[] descriptions;
    private FrameMath.Level level = FrameMath.Level.MEDIUM;
    private boolean active = true;
    private Listener listener;

    LevelPicker(Context context, boolean convert) {
        super(context);
        setOrientation(VERTICAL);
        String[] titles = convert ? new String[]{"حجم صغير", "متوازن", "أعلى جودة"} : new String[]{"ضغط عالي  •  High", "ضغط متوسط  •  Medium", "ضغط خفيف  •  Low"};
        descriptions = new String[]{"أصغر حجم، للإرسال والواتساب", "توازن بين الحجم والوضوح", "أعلى نقاوة بالدقة الأصلية"};
        for (int i = 0; i < 3; i++) {
            FrameMath.Level value = FrameMath.Level.values()[i];
            LinearLayout card = new LinearLayout(context); card.setOrientation(HORIZONTAL); card.setGravity(Gravity.CENTER_VERTICAL); card.setPadding(dp(16), dp(13), dp(16), dp(13));
            LinearLayout text = new LinearLayout(context); text.setOrientation(VERTICAL);
            text.addView(text(titles[i], 17, Color.WHITE, true)); details[i] = text(descriptions[i], 13, Color.rgb(170, 188, 218), false); text.addView(details[i]);
            card.addView(text, new LayoutParams(0, -2, 1));
            results[i] = text("", 15, COLORS[i], true); results[i].setGravity(Gravity.CENTER); LayoutParams side = new LayoutParams(-2, -2); side.setMarginStart(dp(12)); card.addView(results[i], side);
            card.setClickable(true); card.setOnClickListener(v -> { select(value); if (listener != null) listener.onPicked(value); });
            LayoutParams params = new LayoutParams(-1, -2); params.topMargin = i == 0 ? 0 : dp(9);
            cards[i] = card; addView(card, params);
        }
        select(level);
    }

    void setListener(Listener value) { listener = value; }
    FrameMath.Level level() { return level; }
    void select(FrameMath.Level value) { level = value; active = true; style(); }
    /** يطفئ التحديد عندما يكتب المستخدم حجماً أو معدلاً بنفسه. */
    void setActive(boolean value) { active = value; style(); }
    void setResult(FrameMath.Level value, String size, String resolution) {
        int i = value.ordinal(); results[i].setText(size); details[i].setText(descriptions[i] + (resolution.isEmpty() ? "" : "\n" + resolution));
    }

    private void style() {
        for (int i = 0; i < 3; i++) {
            boolean on = active && i == level.ordinal(); int color = COLORS[i];
            GradientDrawable shape = new GradientDrawable(); shape.setCornerRadius(dp(18));
            shape.setColor(on ? Color.rgb(16 + (color >> 16 & 255) / 7, 25 + (color >> 8 & 255) / 7, 44 + (color & 255) / 7) : Color.rgb(16, 25, 44));
            shape.setStroke(dp(on ? 2 : 1), on ? color : Color.rgb(42, 58, 84));
            cards[i].setBackground(shape); cards[i].setSelected(on);
        }
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(getContext()); view.setText(value); view.setTextSize(size); view.setTextColor(color); view.setGravity(Gravity.START);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
