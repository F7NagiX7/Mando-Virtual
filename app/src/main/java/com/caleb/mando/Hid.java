package com.caleb.mando;

import java.util.ArrayList;
import java.util.List;

/** Descriptores HID y códigos de teclas. */
final class Hid {
    /** Mando, reporte sin identificador (Shizuku). */
    static final int[] PAD = {
        5,1, 9,5, 161,1,
        5,9, 25,1, 41,16, 21,0, 37,1, 117,1, 149,16, 129,2,
        5,1, 9,48, 9,49, 9,50, 9,53, 21,0, 38,255,0, 117,8, 149,4, 129,2,
        5,2, 9,197, 9,196, 21,0, 38,255,0, 117,8, 149,2, 129,2,
        5,1, 9,57, 21,0, 37,7, 53,0, 70,59,1, 101,20, 117,4, 149,1, 129,66,
        117,4, 149,1, 129,1, 101,0, 69,0,
        192};
    /** Teclado (reporte 2) y ratón (reporte 3). */
    static final int[] KEYBOARD_MOUSE = {
        5,1, 9,6, 161,1, 133,2,
        5,7, 25,224, 41,231, 21,0, 37,1, 117,1, 149,8, 129,2,
        149,1, 117,8, 129,1,
        149,6, 117,8, 21,0, 37,101, 5,7, 25,0, 41,101, 129,0,
        192,
        5,1, 9,2, 161,1, 133,3, 9,1, 161,0,
        5,9, 25,1, 41,3, 21,0, 37,1, 149,3, 117,1, 129,2, 149,1, 117,5, 129,1,
        5,1, 9,48, 9,49, 9,56, 21,129, 37,127, 117,8, 149,3, 129,6,
        192, 192};

    /** Controles disponibles en modo teclado y ratón. */
    static final List<String> KEYS = new ArrayList<>();
    static {
        String[] first = {"LS", "CAMARA", "M_LEFT", "M_RIGHT", "M_MIDDLE", "K_SHIFT", "K_CTRL", "K_ALT",
                "K_SPACE", "K_TAB", "K_ESC", "K_ENTER"};
        for (String k : first) KEYS.add(k);
        for (char c = 'A'; c <= 'Z'; c++) KEYS.add("K_" + c);
        for (char c = '0'; c <= '9'; c++) KEYS.add("K_" + c);
    }

    static int modifier(String type) {
        switch (type) {
            case "K_CTRL": return 1;
            case "K_SHIFT": return 2;
            case "K_ALT": return 4;
            default: return 0;
        }
    }

    static int mouseButton(String type) {
        switch (type) {
            case "M_LEFT": return 1;
            case "M_RIGHT": return 2;
            case "M_MIDDLE": return 4;
            default: return 0;
        }
    }

    static int key(String type) {
        switch (type) {
            case "K_ENTER": return 40;
            case "K_ESC": return 41;
            case "K_TAB": return 43;
            case "K_SPACE": return 44;
            default: break;
        }
        if (!type.startsWith("K_") || type.length() != 3) return 0;
        char c = type.charAt(2);
        if (c >= 'A' && c <= 'Z') return 4 + c - 'A';
        if (c >= '1' && c <= '9') return 30 + c - '1';
        return c == '0' ? 39 : 0;
    }

    static String name(String type) {
        if (type.equals("M_LEFT")) return "CLIC I";
        if (type.equals("M_RIGHT")) return "CLIC D";
        if (type.equals("M_MIDDLE")) return "RUEDA";
        return type.startsWith("K_") ? type.substring(2) : type;
    }
}
