package com.caleb.mando;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import rikka.shizuku.Shizuku;

public class MainActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(48, 96, 48, 48);
        TextView title = new TextView(this);
        title.setText("Mando Virtual (prueba)\n1) Abre Shizuku y actívalo\n2) Elige un apartado");
        title.setTextSize(18);
        root.addView(title);
        root.addView(section("Juegos GeForce NOW", "gfn"));
        root.addView(section("Juegos Android", "android"));
        Button stop = new Button(this);
        stop.setText("Apagar mando");
        stop.setOnClickListener(v -> stopService(new Intent(this, OverlayService.class)));
        root.addView(stop);
        setContentView(root);
    }

    private Button section(String label, String profile) {
        Button b = new Button(this);
        b.setText(label);
        b.setOnClickListener(v -> start(profile));
        return b;
    }

    private void start(String profile) {
        if (!Settings.canDrawOverlays(this)) {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())));
            return;
        }
        if (!Shizuku.pingBinder()) {
            toast("Shizuku no está activo");
            return;
        }
        if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
            Shizuku.requestPermission(1);
            toast("Acepta el permiso y vuelve a tocar el botón");
            return;
        }
        stopService(new Intent(this, OverlayService.class));
        startForegroundService(new Intent(this, OverlayService.class).putExtra("profile", profile));
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }
}
