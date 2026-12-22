package com.rtzene.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

public class CrosshairView extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean enabledOverlay = true;
    private int reticleSize = 36;

    public CrosshairView(Context context) {
        super(context);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(4f);
        paint.setColor(0xFF00E5FF);
    }

    public void setEnabledOverlay(boolean enabled) {
        this.enabledOverlay = enabled;
        setVisibility(enabled ? VISIBLE : GONE);
        invalidate();
    }

    public void setReticleSize(int sizePx) {
        this.reticleSize = sizePx;
        invalidate();
    }

    public void setStrokeWidthPx(float strokePx) {
        paint.setStrokeWidth(strokePx);
        invalidate();
    }

    public void setReticleColor(int color) {
        paint.setColor(color);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (!enabledOverlay) return;

        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float gap = reticleSize * 0.35f;

        canvas.drawLine(cx - reticleSize, cy, cx - gap, cy, paint);
        canvas.drawLine(cx + gap, cy, cx + reticleSize, cy, paint);
        canvas.drawLine(cx, cy - reticleSize, cx, cy - gap, paint);
        canvas.drawLine(cx, cy + gap, cx, cy + reticleSize, paint);
        canvas.drawPoint(cx, cy, paint);
    }
}
