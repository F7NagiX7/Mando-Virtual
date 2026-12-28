package com.caleb.mando;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.AppOpsManager;
import android.content.SharedPreferences;
import android.content.pm.ResolveInfo;
import android.os.Process;
import java.util.HashSet;
import java.util.Set;
import java.util.TreeMap;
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
        root.addView(picker("Elegir apps para GeForce NOW", "gfn"));
        root.addView(section("Juegos Android", "android"));
        root.addView(picker("Elegir apps para juegos Android", "android"));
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

    private Button picker(String label, String profile) {
        Button b = new Button(this);
        b.setText(label);
        b.setOnClickListener(v -> chooseApps(profile));
        return b;
    }

    private void chooseApps(String profile) {
        PackageManager pm = getPackageManager();
        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        TreeMap<String, String> apps = new TreeMap<>();
        for (ResolveInfo r : pm.queryIntentActivities(launcher, 0)) {
            String pkg = r.activityInfo.packageName;
            if (!pkg.equals(getPackageName())) {
                apps.put(r.loadLabel(pm).toString().toLowerCase() + "|" + pkg, r.loadLabel(pm).toString());
            }
        }
        String[] names = apps.values().toArray(new String[0]);
        String[] packages = new String[names.length];
        boolean[] checked = new boolean[names.length];
        SharedPreferences prefs = getSharedPreferences("apps", MODE_PRIVATE);
        Set<String> chosen = new HashSet<>(prefs.getStringSet(profile, new HashSet<>()));
        int i = 0;
        for (String key : apps.keySet()) {
            packages[i] = key.substring(key.lastIndexOf('|') + 1);
            checked[i] = chosen.contains(packages[i]);
            i++;
        }
        new AlertDialog.Builder(this)
                .setTitle("Mostrar controles solo en:")
                .setMultiChoiceItems(names, checked, (d, which, on) -> {
                    if (on) chosen.add(packages[which]); else chosen.remove(packages[which]);
                })
                .setPositiveButton("Guardar", (d, w) -> {
                    prefs.edit().putStringSet(profile, chosen).apply();
                    toast("Guardado. Vuelve a tocar el apartado para aplicarlo");
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private boolean hasUsageAccess() {
        AppOpsManager ops = getSystemService(AppOpsManager.class);
        return ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), getPackageName())
                == AppOpsManager.MODE_ALLOWED;
    }

    private void start(String profile) {
        if (!getSharedPreferences("apps", MODE_PRIVATE).getStringSet(profile, new HashSet<>()).isEmpty()
                && !hasUsageAccess()) {
            toast("Activa el acceso de uso para Mando Virtual y vuelve");
            startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
            return;
        }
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
