package com.caleb.mando;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/** Corre como "shell" gracias a Shizuku y crea un mando HID con el comando hid de Android. */
public class PadService extends IPadService.Stub {
    private Process hid;
    private OutputStream out;
    private static final String DESCRIPTOR =
        "5,1,9,5,161,1,5,9,25,1,41,16,21,0,37,1,117,1,149,16,129,2," +
        "5,1,9,48,9,49,9,50,9,53,21,0,38,255,0,117,8,149,4,129,2," +
        "5,2,9,197,9,196,21,0,38,255,0,117,8,149,2,129,2," +
        "5,1,9,57,21,0,37,7,53,0,70,59,1,101,20,117,4,149,1,129,66,117,4,149,1,129,1,101,0,69,0,192";

    @Override public synchronized boolean open() {
        if (hid != null && hid.isAlive()) return true;
        try {
            hid = new ProcessBuilder("hid", "-").redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.to(new java.io.File("/dev/null"))).start();
            out = hid.getOutputStream();
            send("{\"id\":1,\"command\":\"register\",\"name\":\"Mando Virtual\",\"vid\":4660,\"pid\":22136,"
                    + "\"bus\":\"usb\",\"descriptor\":[" + DESCRIPTOR + "]}");
            send("{\"id\":1,\"command\":\"delay\",\"duration\":500}");
            Thread.sleep(300);
            return hid.isAlive();
        } catch (IOException | InterruptedException e) {
            return false;
        }
    }

    @Override public synchronized void report(int buttons, int lx, int ly, int rx, int ry,
                                             int lt, int rt, int hat) {
        if (out == null) return;
        try {
            send("{\"id\":1,\"command\":\"report\",\"report\":[" + (buttons & 255) + "," + ((buttons >> 8) & 255)
                    + "," + lx + "," + ly + "," + rx + "," + ry
                    + "," + lt + "," + rt + "," + hat + "]}");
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
