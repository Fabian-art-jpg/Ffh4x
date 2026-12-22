package com.rtzene.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.CountDownTimer;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.Nullable;

import java.util.Random;

public class AimTrainerView extends View {

    public interface StatsListener {
        void onStatsUpdated(float accuracyPercent, long secondsLeft, int hits);
    }

    private final Paint targetPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Random random = new Random();

    private float targetX = -1f;
    private float targetY = -1f;
    private float targetRadius = 42f;
    private int shots = 0;
    private int hits = 0;
    private long secondsLeft = 0;
    private boolean active = false;
    private CountDownTimer timer;
    private StatsListener statsListener;

    public AimTrainerView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        targetPaint.setColor(0xFF00E5FF);
        bgPaint.setColor(0xFF101318);
    }

    public void setStatsListener(StatsListener listener) {
        this.statsListener = listener;
    }

    public void startDrill(int durationSeconds) {
        if (timer != null) {
            timer.cancel();
        }
        shots = 0;
        hits = 0;
        active = true;
        secondsLeft = durationSeconds;
        spawnTarget();
        notifyStats();

        timer = new CountDownTimer(durationSeconds * 1000L, 1000L) {
            @Override
            public void onTick(long millisUntilFinished) {
                secondsLeft = millisUntilFinished / 1000L;
                notifyStats();
            }

            @Override
            public void onFinish() {
                secondsLeft = 0;
                active = false;
                targetX = -1f;
                notifyStats();
                invalidate();
            }
        }.start();
    }

    private void spawnTarget() {
        int w = Math.max(1, getWidth());
        int h = Math.max(1, getHeight());
        float pad = targetRadius + 16f;
        targetX = pad + random.nextFloat() * Math.max(1f, w - pad * 2f);
        targetY = pad + random.nextFloat() * Math.max(1f, h - pad * 2f);
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!active || event.getActionMasked() != MotionEvent.ACTION_DOWN) {
            return super.onTouchEvent(event);
        }
        shots++;
        float dx = event.getX() - targetX;
        float dy = event.getY() - targetY;
        if (Math.hypot(dx, dy) <= targetRadius * 1.2f) {
            hits++;
            spawnTarget();
        }
        notifyStats();
        return true;
    }

    private void notifyStats() {
        if (statsListener != null) {
            float acc = shots == 0 ? 0f : (hits * 100f / shots);
            statsListener.onStatsUpdated(acc, secondsLeft, hits);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        canvas.drawRect(0, 0, getWidth(), getHeight(), bgPaint);
        if (active && targetX >= 0 && targetY >= 0) {
            canvas.drawCircle(targetX, targetY, targetRadius, targetPaint);
        }
    }
}
