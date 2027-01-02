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
    private static final int[] DESCRIPTOR = {
        5,1, 9,5, 161,1, 133,1,
        5,9, 25,1, 41,16, 21,0, 37,1, 117,1, 149,16, 129,2,
        5,1, 9,48, 9,49, 9,50, 9,53, 21,0, 38,255,0, 117,8, 149,4, 129,2,
        5,2, 9,197, 9,196, 21,0, 38,255,0, 117,8, 149,2, 129,2,
        5,1, 9,57, 21,0, 37,7, 53,0, 70,59,1, 101,20, 117,4, 149,1, 129,66,
        117,4, 149,1, 129,1, 101,0, 69,0,
        192};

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
                byte[] bytes = new byte[DESCRIPTOR.length];
                for (int i = 0; i < bytes.length; i++) bytes[i] = (byte) DESCRIPTOR[i];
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

    void report(int buttons, int lx, int ly, int rx, int ry, int lt, int rt, int hat) {
        last = new byte[] {(byte) buttons, (byte) (buttons >> 8), (byte) lx, (byte) ly,
                (byte) rx, (byte) ry, (byte) lt, (byte) rt, (byte) hat};
        if (hid != null && host != null) hid.sendReport(host, 1, last);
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
