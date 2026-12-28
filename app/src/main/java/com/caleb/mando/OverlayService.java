package com.caleb.mando;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.os.Handler;
import android.os.Looper;
import java.util.HashSet;
import java.util.Set;
import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.os.IBinder;
import android.os.RemoteException;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import rikka.shizuku.Shizuku;

public class OverlayService extends Service {
    // Todos los controles que se pueden añadir
    private static final String[] TYPES = {
        "LS", "RS", "A", "B", "X", "Y", "LB", "RB", "LT", "RT",
        "L3", "R3", "SELECT", "START", "UP", "DOWN", "LEFT", "RIGHT"
    };
    private static final String DEFAULT_LAYOUT =
        "LS,0.05,0.52,0.38;RS,0.62,0.55,0.34;A,0.86,0.62,0.15;B,0.92,0.45,0.15;X,0.80,0.45,0.15;"
        + "Y,0.86,0.28,0.15;LT,0.05,0.08,0.15;RT,0.86,0.06,0.15;START,0.55,0.04,0.12";

    private WindowManager windows;
    private final List<Control> controls = new ArrayList<>();
    private Control selected;
    private View pencil;
    private LinearLayout panel;
    private boolean editing = false;
    private String profile = "android";
    private float alpha = 0.7f;
    private IPadService pad;
    private Shizuku.UserServiceArgs args;
    private Set<String> allowed = new HashSet<>();
    private String foreground = "";
    private long lastCheck = 0;
    private boolean visible = true;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable watcher = new Runnable() {
        @Override public void run() {
            updateVisibility();
            handler.postDelayed(this, 700);
        }
    };

    private final ServiceConnection connection = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, IBinder binder) {
            pad = IPadService.Stub.asInterface(binder);
            try {
                toast(pad.open() ? "Mando conectado" : "No se pudo crear el mando");
            } catch (RemoteException e) {
                toast("Error: " + e.getMessage());
            }
        }
        @Override public void onServiceDisconnected(ComponentName name) { pad = null; }
    };

    @Override public void onCreate() {
        super.onCreate();
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("pad", "Mando", NotificationManager.IMPORTANCE_LOW));
        startForeground(1, new Notification.Builder(this, "pad").setContentTitle("Mando activo")
                .setSmallIcon(android.R.drawable.ic_media_play).build());
        windows = getSystemService(WindowManager.class);
        args = new Shizuku.UserServiceArgs(new ComponentName(getPackageName(), PadService.class.getName()))
                .daemon(false).processNameSuffix("pad").version(2);
        Shizuku.bindUserService(args, connection);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && intent.getStringExtra("profile") != null) profile = intent.getStringExtra("profile");
        clear();
        load();
        showPencil();
        allowed = new HashSet<>(getSharedPreferences("apps", MODE_PRIVATE)
                .getStringSet(profile, new HashSet<>()));
        visible = true;
        lastCheck = System.currentTimeMillis() - 3600000;
        handler.removeCallbacks(watcher);
        watcher.run();
        return START_NOT_STICKY;
    }

    // ---------- Mostrar solo en las apps elegidas ----------

    /** Sin apps elegidas, los controles se ven siempre. */
    private void updateVisibility() {
        if (!allowed.isEmpty()) {
            long now = System.currentTimeMillis();
            UsageEvents events = getSystemService(UsageStatsManager.class).queryEvents(lastCheck, now);
            UsageEvents.Event event = new UsageEvents.Event();
            while (events.getNextEvent(event)) {
                if (event.getEventType() == UsageEvents.Event.MOVE_TO_FOREGROUND) {
                    foreground = event.getPackageName();
                }
            }
            lastCheck = now - 2000;
        }
        boolean show = allowed.isEmpty() || allowed.contains(foreground);
        if (show == visible) return;
        visible = show;
        if (!show) {
            if (editing) toggleEdit();
            for (Control c : controls) c.release();
            send();
        }
        int state = show ? View.VISIBLE : View.GONE;
        for (Control c : controls) c.setVisibility(state);
        if (pencil != null) pencil.setVisibility(state);
    }

    // ---------- Guardar y cargar ----------

    private SharedPreferences prefs() { return getSharedPreferences("layouts", MODE_PRIVATE); }

    private void load() {
        alpha = prefs().getFloat(profile + "_alpha", 0.7f);
        String saved = prefs().getString(profile, DEFAULT_LAYOUT);
        for (String item : saved.split(";")) {
            String[] f = item.split(",");
            if (f.length == 4) add(f[0], Float.parseFloat(f[1]), Float.parseFloat(f[2]), Float.parseFloat(f[3]));
        }
    }

    private void save() {
        StringBuilder out = new StringBuilder();
        for (Control c : controls) {
            out.append(String.format(Locale.US, "%s,%.4f,%.4f,%.4f;", c.type, c.fx, c.fy, c.size));
        }
        prefs().edit().putString(profile, out.toString()).putFloat(profile + "_alpha", alpha).apply();
    }

    // ---------- Ventanas ----------

    private WindowManager.LayoutParams params(int w, int h) {
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(w, h,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_SPLIT_TOUCH,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.START;
        return p;
    }

    /** El tamaño es una fracción del lado corto de la pantalla; la posición, del ancho y alto. */
    private void place(Control c) {
        DisplayMetrics m = getResources().getDisplayMetrics();
        int px = Math.round(c.size * Math.min(m.widthPixels, m.heightPixels));
        WindowManager.LayoutParams p = (WindowManager.LayoutParams) c.getLayoutParams();
        p.width = px;
        p.height = px;
        p.x = Math.round(c.fx * m.widthPixels);
        p.y = Math.round(c.fy * m.heightPixels);
        windows.updateViewLayout(c, p);
    }

    private Control add(String type, float fx, float fy, float size) {
        Control c = new Control(type, fx, fy, size);
        windows.addView(c, params(1, 1));
        controls.add(c);
        place(c);
        return c;
    }

    private void showPencil() {
        Button b = button("✎", v -> toggleEdit());
        b.setAlpha(0.6f);
        WindowManager.LayoutParams p = params(130, 130);
        p.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        windows.addView(b, p);
        pencil = b;
    }

    // ---------- Editor ----------

    private void toggleEdit() {
        editing = !editing;
        selected = null;
        for (Control c : controls) c.release();
        send();
        if (editing) {
            showMainPanel();
            toast("Toca un botón para elegirlo y arrástralo para moverlo");
        } else {
            closePanel();
            save();
            toast("Diseño guardado");
        }
        for (Control c : controls) c.invalidate();
    }

    private Button button(String text, View.OnClickListener action) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setOnClickListener(action);
        return b;
    }

    private LinearLayout row(LinearLayout parent) {
        LinearLayout r = new LinearLayout(this);
        parent.addView(r);
        return r;
    }

    private LinearLayout newPanel() {
        closePanel();
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(Color.argb(230, 30, 30, 30));
        return panel;
    }

    private void showPanel() {
        WindowManager.LayoutParams p = params(WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT);
        p.gravity = Gravity.CENTER;
        windows.addView(panel, p);
    }

    private void closePanel() {
        if (panel != null) windows.removeView(panel);
        panel = null;
    }

    private void showMainPanel() {
        LinearLayout root = newPanel();
        LinearLayout first = row(root);
        first.addView(button("+ Añadir", v -> showAddPanel()));
        first.addView(button("Borrar", v -> delete()));
        first.addView(button("Más grande", v -> resize(1.1f)));
        first.addView(button("Más chico", v -> resize(0.9f)));
        LinearLayout second = row(root);
        second.addView(button("Más visible", v -> fade(0.1f)));
        second.addView(button("Más transparente", v -> fade(-0.1f)));
        second.addView(button("Restablecer", v -> reset()));
        second.addView(button("Guardar", v -> toggleEdit()));
        showPanel();
    }

    private void showAddPanel() {
        LinearLayout root = newPanel();
        LinearLayout current = null;
        for (int i = 0; i < TYPES.length; i++) {
            if (i % 6 == 0) current = row(root);
            String type = TYPES[i];
            current.addView(button(type, v -> {
                selected = add(type, 0.42f, 0.12f, type.endsWith("S") && type.length() == 2 ? 0.34f : 0.15f);
                for (Control c : controls) c.invalidate();
                showMainPanel();
            }));
        }
        root.addView(button("Volver", v -> showMainPanel()));
        showPanel();
    }

    private void delete() {
        if (selected == null) { toast("Primero toca un botón"); return; }
        windows.removeView(selected);
        controls.remove(selected);
        selected = null;
    }

    private void resize(float factor) {
        if (selected == null) { toast("Primero toca un botón"); return; }
        selected.size = Math.max(0.08f, Math.min(0.6f, selected.size * factor));
        place(selected);
    }

    private void fade(float step) {
        alpha = Math.max(0.2f, Math.min(1f, alpha + step));
        for (Control c : controls) c.invalidate();
    }

    private void reset() {
        for (Control c : controls) windows.removeView(c);
        controls.clear();
        selected = null;
        prefs().edit().remove(profile).remove(profile + "_alpha").apply();
        load();
    }

    // ---------- Estado del mando ----------

    private void send() {
        if (pad == null) return;
        int buttons = 0, lx = 128, ly = 128, rx = 128, ry = 128, lt = 0, rt = 0;
        boolean up = false, down = false, left = false, right = false;
        for (Control c : controls) {
            if (c.type.equals("LS") && c.pressed) { lx = axis(c.kx); ly = axis(c.ky); }
            if (c.type.equals("RS") && c.pressed) { rx = axis(c.kx); ry = axis(c.ky); }
            if (!c.pressed) continue;
            switch (c.type) {
                case "A": buttons |= 1; break;
                case "B": buttons |= 1 << 1; break;
                case "X": buttons |= 1 << 3; break;
                case "Y": buttons |= 1 << 4; break;
                case "LB": buttons |= 1 << 6; break;
                case "RB": buttons |= 1 << 7; break;
                case "SELECT": buttons |= 1 << 10; break;
                case "START": buttons |= 1 << 11; break;
                case "L3": buttons |= 1 << 13; break;
                case "R3": buttons |= 1 << 14; break;
                case "LT": lt = 255; break;
                case "RT": rt = 255; break;
                case "UP": up = true; break;
                case "DOWN": down = true; break;
                case "LEFT": left = true; break;
                case "RIGHT": right = true; break;
                default: break;
            }
        }
        try {
            pad.report(buttons, lx, ly, rx, ry, lt, rt, hat(up, down, left, right));
        } catch (RemoteException ignored) { }
    }

    private static int axis(float v) { return Math.round(128 + v * 127); }

    /** 0 = arriba y sigue en sentido horario; 8 = suelto. */
    private static int hat(boolean up, boolean down, boolean left, boolean right) {
        if (up) return right ? 1 : left ? 7 : 0;
        if (down) return right ? 3 : left ? 5 : 4;
        if (right) return 2;
        return left ? 6 : 8;
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
    }

    private class Control extends View {
        final String type;
        float fx, fy, size;
        float kx = 0, ky = 0;
        boolean pressed = false;
        private float startX, startY, startFx, startFy;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Control(String type, float fx, float fy, float size) {
            super(OverlayService.this);
            this.type = type;
            this.fx = fx;
            this.fy = fy;
            this.size = size;
        }

        private boolean stick() { return type.equals("LS") || type.equals("RS"); }

        void release() { pressed = false; kx = 0; ky = 0; }

        private int color(int a, int r, int g, int b) { return Color.argb(Math.round(a * alpha), r, g, b); }

        @Override protected void onDraw(Canvas c) {
            float r = getWidth() / 2f;
            paint.setColor(editing && selected == this ? color(255, 255, 190, 0)
                    : stick() ? color(100, 255, 255, 255)
                    : pressed ? color(255, 80, 200, 120) : color(160, 255, 255, 255));
            c.drawCircle(r, r, r, paint);
            if (stick()) {
                paint.setColor(color(230, 255, 255, 255));
                c.drawCircle(r + kx * r * 0.6f, r + ky * r * 0.6f, r * 0.35f, paint);
            }
            paint.setColor(color(255, 0, 0, 0));
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(getWidth() / (type.length() > 2 ? 4.5f : 3f));
            c.drawText(type, r, r + paint.getTextSize() / 3f, paint);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (editing) drag(e); else play(e);
            invalidate();
            return true;
        }

        private void drag(MotionEvent e) {
            DisplayMetrics m = getResources().getDisplayMetrics();
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                selected = this;
                startX = e.getRawX();
                startY = e.getRawY();
                startFx = fx;
                startFy = fy;
                for (Control other : controls) other.invalidate();
            } else if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
                fx = Math.max(0, Math.min(0.95f, startFx + (e.getRawX() - startX) / m.widthPixels));
                fy = Math.max(0, Math.min(0.95f, startFy + (e.getRawY() - startY) / m.heightPixels));
                place(this);
            }
        }

        private void play(MotionEvent e) {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                release();
            } else if (stick()) {
                pressed = true;
                float r = getWidth() / 2f;
                kx = (e.getX() - r) / r;
                ky = (e.getY() - r) / r;
                float len = (float) Math.hypot(kx, ky);
                if (len > 1) { kx /= len; ky /= len; }
            } else if (a == MotionEvent.ACTION_DOWN) {
                pressed = true;
            } else {
                return;
            }
            send();
        }
    }

    @Override public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        for (Control c : controls) place(c);
    }

    private void clear() {
        closePanel();
        editing = false;
        selected = null;
        for (Control c : controls) windows.removeView(c);
        controls.clear();
        if (pencil != null) windows.removeView(pencil);
        pencil = null;
    }

    @Override public void onDestroy() {
        handler.removeCallbacks(watcher);
        clear();
        if (Shizuku.pingBinder()) Shizuku.unbindUserService(args, connection, true);
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
