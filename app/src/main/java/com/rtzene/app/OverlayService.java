package com.rtzene.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;
import android.view.Choreographer;
import android.view.Display;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

public class OverlayService extends Service implements Choreographer.FrameCallback {

    public static final String ACTION_START = "com.rtzene.app.action.START";
    public static final String ACTION_STOP = "com.rtzene.app.action.STOP";

    private static final String CHANNEL_ID = "rt_zene_overlay_channel";
    private static final int NOTIFICATION_ID = 1001;

    private static final String PREF_CROSSHAIR_ON = "crosshair_on";
    private static final String PREF_CROSSHAIR_SIZE = "crosshair_size";
    private static final String PREF_CROSSHAIR_STROKE = "crosshair_stroke";
    private static final String PREF_CROSSHAIR_COLOR = "crosshair_color";
    private static final String PREF_FOV_ON = "fov_on";
    private static final String PREF_FOV_RADIUS = "fov_radius";
    private static final String PREF_FOV_COLOR = "fov_color";
    private static final String PREF_HUD_ON = "hud_on";

    private static final int[] PALETTE = {
            0xFF00E5FF, // Electric Cyan
            0xFFFF2A55, // Neon Crimson
            0xFFFFFFFF, // Pure White
            0xFF00FF88  // Tactical Mint
    };

    private static volatile boolean sRunning = false;

    private WindowManager windowManager;
    private View badgeView;
    private View panelView;
    private CrosshairView crosshairView;
    private FovCircleView fovCircleView;
    private TextView tvHudMetrics;
    private AimTrainerView aimTrainerView;

    private WindowManager.LayoutParams badgeParams;
    private WindowManager.LayoutParams panelParams;

    private SharedPreferences prefs;
    private int colorIndex = 0;
    private int fovColorIndex = 1;

    private long lastFrameNanos = 0L;
    private float currentFrameMs = 0f;
    private float displayHz = 60f;
    private boolean hudEnabled = true;

    public static boolean isRunning() {
        return sRunning;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        prefs = getSharedPreferences(MainActivity.PREFS_NAME, MODE_PRIVATE);
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        createNotificationChannel();
        detectDisplayRefreshRate();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : ACTION_START;
        if (ACTION_STOP.equals(action)) {
            cleanupOverlays();
            sRunning = false;
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return START_NOT_STICKY;
        }

        if (!Settings.canDrawOverlays(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }

        Notification notification = buildNotification();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }

        sRunning = true;
        ensureOverlaysCreated();
        applySavedConfig();
        startFrameTiming();

        return START_STICKY;
    }

    private void detectDisplayRefreshRate() {
        try {
            Display display = null;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                display = getDisplay();
            }
            if (display == null) {
                display = windowManager.getDefaultDisplay();
            }
            if (display != null && display.getMode() != null) {
                displayHz = display.getMode().getRefreshRate();
            }
        } catch (Exception ignored) {
            displayHz = 60f;
        }
    }

    private void ensureOverlaysCreated() {
        int overlayType = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
        LayoutInflater inflater = LayoutInflater.from(this);

        if (crosshairView == null) {
            crosshairView = new CrosshairView(this);
            WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    overlayType,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT
            );
            windowManager.addView(crosshairView, p);
        }

        if (fovCircleView == null) {
            fovCircleView = new FovCircleView(this);
            WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    overlayType,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT
            );
            windowManager.addView(fovCircleView, p);
        }

        if (badgeView == null) {
            badgeView = inflater.inflate(R.layout.overlay_badge, null);
            badgeParams = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    overlayType,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT
            );
            badgeParams.gravity = Gravity.TOP | Gravity.START;
            badgeParams.x = 36;
            badgeParams.y = 260;
            setupBadgeDrag();
            windowManager.addView(badgeView, badgeParams);
        }

        if (panelView == null) {
            panelView = inflater.inflate(R.layout.overlay_panel, null);
            panelParams = new WindowManager.LayoutParams(
                    dp(320),
                    dp(440),
                    overlayType,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                    PixelFormat.TRANSLUCENT
            );
            panelParams.gravity = Gravity.CENTER;
            panelView.setVisibility(View.GONE);
            bindPanelControls();
            windowManager.addView(panelView, panelParams);
        }
    }

    private void setupBadgeDrag() {
        badgeView.setOnTouchListener(new View.OnTouchListener() {
            private int initialX;
            private int initialY;
            private float initialTouchX;
            private float initialTouchY;
            private boolean moved;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        initialX = badgeParams.x;
                        initialY = badgeParams.y;
                        initialTouchX = event.getRawX();
                        initialTouchY = event.getRawY();
                        moved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        int dx = Math.round(event.getRawX() - initialTouchX);
                        int dy = Math.round(event.getRawY() - initialTouchY);
                        if (Math.abs(dx) > 8 || Math.abs(dy) > 8) {
                            moved = true;
                        }
                        badgeParams.x = initialX + dx;
                        badgeParams.y = initialY + dy;
                        if (badgeView != null && badgeView.isAttachedToWindow()) {
                            windowManager.updateViewLayout(badgeView, badgeParams);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!moved) {
                            togglePanel();
                        }
                        return true;
                    default:
                        return false;
                }
            }
        });
    }

    private void bindPanelControls() {
        Button btnClosePanel = panelView.findViewById(R.id.btnClosePanel);
        Button btnToggleCrosshair = panelView.findViewById(R.id.btnToggleCrosshair);
        SeekBar seekSize = panelView.findViewById(R.id.seekCrosshairSize);
        SeekBar seekStroke = panelView.findViewById(R.id.seekCrosshairStroke);
        Button btnCrossColor = panelView.findViewById(R.id.btnCrosshairColor);

        Button btnToggleFov = panelView.findViewById(R.id.btnToggleFov);
        SeekBar seekFovRadius = panelView.findViewById(R.id.seekFovRadius);
        Button btnFovColor = panelView.findViewById(R.id.btnFovColor);

        Button btnToggleHud = panelView.findViewById(R.id.btnToggleHud);
        tvHudMetrics = panelView.findViewById(R.id.tvHudMetrics);

        aimTrainerView = panelView.findViewById(R.id.aimTrainerView);
        Button btnTrainerStart = panelView.findViewById(R.id.btnTrainerStart);
        TextView tvTrainerStats = panelView.findViewById(R.id.tvTrainerStats);
        aimTrainerView.setStatsListener((acc, timeLeft, hits) ->
                tvTrainerStats.setText(String.format(java.util.Locale.US,
                        "Precisión: %.1f%% · Hits: %d · Tiempo: %ds", acc, hits, timeLeft)));

        btnClosePanel.setOnClickListener(v -> togglePanel());

        btnToggleCrosshair.setOnClickListener(v -> {
            boolean next = !prefs.getBoolean(PREF_CROSSHAIR_ON, true);
            prefs.edit().putBoolean(PREF_CROSSHAIR_ON, next).apply();
            crosshairView.setEnabledOverlay(next);
            btnToggleCrosshair.setText(next ? "MIRA: ON" : "MIRA: OFF");
        });

        seekSize.setOnSeekBarChangeListener(simpleSeek(val -> {
            int size = Math.max(12, val);
            prefs.edit().putInt(PREF_CROSSHAIR_SIZE, size).apply();
            crosshairView.setReticleSize(size);
        }));

        seekStroke.setOnSeekBarChangeListener(simpleSeek(val -> {
            float stroke = Math.max(2f, val);
            prefs.edit().putFloat(PREF_CROSSHAIR_STROKE, stroke).apply();
            crosshairView.setStrokeWidthPx(stroke);
        }));

        btnCrossColor.setOnClickListener(v -> {
            colorIndex = (colorIndex + 1) % PALETTE.length;
            int color = PALETTE[colorIndex];
            prefs.edit().putInt(PREF_CROSSHAIR_COLOR, color).apply();
            crosshairView.setReticleColor(color);
        });

        btnToggleFov.setOnClickListener(v -> {
            boolean next = !prefs.getBoolean(PREF_FOV_ON, false);
            prefs.edit().putBoolean(PREF_FOV_ON, next).apply();
            fovCircleView.setEnabledOverlay(next);
            btnToggleFov.setText(next ? "FOV: ON" : "FOV: OFF");
        });

        seekFovRadius.setOnSeekBarChangeListener(simpleSeek(val -> {
            float radius = Math.max(60f, val * 3f);
            prefs.edit().putFloat(PREF_FOV_RADIUS, radius).apply();
            fovCircleView.setRadiusPx(radius);
        }));

        btnFovColor.setOnClickListener(v -> {
            fovColorIndex = (fovColorIndex + 1) % PALETTE.length;
            int color = PALETTE[fovColorIndex];
            prefs.edit().putInt(PREF_FOV_COLOR, color).apply();
            fovCircleView.setCircleColor(color);
        });

        btnToggleHud.setOnClickListener(v -> {
            hudEnabled = !hudEnabled;
            prefs.edit().putBoolean(PREF_HUD_ON, hudEnabled).apply();
            btnToggleHud.setText(hudEnabled ? "HUD: ON" : "HUD: OFF");
            updateHudText();
        });

        btnTrainerStart.setOnClickListener(v -> aimTrainerView.startDrill(15));
    }

    private void applySavedConfig() {
        boolean crossOn = prefs.getBoolean(PREF_CROSSHAIR_ON, true);
        int crossSize = prefs.getInt(PREF_CROSSHAIR_SIZE, 36);
        float crossStroke = prefs.getFloat(PREF_CROSSHAIR_STROKE, 4f);
        int crossColor = prefs.getInt(PREF_CROSSHAIR_COLOR, 0xFF00E5FF);

        boolean fovOn = prefs.getBoolean(PREF_FOV_ON, false);
        float fovRadius = prefs.getFloat(PREF_FOV_RADIUS, 210f);
        int fovColor = prefs.getInt(PREF_FOV_COLOR, 0xFFFF2A55);

        hudEnabled = prefs.getBoolean(PREF_HUD_ON, true);

        crosshairView.setEnabledOverlay(crossOn);
        crosshairView.setReticleSize(crossSize);
        crosshairView.setStrokeWidthPx(crossStroke);
        crosshairView.setReticleColor(crossColor);

        fovCircleView.setEnabledOverlay(fovOn);
        fovCircleView.setRadiusPx(fovRadius);
        fovCircleView.setCircleColor(fovColor);

        if (panelView != null) {
            ((Button) panelView.findViewById(R.id.btnToggleCrosshair)).setText(crossOn ? "MIRA: ON" : "MIRA: OFF");
            ((Button) panelView.findViewById(R.id.btnToggleFov)).setText(fovOn ? "FOV: ON" : "FOV: OFF");
            ((Button) panelView.findViewById(R.id.btnToggleHud)).setText(hudEnabled ? "HUD: ON" : "HUD: OFF");
            ((SeekBar) panelView.findViewById(R.id.seekCrosshairSize)).setProgress(crossSize);
            ((SeekBar) panelView.findViewById(R.id.seekCrosshairStroke)).setProgress((int) crossStroke);
            ((SeekBar) panelView.findViewById(R.id.seekFovRadius)).setProgress((int) (fovRadius / 3f));
        }
        updateHudText();
    }

    private void togglePanel() {
        if (panelView == null) return;
        boolean show = panelView.getVisibility() != View.VISIBLE;
        panelView.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    private void startFrameTiming() {
        Choreographer.getInstance().removeFrameCallback(this);
        Choreographer.getInstance().postFrameCallback(this);
    }

    @Override
    public void doFrame(long frameTimeNanos) {
        if (!sRunning) return;
        if (lastFrameNanos != 0L) {
            currentFrameMs = (frameTimeNanos - lastFrameNanos) / 1_000_000f;
        }
        lastFrameNanos = frameTimeNanos;
        updateHudText();
        Choreographer.getInstance().postFrameCallback(this);
    }

    private void updateHudText() {
        if (tvHudMetrics == null) return;
        if (!hudEnabled) {
            tvHudMetrics.setText("HUD dispositivo desactivado");
            return;
        }
        tvHudMetrics.setText(String.format(java.util.Locale.US,
                "Display: %.0f Hz · Frame app: %.2f ms (dispositivo, no in-game)",
                displayHz, currentFrameMs));
    }

    private void cleanupOverlays() {
        Choreographer.getInstance().removeFrameCallback(this);
        removeViewSafe(panelView);
        removeViewSafe(badgeView);
        removeViewSafe(fovCircleView);
        removeViewSafe(crosshairView);
        panelView = null;
        badgeView = null;
        fovCircleView = null;
        crosshairView = null;
    }

    private void removeViewSafe(View v) {
        if (v != null && windowManager != null) {
            try {
                if (v.isAttachedToWindow()) {
                    windowManager.removeView(v);
                }
            } catch (Exception ignored) {
            }
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "RT ZENE Overlay",
                    NotificationManager.IMPORTANCE_LOW
            );
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.createNotificationChannel(channel);
            }
        }
    }

    private Notification buildNotification() {
        Intent intent = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(
                this, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("RT ZENE activo")
                .setContentText("Superposición de utilidades en ejecución")
                .setSmallIcon(android.R.drawable.ic_menu_compass)
                .setContentIntent(pi)
                .setOngoing(true)
                .build();
    }

    @Override
    public void onDestroy() {
        cleanupOverlays();
        sRunning = false;
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private interface IntConsumer {
        void accept(int value);
    }

    private static SeekBar.OnSeekBarChangeListener simpleSeek(IntConsumer consumer) {
        return new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                consumer.accept(progress);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        };
    }
}
