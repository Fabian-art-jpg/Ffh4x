package com.rtzene.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.core.app.NotificationCompat;

public class OverlayService extends Service {

    public static final String ACTION_STOP = "com.rtzene.app.action.STOP_OVERLAY";

    private static final String CHANNEL_ID = "rtzene_overlay_channel";
    private static final int NOTIF_ID = 1001;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private WindowManager windowManager;
    private View badgeView;
    private WindowManager.LayoutParams badgeParams;
    private View panelView;
    private WindowManager.LayoutParams panelParams;

    private boolean crosshairEnabled = false;
    private boolean fovEnabled = false;
    private boolean hudEnabled = false;
    private boolean trainerRunning = false;
    private int trainerHits = 0;
    private long trainerTotalMs = 0;
    private long lastTargetShownMs = 0;
    private int crosshairColorIndex = 0;
    private int fovColorIndex = 0;

    private static final int[] PALETTE = {
            Color.parseColor("#00E5FF"),
            Color.parseColor("#FF2A6D"),
            Color.parseColor("#05D9E8"),
            Color.parseColor("#39FF14"),
            Color.parseColor("#FFD166")
    };

    private final Runnable hudRunnable = new Runnable() {
        @Override
        public void run() {
            if (!hudEnabled || panelView == null) {
                return;
            }
            TextView tvHudMetrics = panelView.findViewById(R.id.tvHudMetrics);
            if (tvHudMetrics != null) {
                float hz = getDisplayRefreshRate();
                tvHudMetrics.setText(String.format("Hz: %.0f | FPS: %.0f", hz, hz));
            }
            mainHandler.postDelayed(this, 1000L);
        }
    };

    private final Runnable trainerRunnable = new Runnable() {
        @Override
        public void run() {
            if (!trainerRunning || panelView == null) {
                return;
            }
            View target = panelView.findViewById(R.id.aimTrainerView);
            if (target != null) {
                lastTargetShownMs = System.currentTimeMillis();
                target.setBackgroundColor(PALETTE[(trainerHits + 1) % PALETTE.length]);
            }
            mainHandler.postDelayed(this, 1200L);
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        createNotificationChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }

        Notification notification = buildNotification();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIF_ID, notification);
        }

        if (!Settings.canDrawOverlays(this)) {
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }

        if (windowManager != null && badgeView == null) {
            showBadge();
        }
        return START_STICKY;
    }

    private Notification buildNotification() {
        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("RT ZENE")
                .setContentText("Utilidad flotante activa")
                .setSmallIcon(android.R.drawable.ic_menu_info_details)
                .setOngoing(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build();
    }

    private void showBadge() {
        badgeView = LayoutInflater.from(this).inflate(R.layout.overlay_badge, null);

        int windowType = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;

        badgeParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                windowType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
        );
        badgeParams.gravity = Gravity.TOP | Gravity.START;
        badgeParams.x = 32;
        badgeParams.y = 220;

        attachDragAndClick(badgeView, badgeParams, this::togglePanel);

        try {
            windowManager.addView(badgeView, badgeParams);
        } catch (RuntimeException e) {
            badgeView = null;
            stopSelf();
        }
    }

    private void attachDragAndClick(View target, WindowManager.LayoutParams params, Runnable onClick) {
        target.setOnTouchListener(new View.OnTouchListener() {
            private int initialX;
            private int initialY;
            private float initialTouchX;
            private float initialTouchY;
            private boolean moved;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        initialX = params.x;
                        initialY = params.y;
                        initialTouchX = event.getRawX();
                        initialTouchY = event.getRawY();
                        moved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        int dx = Math.round(event.getRawX() - initialTouchX);
                        int dy = Math.round(event.getRawY() - initialTouchY);
                        if (Math.abs(dx) > 10 || Math.abs(dy) > 10) {
                            moved = true;
                        }
                        params.x = initialX + dx;
                        params.y = initialY + dy;
                        if (windowManager != null && target.isAttachedToWindow()) {
                            windowManager.updateViewLayout(target, params);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!moved && onClick != null) {
                            onClick.run();
                            v.performClick();
                        }
                        return true;
                    default:
                        return false;
                }
            }
        });
    }

    private void togglePanel() {
        if (panelView != null) {
            removePanel();
            return;
        }
        if (windowManager == null) {
            return;
        }

        panelView = LayoutInflater.from(this).inflate(R.layout.overlay_panel, null);

        int windowType = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;

        panelParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                windowType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
        );
        panelParams.gravity = Gravity.CENTER;

        bindPanelControls(panelView);

        try {
            windowManager.addView(panelView, panelParams);
        } catch (RuntimeException e) {
            panelView = null;
        }
    }

    private void bindPanelControls(View root) {
        Button btnClosePanel = root.findViewById(R.id.btnClosePanel);
        Button btnToggleCrosshair = root.findViewById(R.id.btnToggleCrosshair);
        SeekBar seekCrosshairSize = root.findViewById(R.id.seekCrosshairSize);
        SeekBar seekCrosshairStroke = root.findViewById(R.id.seekCrosshairStroke);
        Button btnCrosshairColor = root.findViewById(R.id.btnCrosshairColor);
        Button btnToggleFov = root.findViewById(R.id.btnToggleFov);
        SeekBar seekFovRadius = root.findViewById(R.id.seekFovRadius);
        Button btnFovColor = root.findViewById(R.id.btnFovColor);
        Button btnToggleHud = root.findViewById(R.id.btnToggleHud);
        TextView tvHudMetrics = root.findViewById(R.id.tvHudMetrics);
        View aimTrainerView = root.findViewById(R.id.aimTrainerView);
        Button btnTrainerStart = root.findViewById(R.id.btnTrainerStart);
        TextView tvTrainerStats = root.findViewById(R.id.tvTrainerStats);

        btnClosePanel.setOnClickListener(v -> removePanel());

        btnToggleCrosshair.setText(crosshairEnabled ? "MIRA: ON" : "MIRA: OFF");
        btnToggleCrosshair.setOnClickListener(v -> {
            crosshairEnabled = !crosshairEnabled;
            btnToggleCrosshair.setText(crosshairEnabled ? "MIRA: ON" : "MIRA: OFF");
        });

        seekCrosshairSize.setOnSeekBarChangeListener(simpleSeekListener(val -> { }));
        seekCrosshairStroke.setOnSeekBarChangeListener(simpleSeekListener(val -> { }));

        btnCrosshairColor.setOnClickListener(v -> {
            crosshairColorIndex = (crosshairColorIndex + 1) % PALETTE.length;
            btnCrosshairColor.setTextColor(PALETTE[crosshairColorIndex]);
        });

        btnToggleFov.setText(fovEnabled ? "FOV: ON" : "FOV: OFF");
        btnToggleFov.setOnClickListener(v -> {
            fovEnabled = !fovEnabled;
            btnToggleFov.setText(fovEnabled ? "FOV: ON" : "FOV: OFF");
        });

        seekFovRadius.setOnSeekBarChangeListener(simpleSeekListener(val -> { }));

        btnFovColor.setOnClickListener(v -> {
            fovColorIndex = (fovColorIndex + 1) % PALETTE.length;
            btnFovColor.setTextColor(PALETTE[fovColorIndex]);
        });

        btnToggleHud.setText(hudEnabled ? "HUD: ON" : "HUD: OFF");
        btnToggleHud.setOnClickListener(v -> {
            hudEnabled = !hudEnabled;
            btnToggleHud.setText(hudEnabled ? "HUD: ON" : "HUD: OFF");
            mainHandler.removeCallbacks(hudRunnable);
            if (hudEnabled) {
                mainHandler.post(hudRunnable);
            } else {
                tvHudMetrics.setText("Hz: -- | FPS: --");
            }
        });

        aimTrainerView.setOnClickListener(v -> {
            if (!trainerRunning || lastTargetShownMs == 0L) {
                return;
            }
            long reaction = Math.max(1L, System.currentTimeMillis() - lastTargetShownMs);
            trainerHits++;
            trainerTotalMs += reaction;
            long avg = trainerTotalMs / trainerHits;
            tvTrainerStats.setText("Hits: " + trainerHits + " | Avg: " + avg + "ms");
            lastTargetShownMs = 0L;
            aimTrainerView.setBackgroundColor(Color.parseColor("#22FFFFFF"));
        });

        btnTrainerStart.setText(trainerRunning ? "Detener Aim Trainer" : "Iniciar Aim Trainer");
        btnTrainerStart.setOnClickListener(v -> {
            trainerRunning = !trainerRunning;
            btnTrainerStart.setText(trainerRunning ? "Detener Aim Trainer" : "Iniciar Aim Trainer");
            mainHandler.removeCallbacks(trainerRunnable);
            if (trainerRunning) {
                mainHandler.post(trainerRunnable);
            } else {
                aimTrainerView.setBackgroundColor(Color.parseColor("#22FFFFFF"));
            }
        });
    }

    private SeekBar.OnSeekBarChangeListener simpleSeekListener(java.util.function.IntConsumer onValue) {
        return new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                onValue.accept(progress);
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) { }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) { }
        };
    }

    private float getDisplayRefreshRate() {
        if (windowManager != null && windowManager.getDefaultDisplay() != null) {
            float fps = windowManager.getDefaultDisplay().getRefreshRate();
            return fps > 0f ? fps : 60f;
        }
        return 60f;
    }

    private void removePanel() {
        mainHandler.removeCallbacks(hudRunnable);
        mainHandler.removeCallbacks(trainerRunnable);
        if (windowManager != null && panelView != null) {
            try {
                if (panelView.isAttachedToWindow()) {
                    windowManager.removeView(panelView);
                }
            } catch (RuntimeException ignored) { }
        }
        panelView = null;
        panelParams = null;
    }

    private void removeBadge() {
        if (windowManager != null && badgeView != null) {
            try {
                if (badgeView.isAttachedToWindow()) {
                    windowManager.removeView(badgeView);
                }
            } catch (RuntimeException ignored) { }
        }
        badgeView = null;
        badgeParams = null;
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "RT ZENE Overlay",
                    NotificationManager.IMPORTANCE_LOW
            );
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }
    }

    @Override
    public void onDestroy() {
        removePanel();
        removeBadge();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
