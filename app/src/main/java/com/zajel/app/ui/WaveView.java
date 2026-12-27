package com.zajel.app.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** الموج السفلي بطبقتين. */
public final class WaveView extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    public WaveView(Context context) {
        super(context);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();

        paint.setColor(Color.rgb(210, 240, 251));
        path.reset();
        path.moveTo(0, h * 0.14f);
        path.cubicTo(w * 0.22f, -h * 0.10f, w * 0.38f, h * 0.55f,
                w * 0.62f, h * 0.52f);
        path.cubicTo(w * 0.78f, h * 0.50f, w * 0.88f, h * 0.20f,
                w, h * 0.16f);
        path.lineTo(w, h);
        path.lineTo(0, h);
        path.close();
        canvas.drawPath(path, paint);

        paint.setColor(Color.rgb(185, 231, 248));
        path.reset();
        path.moveTo(0, h * 0.62f);
        path.cubicTo(w * 0.20f, h * 0.30f, w * 0.42f, h * 0.78f,
                w * 0.66f, h * 0.86f);
        path.cubicTo(w * 0.82f, h * 0.90f, w * 0.90f, h * 0.76f,
                w, h * 0.68f);
        path.lineTo(w, h);
        path.lineTo(0, h);
        path.close();
        canvas.drawPath(path, paint);
    }
}
