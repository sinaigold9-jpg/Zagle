package com.zajel.app.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.zajel.app.R;
import com.zajel.app.domain.CallMessage;

/** يرسم بطاقة سجل المكالمة: سهم ملوّن + أيقونة صوت/فيديو + نص. */
public final class CallBubble {

    private static final int RED = Color.rgb(229, 72, 77);
    private static final int GREEN = Color.rgb(43, 182, 115);

    private CallBubble() { }

    public static void bind(
            Context context,
            LinearLayout bubble,
            CallMessage call,
            boolean outgoing,
            String name,
            int ink,
            int muted
    ) {
        int tint = call.answered() ? GREEN : RED;

        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumWidth(dp(context, 190));

        TextView arrow = new TextView(context);
        arrow.setText(outgoing ? "↗" : "↙");
        arrow.setTextSize(22);
        arrow.setTextColor(tint);
        arrow.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        arrow.setGravity(Gravity.CENTER);
        row.addView(arrow, new LinearLayout.LayoutParams(
                dp(context, 28), -2));

        ImageView icon = new ImageView(context);
        icon.setImageResource(call.video
                ? R.drawable.ic_videocam
                : R.drawable.ic_call);
        icon.setColorFilter(tint, PorterDuff.Mode.SRC_IN);
        icon.setContentDescription(call.video
                ? "مكالمة فيديو" : "مكالمة صوتية");

        LinearLayout.LayoutParams iconParams =
                new LinearLayout.LayoutParams(
                        dp(context, 22), dp(context, 22));
        iconParams.setMarginStart(dp(context, 4));
        iconParams.setMarginEnd(dp(context, 10));
        row.addView(icon, iconParams);

        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);

        TextView title = new TextView(context);
        title.setText(call.title(outgoing, name));
        title.setTextSize(15);
        title.setTextColor(ink);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        texts.addView(title);

        TextView sub = new TextView(context);
        sub.setText(call.subtitle(outgoing));
        sub.setTextSize(12);
        sub.setTextColor(call.answered() ? muted : tint);
        texts.addView(sub);

        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));

        bubble.addView(row);
    }

    private static int dp(Context context, float value) {
        return (int) (value * context.getResources()
                .getDisplayMetrics().density + 0.5f);
    }
}
