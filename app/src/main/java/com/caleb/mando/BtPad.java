package com.caleb.mando;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothHidDevice;
import android.bluetooth.BluetoothHidDeviceAppSdpSettings;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.widget.Toast;

/** El teléfono se presenta como mando Bluetooth HID. No necesita Shizuku (Android 9+). */
@SuppressLint({"MissingPermission", "NewApi"})
final class BtPad {
    private final Context context;
    private final BluetoothAdapter adapter;
    private BluetoothHidDevice hid;
    private BluetoothDevice host;
    private boolean closed = false;
    private byte[] last = {0, 0, (byte) 128, (byte) 128, (byte) 128, (byte) 128, 0, 0, 8};

    private final BluetoothHidDevice.Callback callback = new BluetoothHidDevice.Callback() {
        @Override public void onAppStatusChanged(BluetoothDevice device, boolean registered) {
            if (!registered || hid == null) return;
            for (BluetoothDevice d : adapter.getBondedDevices()) {
                if (d.getBluetoothClass() != null
                        && d.getBluetoothClass().getMajorDeviceClass() == BluetoothClass.Device.Major.COMPUTER) {
                    hid.connect(d);
                    break;
                }
            }
        }
        @Override public void onConnectionStateChanged(BluetoothDevice device, int state) {
            if (state == BluetoothProfile.STATE_CONNECTED) {
                host = device;
                toast("Conectado a la laptop");
            } else if (state == BluetoothProfile.STATE_DISCONNECTED && device.equals(host)) {
                host = null;
                toast("Laptop desconectada");
            }
        }
        @Override public void onGetReport(BluetoothDevice device, byte type, byte id, int size) {
            if (hid != null) hid.replyReport(device, type, id, last);
        }
    };

    BtPad(Context context) {
        this.context = context;
        adapter = context.getSystemService(BluetoothManager.class).getAdapter();
    }

    void open() {
        if (adapter == null || !adapter.isEnabled()) {
            toast("Enciende el Bluetooth y vuelve a entrar");
            return;
        }
        boolean ok = adapter.getProfileProxy(context, new BluetoothProfile.ServiceListener() {
            @Override public void onServiceConnected(int profile, BluetoothProfile proxy) {
                if (closed) { adapter.closeProfileProxy(profile, proxy); return; }
                hid = (BluetoothHidDevice) proxy;
                // El mando lleva el identificador 1; teclado y ratón, 2 y 3
                int at = 6;
                byte[] bytes = new byte[Hid.PAD.length + 2 + Hid.KEYBOARD_MOUSE.length];
                int n = 0;
                for (int i = 0; i < Hid.PAD.length; i++) {
                    if (i == at) { bytes[n++] = (byte) 133; bytes[n++] = 1; }
                    bytes[n++] = (byte) Hid.PAD[i];
                }
                for (int b : Hid.KEYBOARD_MOUSE) bytes[n++] = (byte) b;
                BluetoothHidDeviceAppSdpSettings sdp = new BluetoothHidDeviceAppSdpSettings(
                        "Mando Virtual", "Gamepad", "Caleb", (byte) 0x08, bytes);
                if (!hid.registerApp(sdp, null, null, context.getMainExecutor(), callback)) {
                    toast("No se pudo crear el mando Bluetooth. Cierra GKME u otras apps de mando");
                }
            }
            @Override public void onServiceDisconnected(int profile) { hid = null; host = null; }
        }, BluetoothProfile.HID_DEVICE);
        if (!ok) toast("Este teléfono no permite ser mando Bluetooth");
    }

    void write(int id, byte[] data) {
        if (id == 1) last = data;
        if (hid != null && host != null) hid.sendReport(host, id, data);
    }

    void close() {
        closed = true;
        if (hid == null) return;
        if (host != null) hid.disconnect(host);
        hid.unregisterApp();
        adapter.closeProfileProxy(BluetoothProfile.HID_DEVICE, hid);
        hid = null;
    }

    private void toast(String text) {
        Toast.makeText(context, text, Toast.LENGTH_LONG).show();
    }
}
