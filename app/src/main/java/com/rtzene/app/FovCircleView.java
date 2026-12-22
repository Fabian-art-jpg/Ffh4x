package com.rtzene.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

public class FovCircleView extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean enabledOverlay = false;
    private float radiusPx = 210f;

    public FovCircleView(Context context) {
        super(context);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(3f);
        paint.setColor(0xFFFF2A55);
    }

    public void setEnabledOverlay(boolean enabled) {
        this.enabledOverlay = enabled;
        setVisibility(enabled ? VISIBLE : GONE);
        invalidate();
    }

    public void setRadiusPx(float radiusPx) {
        this.radiusPx = radiusPx;
        invalidate();
    }

    public void setCircleColor(int color) {
        paint.setColor(color);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (!enabledOverlay) return;
        canvas.drawCircle(getWidth() / 2f, getHeight() / 2f, radiusPx, paint);
    }
}
