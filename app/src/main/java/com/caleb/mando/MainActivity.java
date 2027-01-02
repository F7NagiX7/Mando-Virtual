package com.caleb.mando;

import android.Manifest;
import android.app.Activity;
import android.os.Build;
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
import android.view.View;
import android.widget.EditText;
import android.widget.ScrollView;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import org.json.JSONException;
import org.json.JSONObject;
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
        addSection(root, "Juegos GeForce NOW", "gfn");
        addSection(root, "Juegos Android", "android");
        addSection(root, "Mando para laptop (Bluetooth)", "laptop");
        Button stop = new Button(this);
        stop.setText("Apagar mando");
        stop.setOnClickListener(v -> stopService(new Intent(this, OverlayService.class)));
        root.addView(stop);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        setContentView(scroll);
    }

    private Button section(String label, String profile) {
        Button b = new Button(this);
        b.setText(label);
        b.setOnClickListener(v -> start(profile));
        return b;
    }

    private String target = "android";

    private void addSection(LinearLayout root, String title, String section) {
        root.addView(section(title, section));
        if (!section.equals("laptop")) root.addView(picker("Elegir apps", section));
        LinearLayout row = new LinearLayout(this);
        row.addView(small("Perfiles", v -> profiles(section)));
        row.addView(small("Importar", v -> file(section, Intent.ACTION_OPEN_DOCUMENT, 2)));
        row.addView(small("Exportar", v -> file(section, Intent.ACTION_CREATE_DOCUMENT, 3)));
        root.addView(row);
    }

    private Button small(String label, View.OnClickListener action) {
        Button b = new Button(this);
        b.setText(label);
        b.setOnClickListener(action);
        return b;
    }

    /** Vuelve a cargar los controles si ya están en pantalla. */
    private void changed(String message) {
        stopService(new Intent(this, OverlayService.class));
        toast(message + ". Toca el apartado para verlo");
    }

    private void profiles(String section) {
        String[] names = Layouts.names(this, section).toArray(new String[0]);
        String current = Layouts.current(this, section);
        new AlertDialog.Builder(this)
                .setTitle("Perfil actual: " + current)
                .setItems(names, (d, i) -> {
                    stopService(new Intent(this, OverlayService.class));
                    Layouts.select(this, section, names[i]);
                    changed("Perfil " + names[i]);
                })
                .setPositiveButton("Nuevo", (d, w) -> newProfile(section))
                .setNegativeButton("Borrar actual", (d, w) -> {
                    if (current.equals(Layouts.MAIN)) { toast("El perfil principal no se borra"); return; }
                    stopService(new Intent(this, OverlayService.class));
                    Layouts.delete(this, section, current);
                    changed("Perfil borrado");
                })
                .show();
    }

    private void newProfile(String section) {
        EditText input = new EditText(this);
        input.setHint("Ej.: Warzone");
        new AlertDialog.Builder(this)
                .setTitle("Nombre (copia del perfil actual)")
                .setView(input)
                .setPositiveButton("Crear", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty()) return;
                    stopService(new Intent(this, OverlayService.class));
                    Layouts.save(this, section, name, Layouts.load(this, section));
                    Layouts.select(this, section, name);
                    changed("Perfil creado");
                })
                .show();
    }

    private void file(String section, String action, int request) {
        target = section;
        Intent intent = new Intent(action).addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(request == 3 ? "application/json" : "*/*");
        if (request == 3) intent.putExtra(Intent.EXTRA_TITLE, Layouts.current(this, section) + ".json");
        startActivityForResult(intent, request);
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("target", target);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        try {
            if (request == 3) {
                try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                    out.write(Layouts.load(this, target).toString(2).getBytes(StandardCharsets.UTF_8));
                }
                toast("Controles exportados");
                return;
            }
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                byte[] buffer = new byte[4096];
                for (int n; (n = in.read(buffer)) > 0; ) {
                    bytes.write(buffer, 0, n);
                    if (bytes.size() > 200000) throw new IOException("archivo muy grande");
                }
            }
            JSONObject layout = Layouts.check(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
            stopService(new Intent(this, OverlayService.class));
            String name = "Importado " + Layouts.names(this, target).size();
            Layouts.save(this, target, name, layout);
            Layouts.select(this, target, name);
            changed("Importado como " + name);
        } catch (IOException | JSONException e) {
            toast("Ese archivo no es un diseño de Mando Virtual");
        }
    }

    private void startLaptop() {
        if (Build.VERSION.SDK_INT < 28) { toast("Necesita Android 9 o más nuevo"); return; }
        if (!Settings.canDrawOverlays(this)) {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())));
            return;
        }
        if (Build.VERSION.SDK_INT >= 31
                && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] {Manifest.permission.BLUETOOTH_CONNECT,
                    Manifest.permission.BLUETOOTH_ADVERTISE}, 4);
            toast("Acepta el permiso y vuelve a tocar");
            return;
        }
        stopService(new Intent(this, OverlayService.class));
        startActivity(new Intent(this, PadActivity.class));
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
        if (profile.equals("laptop")) {
            startLaptop();
            return;
        }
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
