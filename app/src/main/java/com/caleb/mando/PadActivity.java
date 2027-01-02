package com.caleb.mando;

import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;

/** Fondo negro para usar el teléfono como mando de la laptop. */
public class PadActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        Button visible = new Button(this);
        visible.setText("Hacer visible para emparejar");
        visible.setOnClickListener(v -> {
            try {
                startActivity(new Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE));
            } catch (SecurityException ignored) { }
        });
        root.addView(visible, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        setContentView(root);
    }

    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    @Override protected void onStart() {
        super.onStart();
        startForegroundService(new Intent(this, OverlayService.class).putExtra("profile", "laptop"));
    }

    @Override protected void onStop() {
        super.onStop();
        stopService(new Intent(this, OverlayService.class));
    }
}
