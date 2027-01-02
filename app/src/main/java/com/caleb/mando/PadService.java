package com.caleb.mando;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/** Corre como "shell" gracias a Shizuku y crea un mando HID con el comando hid de Android. */
public class PadService extends IPadService.Stub {
    private Process hid;
    private OutputStream out;
    private boolean keyboardMode;

    @Override public synchronized boolean open(boolean keyboard) {
        if (hid != null && hid.isAlive() && keyboardMode == keyboard) return true;
        if (hid != null) hid.destroy();
        keyboardMode = keyboard;
        try {
            hid = new ProcessBuilder("hid", "-").redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.to(new java.io.File("/dev/null"))).start();
            out = hid.getOutputStream();
            StringBuilder descriptor = new StringBuilder();
            for (int b : keyboard ? Hid.KEYBOARD_MOUSE : Hid.PAD) {
                if (descriptor.length() > 0) descriptor.append(',');
                descriptor.append(b);
            }
            send("{\"id\":1,\"command\":\"register\",\"name\":\"Mando Virtual\",\"vid\":4660,\"pid\":"
                    + (keyboard ? 22137 : 22136) + ",\"bus\":\"usb\",\"descriptor\":[" + descriptor + "]}");
            send("{\"id\":1,\"command\":\"delay\",\"duration\":500}");
            Thread.sleep(300);
            return hid.isAlive();
        } catch (IOException | InterruptedException e) {
            return false;
        }
    }

    @Override public synchronized void write(byte[] data) {
        if (out == null) return;
        StringBuilder report = new StringBuilder();
        for (byte b : data) {
            if (report.length() > 0) report.append(',');
            report.append(b & 255);
        }
        try {
            send("{\"id\":1,\"command\":\"report\",\"report\":[" + report + "]}");
        } catch (IOException e) {
            out = null;
        }
    }

    private void send(String json) throws IOException {
        out.write((json + "\n").getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    @Override public void destroy() {
        if (hid != null) hid.destroy();
        System.exit(0);
    }
}
