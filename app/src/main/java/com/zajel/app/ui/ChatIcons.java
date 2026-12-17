package com.zajel.app.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.View;
import android.widget.ImageButton;
import android.widget.LinearLayout;

/**
 * أزرار الشات بأسلوب تطبيقات المراسلة الحديثة:
 * أيقونة vector داخل دائرة مع تأثير لمس (ripple) بدل رموز الإيموجي.
 */
public final class ChatIcons {

    private static final int ICON_PADDING_DP = 10;

    private ChatIcons() { }

    /** زر أيقونة بدون خلفية، مثل مكالمة الصوت والفيديو في الهيدر. */
    public static ImageButton plain(
            Context context,
            int iconRes,
            CharSequence description,
            int tint) {

        ImageButton button = base(context, iconRes, description, tint);
        button.setBackground(ripple(tint, null));
        return button;
    }

    /** زر دائري بخلفية ملونة، مثل الإرسال والميكروفون. */
    public static ImageButton filled(
            Context context,
            int iconRes,
            CharSequence description,
            int tint,
            int fillColor) {

        ImageButton button = base(context, iconRes, description, tint);
        button.setBackground(ripple(tint, circle(fillColor)));
        return button;
    }

    /** تبديل الأيقونة ووصفها مع الحفاظ على اللون، مثل ميكروفون ↔ إرسال. */
    public static void swap(
            ImageButton button,
            int iconRes,
            CharSequence description) {

        button.setImageResource(iconRes);
        button.setContentDescription(description);
    }

    /** مظهر التفعيل أو التعطيل. */
    public static void setEnabledLook(View view, boolean enabled) {
        view.setEnabled(enabled);
        view.setAlpha(enabled ? 1f : 0.4f);
    }

    /** مقاسات مربعة بالـ dp مع هامش بداية اختياري. */
    public static LinearLayout.LayoutParams box(
            Context context,
            int sizeDp,
            int marginStartDp) {

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                dp(context, sizeDp),
                dp(context, sizeDp));

        params.setMarginStart(dp(context, marginStartDp));
        return params;
    }

    public static GradientDrawable roundRect(int color, float radiusPx) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radiusPx);
        return drawable;
    }

    public static GradientDrawable circle(int color) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.OVAL);
        drawable.setColor(color);
        return drawable;
    }

    public static int dp(Context context, float value) {
        return (int) (value * context.getResources()
                .getDisplayMetrics().density + 0.5f);
    }

    private static ImageButton base(
            Context context,
            int iconRes,
            CharSequence description,
            int tint) {

        ImageButton button = new ImageButton(context);
        button.setImageResource(iconRes);
        button.setColorFilter(tint, PorterDuff.Mode.SRC_IN);
        button.setScaleType(ImageButton.ScaleType.CENTER_INSIDE);

        int padding = dp(context, ICON_PADDING_DP);
        button.setPadding(padding, padding, padding, padding);

        button.setContentDescription(description);
        button.setClickable(true);
        button.setFocusable(true);

        return button;
    }

    private static RippleDrawable ripple(
            int tint,
            GradientDrawable content) {

        int rippleColor = (tint & 0x00FFFFFF) | 0x33000000;

        GradientDrawable mask = new GradientDrawable();
        mask.setShape(GradientDrawable.OVAL);
        mask.setColor(Color.WHITE);

        return new RippleDrawable(
                ColorStateList.valueOf(rippleColor),
                content,
                mask);
    }
          }
