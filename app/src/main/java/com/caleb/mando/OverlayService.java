package com.caleb.mando;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.os.IBinder;
import android.os.RemoteException;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;
import rikka.shizuku.Shizuku;

public class OverlayService extends Service {
    private static final int BUTTON_A = 1;
    private static final int BUTTON_START = 1 << 11;
    private WindowManager windows;
    private final List<View> views = new ArrayList<>();
    private IPadService pad;
    private int buttons = 0, x = 128, y = 128;
    private Shizuku.UserServiceArgs args;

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
                .daemon(false).processNameSuffix("pad").version(1);
        Shizuku.bindUserService(args, connection);
        add(new Stick(), 360, Gravity.BOTTOM | Gravity.START, 80, 60);
        add(new Key("A", BUTTON_A), 180, Gravity.BOTTOM | Gravity.END, 120, 120);
        add(new Key("START", BUTTON_START), 140, Gravity.TOP | Gravity.END, 80, 40);
    }

    private void add(View view, int size, int gravity, int dx, int dy) {
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(size, size,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        p.gravity = gravity;
        p.x = dx;
        p.y = dy;
        windows.addView(view, p);
        views.add(view);
    }

    private void send() {
        if (pad == null) return;
        try { pad.report(buttons, x, y); } catch (RemoteException ignored) { }
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
    }

    private class Key extends View {
        private final String label;
        private final int mask;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        Key(String label, int mask) { super(OverlayService.this); this.label = label; this.mask = mask; }
        @Override protected void onDraw(Canvas c) {
            float r = getWidth() / 2f;
            paint.setColor((buttons & mask) != 0 ? Color.argb(200, 80, 200, 120) : Color.argb(110, 255, 255, 255));
            c.drawCircle(r, r, r, paint);
            paint.setColor(Color.BLACK);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(getWidth() / 4f);
            c.drawText(label, r, r + getWidth() / 12f, paint);
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) buttons |= mask;
            else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) buttons &= ~mask;
            else return true;
            send();
            invalidate();
            return true;
        }
    }

    private class Stick extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float kx = 0, ky = 0;
        Stick() { super(OverlayService.this); }
        @Override protected void onDraw(Canvas c) {
            float r = getWidth() / 2f;
            paint.setColor(Color.argb(70, 255, 255, 255));
            c.drawCircle(r, r, r, paint);
            paint.setColor(Color.argb(170, 255, 255, 255));
            c.drawCircle(r + kx * r * 0.6f, r + ky * r * 0.6f, r * 0.35f, paint);
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                kx = 0;
                ky = 0;
            } else {
                float r = getWidth() / 2f;
                kx = (e.getX() - r) / r;
                ky = (e.getY() - r) / r;
                float len = (float) Math.hypot(kx, ky);
                if (len > 1) { kx /= len; ky /= len; }
            }
            x = Math.round(128 + kx * 127);
            y = Math.round(128 + ky * 127);
            send();
            invalidate();
            return true;
        }
    }

    @Override public void onDestroy() {
        for (View v : views) windows.removeView(v);
        if (Shizuku.pingBinder()) Shizuku.unbindUserService(args, connection, true);
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
