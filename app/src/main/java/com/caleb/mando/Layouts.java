package com.caleb.mando;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Perfiles guardados. Cada apartado (gfn, android) tiene varios, en JSON. */
final class Layouts {
    static final List<String> TYPES = Collections.unmodifiableList(Arrays.asList(
            "LS", "RS", "A", "B", "X", "Y", "LB", "RB", "LT", "RT",
            "L3", "R3", "SELECT", "START", "UP", "DOWN", "LEFT", "RIGHT", "CAMARA"));
    static final String MAIN = "Principal";

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("layouts", Context.MODE_PRIVATE);
    }

    static String current(Context c, String section) {
        return prefs(c).getString(section + ":current", MAIN);
    }

    static void select(Context c, String section, String name) {
        prefs(c).edit().putString(section + ":current", name).apply();
    }

    static List<String> names(Context c, String section) {
        List<String> names = new ArrayList<>();
        names.add(MAIN);
        String start = section + "/";
        for (String key : prefs(c).getAll().keySet()) {
            if (key.startsWith(start) && !key.equals(start + MAIN)) names.add(key.substring(start.length()));
        }
        return names;
    }

    static JSONObject load(Context c, String section) {
        String saved = prefs(c).getString(section + "/" + current(c, section), null);
        try {
            return saved != null ? new JSONObject(saved) : defaults(c, section);
        } catch (JSONException e) {
            return defaults(c, section);
        }
    }

    static void save(Context c, String section, String name, JSONObject layout) {
        prefs(c).edit().putString(section + "/" + name, layout.toString()).apply();
    }

    static void delete(Context c, String section, String name) {
        prefs(c).edit().remove(section + "/" + name).apply();
        select(c, section, MAIN);
    }

    /** Diseño inicial. Conserva el que se guardó con la versión anterior. */
    static JSONObject defaults(Context c, String section) {
        String old = current(c, section).equals(MAIN) ? prefs(c).getString(section, null) : null;
        if (old == null) {
            old = "LS,0.05,0.52,0.38;RS,0.62,0.55,0.34;A,0.86,0.62,0.15;B,0.92,0.45,0.15;X,0.80,0.45,0.15;"
                    + "Y,0.86,0.28,0.15;LT,0.05,0.08,0.15;RT,0.86,0.06,0.15;START,0.55,0.04,0.12";
        }
        try {
            JSONArray controls = new JSONArray();
            for (String item : old.split(";")) {
                String[] f = item.split(",");
                if (f.length != 4) continue;
                controls.put(new JSONObject().put("type", f[0]).put("x", Double.parseDouble(f[1]))
                        .put("y", Double.parseDouble(f[2])).put("size", Double.parseDouble(f[3])));
            }
            return new JSONObject().put("gyro", 0).put("controls", controls);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Distribución parecida a un shooter móvil, con los botones de un mando. */
    static JSONObject mobile() {
        String[] items = {
            "CAMARA,0.40,0.10,0.75,,", "LS,0.05,0.55,0.38,,", "RT,0.80,0.52,0.20,disparo,aim",
            "RT,0.04,0.28,0.14,disparo,", "LT,0.88,0.30,0.14,mira,aim", "A,0.90,0.62,0.13,saltar,",
            "B,0.84,0.80,0.13,agacharse,", "X,0.70,0.78,0.12,recargar,", "Y,0.58,0.80,0.12,arma,",
            "RB,0.72,0.34,0.11,granada,", "LB,0.62,0.34,0.11,chaleco,", "L3,0.14,0.34,0.12,correr,",
            "R3,0.80,0.12,0.11,golpe,", "UP,0.30,0.06,0.10,,", "START,0.92,0.04,0.09,,",
            "SELECT,0.18,0.04,0.09,,"};
        try {
            JSONArray controls = new JSONArray();
            for (String item : items) {
                String[] f = item.split(",", -1);
                controls.put(new JSONObject().put("type", f[0]).put("x", Double.parseDouble(f[1]))
                        .put("y", Double.parseDouble(f[2])).put("size", Double.parseDouble(f[3]))
                        .put("icon", f[4]).put("aim", f[5].equals("aim"))
                        .put("shape", f[0].equals("CAMARA") ? 2 : 0));
            }
            return new JSONObject().put("gyro", 0).put("controls", controls);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    static boolean known(String type) { return TYPES.contains(type) || Hid.KEYS.contains(type); }

    /** Convierte diseños de teclado y ratón con "buttons", "freeX" y "freeY" (rejilla de 120 x 54). */
    private static JSONObject fromKeyboardFile(JSONObject in) throws JSONException {
        JSONArray list = in.getJSONArray("buttons");
        JSONArray out = new JSONArray().put(new JSONObject().put("type", "CAMARA").put("x", 0.38)
                .put("y", 0.08).put("size", 0.78).put("shape", 2));
        for (int i = 0; i < list.length() && out.length() < 60; i++) {
            JSONObject b = list.getJSONObject(i);
            String id = b.optString("id").split("_")[0];
            String type;
            if (id.equals("leftJoystick")) type = "LS";
            else if (id.equals("btnMouseLMB")) type = "M_LEFT";
            else if (id.equals("btnMouseRMB")) type = "M_RIGHT";
            else if (id.startsWith("kb")) {
                String key = id.substring(2).toUpperCase(java.util.Locale.US);
                type = "K_" + (key.equals("LSHIFT") ? "SHIFT" : key.equals("LCTRL") ? "CTRL" : key);
            } else continue;
            if (!Hid.KEYS.contains(type) || !b.optBoolean("visible", true)) continue;
            out.put(new JSONObject().put("type", type).put("x", b.optDouble("freeX", 40) / 100)
                    .put("y", b.optDouble("freeY", 40) / 100).put("size", b.optDouble("width", 8) / 54)
                    .put("aim", type.startsWith("M_")));
        }
        if (out.length() == 1) throw new JSONException("sin controles válidos");
        return new JSONObject().put("gyro", 0).put("kbm", true).put("controls", out);
    }

    /** Revisa un archivo importado y descarta lo que no se reconoce. */
    static JSONObject check(String text) throws JSONException {
        JSONObject in = new JSONObject(text);
        if (in.has("buttons")) return fromKeyboardFile(in);
        JSONArray list = in.getJSONArray("controls");
        JSONArray good = new JSONArray();
        for (int i = 0; i < list.length() && good.length() < 60; i++) {
            JSONObject o = list.getJSONObject(i);
            if (known(o.optString("type"))) good.put(o);
        }
        if (good.length() == 0) throw new JSONException("sin controles válidos");
        return new JSONObject().put("gyro", in.optInt("gyro", 0)).put("kbm", in.optBoolean("kbm"))
                .put("controls", good);
    }
}
