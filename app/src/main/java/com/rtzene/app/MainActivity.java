package com.rtzene.app;

import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

public class MainActivity extends AppCompatActivity {

    private static final String PREFS_NAME = "rtzene_prefs";
    private static final String KEY_VALIDATED = "vip_validated";
    private static final String VALID_VIP_KEY = "RTZENE-VIP";

    private LinearLayout layoutLoginCard;
    private LinearLayout layoutDashboardCard;
    private EditText etKeyInput;
    private TextView tvAuthStatus;
    private SharedPreferences prefs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);

        layoutLoginCard = findViewById(R.id.layoutLoginCard);
        layoutDashboardCard = findViewById(R.id.layoutDashboardCard);
        etKeyInput = findViewById(R.id.etKeyInput);
        tvAuthStatus = findViewById(R.id.tvAuthStatus);

        Button btnValidateKey = findViewById(R.id.btnValidateKey);
        Button btnGetKey = findViewById(R.id.btnGetKey);
        Button btnStartOverlay = findViewById(R.id.btnStartOverlay);
        Button btnStopOverlay = findViewById(R.id.btnStopOverlay);
        Button btnOpenOverlaySettings = findViewById(R.id.btnOpenOverlaySettings);
        Button btnLogout = findViewById(R.id.btnLogout);

        btnValidateKey.setOnClickListener(v -> validateKey());
        btnGetKey.setOnClickListener(v -> Toast.makeText(this, "Clave de prueba: RTZENE-VIP", Toast.LENGTH_SHORT).show());
        btnStartOverlay.setOnClickListener(v -> startOverlayService());
        btnStopOverlay.setOnClickListener(v -> stopOverlayService());
        btnOpenOverlaySettings.setOnClickListener(v -> openOverlayPermissionSettings());
        btnLogout.setOnClickListener(v -> {
            prefs.edit().putBoolean(KEY_VALIDATED, false).apply();
            refreshSessionUi();
        });

        refreshSessionUi();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshSessionUi();
    }

    private void validateKey() {
        String key = etKeyInput.getText().toString().trim();
        if (VALID_VIP_KEY.equalsIgnoreCase(key)) {
            prefs.edit().putBoolean(KEY_VALIDATED, true).apply();
            tvAuthStatus.setText("Estado: VIP activo");
            refreshSessionUi();
        } else {
            tvAuthStatus.setText("Estado: Clave inválida");
        }
    }

    private void refreshSessionUi() {
        boolean isVip = prefs.getBoolean(KEY_VALIDATED, false);
        layoutLoginCard.setVisibility(isVip ? View.GONE : View.VISIBLE);
        layoutDashboardCard.setVisibility(isVip ? View.VISIBLE : View.GONE);
        if (isVip) {
            tvAuthStatus.setText("Estado: VIP activo");
        }
    }

    private void startOverlayService() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Activa primero 'Mostrar sobre otras apps'", Toast.LENGTH_LONG).show();
            openOverlayPermissionSettings();
            return;
        }

        Intent intent = new Intent(this, OverlayService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent);
        } else {
            startService(intent);
        }
    }

    private void stopOverlayService() {
        Intent intent = new Intent(this, OverlayService.class);
        intent.setAction(OverlayService.ACTION_STOP);
        startService(intent);
    }

    private void openOverlayPermissionSettings() {
        Intent intent = new Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:" + getPackageName())
        );
        startActivity(intent);
    }
}
