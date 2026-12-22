package com.rtzene.app;

import android.Manifest;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import java.util.Locale;
import java.util.regex.Pattern;

public class MainActivity extends AppCompatActivity {

    public static final String PREFS_NAME = "rt_zene_prefs";
    public static final String KEY_AUTH_VALID = "auth_valid";
    public static final String KEY_AUTH_CODE = "auth_code";

    private static final Pattern KEY_PATTERN = Pattern.compile("^RTZ-[A-Z0-9]{4}-[A-Z0-9]{4}$");

    private EditText etKeyInput;
    private TextView tvAuthStatus;
    private TextView tvSessionBadge;
    private LinearLayout layoutLoginCard;
    private LinearLayout layoutDashboardCard;
    private Button btnStartOverlay;
    private Button btnStopOverlay;

    private final ActivityResultLauncher<String> notificationPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) {
                    startOverlayServiceSafe();
                } else {
                    Toast.makeText(this, "Permiso de notificación denegado; iniciando overlay.", Toast.LENGTH_SHORT).show();
                    startOverlayServiceSafe();
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        etKeyInput = findViewById(R.id.etKeyInput);
        tvAuthStatus = findViewById(R.id.tvAuthStatus);
        tvSessionBadge = findViewById(R.id.tvSessionBadge);
        layoutLoginCard = findViewById(R.id.layoutLoginCard);
        layoutDashboardCard = findViewById(R.id.layoutDashboardCard);
        btnStartOverlay = findViewById(R.id.btnStartOverlay);
        btnStopOverlay = findViewById(R.id.btnStopOverlay);

        Button btnValidateKey = findViewById(R.id.btnValidateKey);
        Button btnGetKey = findViewById(R.id.btnGetKey);
        Button btnLogout = findViewById(R.id.btnLogout);
        Button btnOpenOverlaySettings = findViewById(R.id.btnOpenOverlaySettings);

        btnValidateKey.setOnClickListener(v -> validateAndSaveKey());
        btnGetKey.setOnClickListener(v -> generateLocalTrialKey());
        btnLogout.setOnClickListener(v -> logoutSession());
        btnOpenOverlaySettings.setOnClickListener(v -> openOverlayPermissionPage());
        btnStartOverlay.setOnClickListener(v -> requestPermissionsAndStartOverlay());
        btnStopOverlay.setOnClickListener(v -> stopOverlayServiceSafe());

        restoreSessionState();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateOverlayStatusUi();
    }

    private void restoreSessionState() {
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        boolean isValid = prefs.getBoolean(KEY_AUTH_VALID, false);
        String savedKey = prefs.getString(KEY_AUTH_CODE, "");

        if (isValid && isValidKeyFormat(savedKey)) {
            etKeyInput.setText(savedKey);
            showAuthenticatedState(savedKey, "Sesión local restaurada (sin servidor remoto)");
        } else {
            showUnauthenticatedState("Ingresa una clave con formato RTZ-XXXX-XXXX");
        }
    }

    private void validateAndSaveKey() {
        String raw = etKeyInput.getText().toString().trim().toUpperCase(Locale.US);
        etKeyInput.setText(raw);

        if (TextUtils.isEmpty(raw)) {
            showUnauthenticatedState("Estado: clave vacía.");
            return;
        }
        if (!isValidKeyFormat(raw)) {
            showUnauthenticatedState("Estado: formato inválido. Usa RTZ-XXXX-XXXX.");
            return;
        }

        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        prefs.edit()
                .putBoolean(KEY_AUTH_VALID, true)
                .putString(KEY_AUTH_CODE, raw)
                .apply();

        showAuthenticatedState(raw, "Clave válida (validación local honesta)");
    }

    private void generateLocalTrialKey() {
        String candidate = "RTZ-RMX3-771A";
        etKeyInput.setText(candidate);
        tvAuthStatus.setTextColor(0xFF00E5FF);
        tvAuthStatus.setText("Clave local sugerida: " + candidate + " — pulsa ACTIVAR");
    }

    private void logoutSession() {
        stopOverlayServiceSafe();
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        prefs.edit()
                .putBoolean(KEY_AUTH_VALID, false)
                .remove(KEY_AUTH_CODE)
                .apply();
        etKeyInput.setText("");
        showUnauthenticatedState("Sesión cerrada y estado local reiniciado.");
    }

    private void showAuthenticatedState(String key, String message) {
        layoutLoginCard.setVisibility(View.GONE);
        layoutDashboardCard.setVisibility(View.VISIBLE);
        tvSessionBadge.setText("VIP ACTIVO · " + key);
        tvAuthStatus.setTextColor(0xFF00E5FF);
        tvAuthStatus.setText(message);
        updateOverlayStatusUi();
    }

    private void showUnauthenticatedState(String message) {
        layoutLoginCard.setVisibility(View.VISIBLE);
        layoutDashboardCard.setVisibility(View.GONE);
        tvAuthStatus.setTextColor(0xFFFF2A55);
        tvAuthStatus.setText(message);
    }

    private boolean isValidKeyFormat(String key) {
        return key != null && KEY_PATTERN.matcher(key).matches();
    }

    private void openOverlayPermissionPage() {
        Intent intent = new Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:" + getPackageName())
        );
        startActivity(intent);
    }

    private void requestPermissionsAndStartOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Activa 'Mostrar sobre otras apps' para RT ZENE.", Toast.LENGTH_LONG).show();
            openOverlayPermissionPage();
            return;
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
                return;
            }
        }
        startOverlayServiceSafe();
    }

    private void startOverlayServiceSafe() {
        Intent intent = new Intent(this, OverlayService.class);
        intent.setAction(OverlayService.ACTION_START);
        ContextCompat.startForegroundService(this, intent);
        updateOverlayStatusUi();
    }

    private void stopOverlayServiceSafe() {
        Intent intent = new Intent(this, OverlayService.class);
        intent.setAction(OverlayService.ACTION_STOP);
        startService(intent);
        updateOverlayStatusUi();
    }

    private void updateOverlayStatusUi() {
        boolean canDraw = Settings.canDrawOverlays(this);
        btnStartOverlay.setEnabled(canDraw);
        btnStopOverlay.setEnabled(OverlayService.isRunning());
    }
}
