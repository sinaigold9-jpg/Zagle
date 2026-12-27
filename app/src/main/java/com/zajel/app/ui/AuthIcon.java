package com.zajel.app.ui;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;

/** أيقونات مرسومة بالكود على شبكة 24×24. */
public final class AuthIcon extends Drawable {

    public enum Type { MAIL, LOCK, PERSON, SEND }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Type type;
    private final int color;
    private final int size;

    public AuthIcon(Type type, int color, int size) {
        this.type = type;
        this.color = color;
        this.size = size;
        setBounds(0, 0, size, size);
    }

    @Override
    public void draw(Canvas canvas) {
        canvas.save();
        canvas.translate(getBounds().left, getBounds().top);
        canvas.scale(getBounds().width() / 24f, getBounds().height() / 24f);

        paint.setColor(color);
        paint.setStyle(Paint.Style.FILL);
        Path path = new Path();

        switch (type) {
            case MAIL:
                canvas.drawRoundRect(1, 4, 23, 20, 2, 2, paint);
                paint.setColor(0xFFFFFFFF);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(2);
                path.moveTo(2, 7);
                path.lineTo(12, 13.5f);
                path.lineTo(22, 7);
                canvas.drawPath(path, paint);
                break;

            case LOCK:
                canvas.drawRoundRect(3, 9.5f, 21, 23, 2.5f, 2.5f, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(2.6f);
                path.moveTo(7, 10);
                path.lineTo(7, 7);
                path.cubicTo(7, 0.3f, 17, 0.3f, 17, 7);
                path.lineTo(17, 10);
                canvas.drawPath(path, paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xFFFFFFFF);
                canvas.drawCircle(12, 15, 2, paint);
                canvas.drawRect(11.1f, 15, 12.9f, 19, paint);
                break;

            case PERSON:
                canvas.drawCircle(12, 6.5f, 5, paint);
                path.moveTo(2, 22);
                path.cubicTo(2, 11, 22, 11, 22, 22);
                path.close();
                canvas.drawPath(path, paint);
                break;

            case SEND:
                path.moveTo(1, 10);
                path.lineTo(23, 2);
                path.lineTo(18, 21);
                path.lineTo(11.5f, 16);
                path.lineTo(9, 21);
                path.lineTo(8, 14);
                path.lineTo(18, 6);
                path.lineTo(6, 13);
                path.close();
                canvas.drawPath(path, paint);
                break;
        }

        canvas.restore();
    }

    @Override
    public int getIntrinsicWidth() {
        return size;
    }

    @Override
    public int getIntrinsicHeight() {
        return size;
    }

    @Override
    public void setAlpha(int alpha) {
        paint.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(ColorFilter filter) {
        paint.setColorFilter(filter);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
