package com.caleb.mando;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

/** Iconos propios dibujados con líneas, en un cuadro de -1 a 1. */
final class Icons {
    static final String[] NAMES = {"", "disparo", "mira", "saltar", "agacharse", "recargar",
            "arma", "granada", "chaleco", "correr", "golpe"};

    static void draw(Canvas c, String name, float cx, float cy, float s, Paint p) {
        c.save();
        c.translate(cx, cy);
        c.scale(s, s);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(0.14f);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        Path path = new Path();
        switch (name) {
            case "disparo":
                line(path, -0.3f, 0.8f, -0.3f, -0.2f, 0f, -0.8f, 0.3f, -0.2f, 0.3f, 0.8f, -0.3f, 0.8f);
                line(path, -0.3f, 0.45f, 0.3f, 0.45f);
                break;
            case "mira":
                c.drawCircle(0, 0, 0.6f, p);
                line(path, 0, -0.95f, 0, -0.3f);
                line(path, 0, 0.3f, 0, 0.95f);
                line(path, -0.95f, 0, -0.3f, 0);
                line(path, 0.3f, 0, 0.95f, 0);
                break;
            case "saltar":
                line(path, -0.6f, 0.1f, 0, -0.5f, 0.6f, 0.1f);
                line(path, -0.6f, 0.65f, 0, 0.05f, 0.6f, 0.65f);
                break;
            case "agacharse":
                line(path, -0.6f, -0.5f, 0, 0.1f, 0.6f, -0.5f);
                line(path, -0.6f, 0.6f, 0.6f, 0.6f);
                break;
            case "recargar":
                c.drawArc(-0.65f, -0.65f, 0.65f, 0.65f, -30, 290, false, p);
                line(path, 0.2f, -0.35f, 0.6f, -0.3f, 0.7f, -0.75f);
                break;
            case "arma":
                line(path, -0.7f, -0.35f, 0.6f, -0.35f, 0.25f, -0.7f);
                line(path, 0.7f, 0.35f, -0.6f, 0.35f, -0.25f, 0.7f);
                break;
            case "granada":
                c.drawCircle(0, 0.2f, 0.55f, p);
                line(path, -0.2f, -0.35f, -0.2f, -0.65f, 0.2f, -0.65f, 0.2f, -0.35f);
                line(path, 0.2f, -0.65f, 0.6f, -0.5f, 0.65f, -0.15f);
                break;
            case "chaleco":
                line(path, -0.65f, -0.7f, -0.25f, -0.7f, 0, -0.35f, 0.25f, -0.7f, 0.65f, -0.7f,
                        0.65f, 0.75f, -0.65f, 0.75f, -0.65f, -0.7f);
                break;
            case "correr":
                c.drawCircle(0.25f, -0.7f, 0.15f, p);
                line(path, 0.15f, -0.4f, -0.1f, 0.15f, 0.35f, 0.45f, 0.25f, 0.85f);
                line(path, -0.1f, 0.15f, -0.35f, 0.55f, -0.75f, 0.6f);
                line(path, -0.5f, -0.15f, -0.15f, -0.4f, 0.15f, -0.4f, 0.4f, -0.1f, 0.7f, -0.1f);
                break;
            case "golpe":
                line(path, -0.6f, 0.6f, 0.45f, -0.45f, 0.75f, -0.75f, 0.65f, -0.25f, -0.4f, 0.8f);
                line(path, -0.65f, 0.25f, -0.05f, 0.85f);
                break;
            default:
                break;
        }
        c.drawPath(path, p);
        p.setStyle(Paint.Style.FILL);
        c.restore();
    }

    private static void line(Path path, float... v) {
        path.moveTo(v[0], v[1]);
        for (int i = 2; i < v.length; i += 2) path.lineTo(v[i], v[i + 1]);
    }
}
