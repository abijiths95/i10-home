package com.i10.home;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.os.SystemClock;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.UUID;

/** Talks to a paired Bluetooth ELM327 adapter on its own thread and keeps retrying. It only reads, never writes to the car. */
class ObdReader extends Thread {
    private static final UUID SERIAL = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    private final String address;
    private volatile boolean stop;
    private volatile BluetoothSocket socket;

    volatile boolean connected;
    volatile int rpm = -1, speed = -1, coolant = Integer.MIN_VALUE;
    volatile double fuelRate = -1; // litres per second

    ObdReader(String address) { super("obd"); this.address = address; }

    void quit() { stop = true; interrupt(); close(); }

    @Override public void run() {
        while (!stop) {
            try { session(); } catch (Exception ignored) { }
            clear();
            close();
            if (!stop) nap(8000);
        }
    }

    private void session() throws IOException {
        BluetoothAdapter bt = BluetoothAdapter.getDefaultAdapter();
        if (bt == null || !bt.isEnabled()) return;
        BluetoothDevice dev = bt.getRemoteDevice(address);
        bt.cancelDiscovery();
        try {
            socket = dev.createRfcommSocketToServiceRecord(SERIAL);
            socket.connect();
        } catch (IOException first) {
            close();
            if (stop) return;
            socket = dev.createInsecureRfcommSocketToServiceRecord(SERIAL);
            socket.connect();
        }
        InputStream in = socket.getInputStream();
        OutputStream out = socket.getOutputStream();
        for (String c : new String[]{"ATZ", "ATE0", "ATL0", "ATS0", "ATH0", "ATSP0"}) ask(in, out, c, 3000);
        if (ObdMath.parse(ask(in, out, "0100", 12000), "00", 4) == null) return; // ignition off: try again later

        int intake = 35, misses = 0;
        boolean hasMaf = ObdMath.parse(ask(in, out, "0110", 2000), "10", 2) != null;
        for (int n = 0; !stop; n++) {
            int[] r = ObdMath.parse(ask(in, out, "010C", 2000), "0C", 2);
            int[] v = ObdMath.parse(ask(in, out, "010D", 2000), "0D", 1);
            if (r == null && v == null) { if (++misses > 4) return; continue; }
            misses = 0;
            if (r != null) rpm = ObdMath.rpm(r);
            if (v != null) speed = v[0];
            if (n % 20 == 0) {
                int[] t = ObdMath.parse(ask(in, out, "0105", 2000), "05", 1);
                if (t != null) coolant = ObdMath.temp(t);
                int[] i = ObdMath.parse(ask(in, out, "010F", 2000), "0F", 1);
                if (i != null) intake = ObdMath.temp(i);
            }
            int[] a = hasMaf ? ObdMath.parse(ask(in, out, "0110", 2000), "10", 2)
                             : ObdMath.parse(ask(in, out, "010B", 2000), "0B", 1);
            if (a == null) fuelRate = -1;
            else fuelRate = ObdMath.litresPerSecond(hasMaf ? ObdMath.maf(a) : ObdMath.airFromPressure(Math.max(rpm, 0), a[0], intake));
            connected = true;
            nap(150);
        }
    }

    private String ask(InputStream in, OutputStream out, String cmd, long wait) throws IOException {
        while (in.available() > 0) in.read();
        out.write((cmd + "\r").getBytes("US-ASCII"));
        out.flush();
        StringBuilder b = new StringBuilder();
        long end = SystemClock.elapsedRealtime() + wait;
        while (!stop && SystemClock.elapsedRealtime() < end) {
            if (in.available() == 0) { nap(10); continue; }
            int c = in.read();
            if (c < 0) throw new IOException("closed");
            if (c == '>') break;
            b.append((char) c);
        }
        return b.toString();
    }

    private void clear() { connected = false; rpm = -1; speed = -1; coolant = Integer.MIN_VALUE; fuelRate = -1; }
    private void close() { BluetoothSocket s = socket; if (s != null) try { s.close(); } catch (IOException ignored) { } }
    private void nap(long ms) { try { Thread.sleep(ms); } catch (InterruptedException ignored) { } }
}
