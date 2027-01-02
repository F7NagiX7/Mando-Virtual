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
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.view.Surface;
import android.widget.EditText;
import java.util.Arrays;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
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
    private static final int[] COLORS = {0xFFFFFF, 0xFF5252, 0x448AFF, 0x69F0AE, 0xFFD740, 0xE040FB, 0x202020};
    private static final String[] SHAPES = {"círculo", "cuadrado", "ancho"};
    private static final String[] GYRO = {"apagado", "bajo", "medio", "alto"};

    private WindowManager windows;
    private final List<Control> controls = new ArrayList<>();
    private Control selected;
    private View pencil;
    private LinearLayout panel;
    private boolean editing = false;
    private String profile = "android";
    private String name = Layouts.MAIN;
    private int gyro = 0;
    private boolean kbm = false;
    private int mouseButtons = 0;
    private float restX = 0, restY = 0;
    private byte[] lastKeys = new byte[8];
    private float gyroX = 0, gyroY = 0;
    private SensorManager sensors;
    private final SensorEventListener aim = new SensorEventListener() {
        @Override public void onSensorChanged(SensorEvent e) { aim(e.values[0], e.values[1]); }
        @Override public void onAccuracyChanged(Sensor sensor, int accuracy) { }
    };
    private IPadService pad;
    private BtPad bt;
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
            openPad();
        }
        @Override public void onServiceDisconnected(ComponentName name) { pad = null; }
    };

    private void openPad() {
        if (pad == null) return;
        try {
            if (!pad.open(kbm)) toast("No se pudo crear el mando");
            else toast(kbm ? "Teclado y ratón conectados" : "Mando conectado");
        } catch (RemoteException e) {
            toast("Error: " + e.getMessage());
        }
    }

    @Override public void onCreate() {
        super.onCreate();
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("pad", "Mando", NotificationManager.IMPORTANCE_LOW));
        startForeground(1, new Notification.Builder(this, "pad").setContentTitle("Mando activo")
                .setSmallIcon(android.R.drawable.ic_media_play).build());
        windows = getSystemService(WindowManager.class);
        sensors = getSystemService(SensorManager.class);
        args = new Shizuku.UserServiceArgs(new ComponentName(getPackageName(), PadService.class.getName()))
                .daemon(false).processNameSuffix("pad").version(3);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && intent.getStringExtra("profile") != null) profile = intent.getStringExtra("profile");
        clear();
        if ("laptop".equals(profile)) {
            if (bt == null) {
                bt = new BtPad(this);
                bt.open();
            }
        } else {
            if (bt != null) { bt.close(); bt = null; }
            if (pad == null) Shizuku.bindUserService(args, connection);
        }
        load();
        showPencil();
        allowed = new HashSet<>(getSharedPreferences("apps", MODE_PRIVATE)
                .getStringSet(profile, new HashSet<>()));
        if ("laptop".equals(profile)) allowed.clear();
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
        updateSensor();
    }

    // ---------- Guardar y cargar ----------

    private void load() {
        name = Layouts.current(this, profile);
        show(Layouts.load(this, profile));
    }

    private void show(JSONObject layout) {
        gyro = Math.max(0, Math.min(3, layout.optInt("gyro", 0)));
        boolean mode = layout.optBoolean("kbm");
        if (mode != kbm) {
            kbm = mode;
            openPad();
        }
        JSONArray list = layout.optJSONArray("controls");
        // Las zonas de cámara van primero para que queden debajo de los botones
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; list != null && i < list.length(); i++) {
                JSONObject o = list.optJSONObject(i);
                if (o != null && Layouts.known(o.optString("type"))
                        && o.optString("type").equals("CAMARA") == (pass == 0)) add(o);
            }
        }
        updateSensor();
    }

    private void save() {
        try {
            JSONArray list = new JSONArray();
            for (Control c : controls) list.put(c.toJson());
            Layouts.save(this, profile, name, new JSONObject().put("gyro", gyro).put("kbm", kbm).put("controls", list));
        } catch (JSONException e) {
            toast("No se pudo guardar");
        }
    }

    // ---------- Giroscopio (apunta con el joystick derecho) ----------

    private void updateSensor() {
        sensors.unregisterListener(aim);
        gyroX = 0;
        gyroY = 0;
        Sensor sensor = sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE);
        if (gyro > 0 && visible && !editing && sensor != null) {
            sensors.registerListener(aim, sensor, SensorManager.SENSOR_DELAY_GAME);
        }
    }

    private void aim(float deviceX, float deviceY) {
        int rotation = windows.getDefaultDisplay().getRotation();
        float sign = rotation == Surface.ROTATION_270 ? -1 : 1;
        if (kbm) {
            if (Math.abs(deviceX) + Math.abs(deviceY) > 0.05f) {
                move(-deviceX * sign * gyro * 8, deviceY * sign * gyro * 8);
            }
            return;
        }
        float x = stickFromRate(-deviceX * sign), y = stickFromRate(deviceY * sign);
        if (x == gyroX && y == gyroY) return;
        gyroX = x;
        gyroY = y;
        send();
    }

    /** Salta la zona muerta del juego y limita a 1. */
    private float stickFromRate(float rate) {
        if (Math.abs(rate) < 0.05f) return 0;
        float v = Math.signum(rate) * (0.12f + Math.abs(rate) * gyro * 0.25f);
        return Math.max(-1, Math.min(1, v));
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
        int wide = c.shape == 2 ? px * 18 / 10 : px;
        WindowManager.LayoutParams p = (WindowManager.LayoutParams) c.getLayoutParams();
        p.width = wide;
        p.height = px;
        p.x = Math.round(c.fx * m.widthPixels);
        p.y = Math.round(c.fy * m.heightPixels);
        windows.updateViewLayout(c, p);
    }

    private Control add(JSONObject o) {
        Control c = new Control(o);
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
        updateSensor();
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
        first.addView(button("Editar botón", v -> showEditPanel()));
        first.addView(button("Duplicar", v -> duplicate()));
        first.addView(button("Borrar", v -> delete()));
        LinearLayout second = row(root);
        second.addView(button("Giroscopio: " + GYRO[gyro], v -> {
            gyro = (gyro + 1) % GYRO.length;
            if (sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE) == null) toast("Este teléfono no tiene giroscopio");
            showMainPanel();
        }));
        second.addView(button(kbm ? "Modo: teclado y ratón" : "Modo: mando", v -> {
            for (Control c : controls) c.release();
            send();
            kbm = !kbm;
            openPad();
            showMainPanel();
        }));
        second.addView(button("Estilo móvil", v -> {
            for (Control c : controls) windows.removeView(c);
            controls.clear();
            selected = null;
            show(Layouts.mobile());
            showMainPanel();
        }));
        second.addView(button("Restablecer", v -> reset()));
        second.addView(button("Guardar", v -> toggleEdit()));
        showPanel();
    }

    private void showAddPanel() {
        LinearLayout root = newPanel();
        LinearLayout current = null;
        List<String> types = kbm ? Hid.KEYS : Layouts.TYPES;
        for (int i = 0; i < types.size(); i++) {
            if (i % (kbm ? 10 : 7) == 0) current = row(root);
            String type = types.get(i);
            Button option = button(Hid.name(type), v -> {
                try {
                    boolean camera = type.equals("CAMARA");
                    selected = add(new JSONObject().put("type", type).put("x", 0.42).put("y", 0.12)
                            .put("size", camera ? 0.6 : type.equals("LS") || type.equals("RS") ? 0.34 : 0.15)
                            .put("shape", camera ? 2 : 0));
                    if (camera) raiseButtons();
                } catch (JSONException ignored) { }
                for (Control c : controls) c.invalidate();
                showMainPanel();
            });
            option.setMinWidth(0);
            option.setMinimumWidth(0);
            current.addView(option, new LinearLayout.LayoutParams(kbm ? 130 : 180,
                    LinearLayout.LayoutParams.WRAP_CONTENT));
        }
        root.addView(button("Volver", v -> showMainPanel()));
        showPanel();
    }

    private void showEditPanel() {
        Control c = selected;
        if (c == null) { toast("Primero toca un botón"); return; }
        LinearLayout root = newPanel();
        LinearLayout first = row(root);
        first.addView(button("Más grande", v -> resize(c, 1.1f)));
        first.addView(button("Más chico", v -> resize(c, 0.9f)));
        first.addView(button("Más visible", v -> fade(c, 0.1f)));
        first.addView(button("Más transparente", v -> fade(c, -0.1f)));
        LinearLayout second = row(root);
        second.addView(button("Forma: " + SHAPES[c.shape], v -> {
            c.shape = (c.shape + 1) % SHAPES.length;
            place(c);
            showEditPanel();
        }));
        second.addView(button("Color", v -> {
            int i = 0;
            while (i < COLORS.length && COLORS[i] != c.color) i++;
            c.color = COLORS[(i + 1) % COLORS.length];
            c.invalidate();
        }));
        second.addView(button("Icono: " + (c.icon.isEmpty() ? "ninguno" : c.icon), v -> {
            int i = Arrays.asList(Icons.NAMES).indexOf(c.icon);
            c.icon = Icons.NAMES[(i + 1) % Icons.NAMES.length];
            c.invalidate();
            showEditPanel();
        }));
        second.addView(button("Texto", v -> showTextPanel(c)));
        LinearLayout third = row(root);
        if (c.stick() || c.camera()) {
            third.addView(button(String.format(Locale.US, "Sensibilidad: %.1f", c.sens), v -> {
                c.sens = c.sens >= 2f ? 0.6f : c.sens + 0.2f;
                showEditPanel();
            }));
        } else {
            if (!c.camera()) {
                third.addView(button(c.aim ? "Apunta al arrastrar: sí" : "Apunta al arrastrar: no", v -> {
                    c.aim = !c.aim;
                    showEditPanel();
                }));
            }
            third.addView(button(c.toggle ? "Modo: fijo (toca y queda)" : "Modo: mantener", v -> {
                c.toggle = !c.toggle;
                showEditPanel();
            }));
        }
        third.addView(button("Volver", v -> showMainPanel()));
        showPanel();
    }

    /** Esta ventana sí toma el foco, para poder escribir. */
    private void showTextPanel(Control c) {
        LinearLayout root = newPanel();
        EditText input = new EditText(this);
        input.setText(c.label);
        input.setHint(Hid.name(c.type));
        input.setTextColor(Color.WHITE);
        input.setSingleLine();
        input.setMinWidth(500);
        root.addView(input);
        root.addView(button("Listo", v -> {
            String text = input.getText().toString().trim();
            c.label = text.length() > 10 ? text.substring(0, 10) : text;
            c.invalidate();
            showEditPanel();
        }));
        WindowManager.LayoutParams p = params(WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT);
        p.flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL;
        p.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        windows.addView(panel, p);
    }

    private void raiseButtons() {
        for (Control c : controls) {
            if (c.camera()) continue;
            WindowManager.LayoutParams p = (WindowManager.LayoutParams) c.getLayoutParams();
            windows.removeViewImmediate(c);
            windows.addView(c, p);
        }
    }

    private void duplicate() {
        if (selected == null) { toast("Primero toca un botón"); return; }
        try {
            JSONObject o = selected.toJson();
            o.put("x", Math.min(0.9, selected.fx + 0.08));
            selected = add(o);
        } catch (JSONException ignored) { }
        for (Control c : controls) c.invalidate();
    }

    private void delete() {
        if (selected == null) { toast("Primero toca un botón"); return; }
        windows.removeView(selected);
        controls.remove(selected);
        selected = null;
    }

    private void resize(Control c, float factor) {
        c.size = Math.max(0.08f, Math.min(c.camera() ? 1f : 0.6f, c.size * factor));
        place(c);
    }

    private void fade(Control c, float step) {
        c.alpha = Math.max(0.15f, Math.min(1f, c.alpha + step));
        c.invalidate();
    }

    private void reset() {
        for (Control c : controls) windows.removeView(c);
        controls.clear();
        selected = null;
        show(Layouts.defaults(this, profile));
        showMainPanel();
    }

    // ---------- Estado del mando ----------

    private void output(int id, byte[] data) {
        if (bt != null) {
            bt.write(id, data);
            return;
        }
        if (pad == null) return;
        byte[] report = data;
        if (id != 1) {
            report = new byte[data.length + 1];
            report[0] = (byte) id;
            System.arraycopy(data, 0, report, 1, data.length);
        }
        try { pad.write(report); } catch (RemoteException ignored) { }
    }

    /** Movimiento relativo del ratón; guarda las fracciones para no perder precisión. */
    private void move(float dx, float dy) {
        restX += dx;
        restY += dy;
        int x = Math.max(-127, Math.min(127, (int) restX));
        int y = Math.max(-127, Math.min(127, (int) restY));
        if (x == 0 && y == 0) return;
        restX = Math.max(-1, Math.min(1, restX - x));
        restY = Math.max(-1, Math.min(1, restY - y));
        output(3, new byte[] {(byte) mouseButtons, (byte) x, (byte) y, 0});
    }

    private void sendKeyboard() {
        byte[] keys = new byte[8];
        int next = 2, mouse = 0;
        for (Control c : controls) {
            if (!c.pressed) continue;
            List<Integer> codes = new ArrayList<>();
            if (c.type.equals("LS")) {
                if (c.ky < -0.35f) codes.add(Hid.key("K_W"));
                if (c.ky > 0.35f) codes.add(Hid.key("K_S"));
                if (c.kx < -0.35f) codes.add(Hid.key("K_A"));
                if (c.kx > 0.35f) codes.add(Hid.key("K_D"));
            } else if (Hid.key(c.type) != 0) {
                codes.add(Hid.key(c.type));
            }
            keys[0] |= Hid.modifier(c.type);
            mouse |= Hid.mouseButton(c.type);
            for (int code : codes) if (next < 8) keys[next++] = (byte) code;
        }
        if (!Arrays.equals(keys, lastKeys)) {
            lastKeys = keys;
            output(2, keys);
        }
        if (mouse != mouseButtons) {
            mouseButtons = mouse;
            output(3, new byte[] {(byte) mouse, 0, 0, 0});
        }
    }

    private void send() {
        if (kbm) {
            sendKeyboard();
            return;
        }
        int buttons = 0, lx = 128, ly = 128, rx = 128, ry = 128, lt = 0, rt = 0;
        float sx = gyroX, sy = gyroY;
        boolean up = false, down = false, left = false, right = false;
        for (Control c : controls) {
            if (c.type.equals("LS") && c.pressed) { lx = axis(c.kx * c.sens); ly = axis(c.ky * c.sens); }
            if (c.type.equals("RS") && c.pressed) { sx += c.kx * c.sens; sy += c.ky * c.sens; }
            if (!c.pressed) continue;
            sx += c.ax;
            sy += c.ay;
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
        rx = axis(sx);
        ry = axis(sy);
        int d = hat(up, down, left, right);
        output(1, new byte[] {(byte) buttons, (byte) (buttons >> 8), (byte) lx, (byte) ly,
                (byte) rx, (byte) ry, (byte) lt, (byte) rt, (byte) d});
    }

    private static int axis(float v) { return Math.round(128 + Math.max(-1, Math.min(1, v)) * 127); }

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
        float fx, fy, size, alpha, sens;
        int shape, color;
        String icon, label;
        boolean toggle, aim;
        float ax = 0, ay = 0;
        private float lastX, lastY;
        private long lastTime;
        private final Runnable still = () -> { ax = 0; ay = 0; send(); };
        float kx = 0, ky = 0;
        boolean pressed = false;
        private float startX, startY, startFx, startFy;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Control(JSONObject o) {
            super(OverlayService.this);
            type = o.optString("type");
            fx = clamp(o.optDouble("x", 0.4), 0, 0.95);
            fy = clamp(o.optDouble("y", 0.4), 0, 0.95);
            size = clamp(o.optDouble("size", 0.15), 0.08, type.equals("CAMARA") ? 1 : 0.6);
            alpha = clamp(o.optDouble("alpha", 0.7), 0.15, 1);
            sens = clamp(o.optDouble("sens", 1), 0.4, 2);
            shape = Math.max(0, Math.min(2, o.optInt("shape", 0)));
            color = o.optInt("color", 0xFFFFFF) & 0xFFFFFF;
            icon = o.optString("icon", "");
            label = o.optString("label", "");
            toggle = o.optBoolean("toggle", false);
            aim = o.optBoolean("aim", false);
        }

        private float clamp(double v, double min, double max) {
            return (float) (Double.isNaN(v) ? min : Math.max(min, Math.min(max, v)));
        }

        JSONObject toJson() throws JSONException {
            return new JSONObject().put("type", type).put("x", fx).put("y", fy).put("size", size)
                    .put("alpha", alpha).put("sens", sens).put("shape", shape).put("color", color)
                    .put("icon", icon).put("label", label).put("toggle", toggle).put("aim", aim);
        }

        boolean camera() { return type.equals("CAMARA"); }

        /** Convierte la velocidad del dedo en movimiento del joystick derecho. */
        private void look(MotionEvent e) {
            float x = e.getRawX(), y = e.getRawY();
            long time = e.getEventTime();
            if (kbm && e.getActionMasked() == MotionEvent.ACTION_MOVE) {
                move((x - lastX) * sens, (y - lastY) * sens);
            } else if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
                float full = getResources().getDisplayMetrics().density * Math.max(4, time - lastTime);
                ax = push((x - lastX) / full * sens);
                ay = push((y - lastY) / full * sens);
                handler.removeCallbacks(still);
                handler.postDelayed(still, 50);
            }
            lastX = x;
            lastY = y;
            lastTime = time;
        }

        private float push(float v) {
            if (Math.abs(v) < 0.02f) return 0;
            return Math.max(-1, Math.min(1, v + Math.signum(v) * 0.12f));
        }

        boolean stick() { return type.equals("LS") || type.equals("RS"); }

        void release() {
            handler.removeCallbacks(still);
            pressed = false;
            kx = 0;
            ky = 0;
            ax = 0;
            ay = 0;
        }

        private int tint(int a, int rgb) { return (Math.round(a * alpha) << 24) | rgb; }

        private void body(Canvas c) {
            if (shape == 0) c.drawOval(0, 0, getWidth(), getHeight(), paint);
            else c.drawRoundRect(0, 0, getWidth(), getHeight(), getHeight() / 5f, getHeight() / 5f, paint);
        }

        @Override protected void onDraw(Canvas c) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            paint.setColor(editing && selected == this ? tint(255, 0xFFBE00)
                    : camera() ? tint(editing ? 90 : 25, color)
                    : stick() ? tint(100, color)
                    : pressed ? tint(255, 0x50C878) : tint(170, color));
            body(c);
            if (stick()) {
                paint.setColor(tint(230, color));
                c.drawCircle(cx + kx * cx * 0.6f, cy + ky * cy * 0.6f, cy * 0.35f, paint);
            }
            paint.setColor(tint(255, color == 0x202020 ? 0xFFFFFF : 0x000000));
            if (!icon.isEmpty()) {
                Icons.draw(c, icon, cx, cy, cy * 0.6f, paint);
                return;
            }
            if (camera() && !editing) return;
            String text = label.isEmpty() ? Hid.name(type) : label;
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(getHeight() / (text.length() > 2 ? 4.5f : 3f));
            c.drawText(text, cx, cy + paint.getTextSize() / 3f, paint);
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
            if (camera()) {
                if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                    release();
                } else {
                    pressed = true;
                    look(e);
                }
                send();
                return;
            }
            if (aim && !stick()) look(e);
            if (toggle && !stick()) {
                if (a == MotionEvent.ACTION_MOVE && aim) send();
                if (a == MotionEvent.ACTION_UP) { ax = 0; ay = 0; send(); }
                if (a != MotionEvent.ACTION_DOWN) return;
                pressed = !pressed;
                send();
                return;
            }
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                release();
            } else if (stick()) {
                pressed = true;
                float cx = getWidth() / 2f, cy = getHeight() / 2f;
                kx = (e.getX() - cx) / cx;
                ky = (e.getY() - cy) / cy;
                float len = (float) Math.hypot(kx, ky);
                if (len > 1) { kx /= len; ky /= len; }
            } else if (a == MotionEvent.ACTION_DOWN) {
                pressed = true;
            } else if (!aim) {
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
        sensors.unregisterListener(aim);
        clear();
        if (bt != null) bt.close();
        else if (Shizuku.pingBinder()) Shizuku.unbindUserService(args, connection, true);
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
