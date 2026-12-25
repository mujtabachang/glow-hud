package app.glowhud;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothSocket;

import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;

/** Live engine data from an ELM327 Bluetooth adapter in the car's OBD-II socket. */
final class Obd extends Thread {
    private static final UUID SERIAL = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    volatile double rpm = Double.NaN, temp = Double.NaN, throttle = Double.NaN, volts = Double.NaN;
    volatile String status = "Connecting";
    private volatile boolean run = true;
    private volatile BluetoothSocket socket;
    private final BluetoothAdapter adapter;
    private final String address;

    Obd(BluetoothAdapter a, String address) { super("obd"); adapter = a; this.address = address; setDaemon(true); }

    void quit() {
        run = false;
        interrupt();
        try { if (socket != null) socket.close(); } catch (IOException ignored) { }
    }

    @SuppressLint("MissingPermission")
    @Override public void run() {
        while (run) {
            try (BluetoothSocket s = adapter.getRemoteDevice(address).createRfcommSocketToServiceRecord(SERIAL)) {
                socket = s;
                s.connect();
                for (String c : new String[]{"ATZ", "ATE0", "ATL0", "ATS0", "ATSP0"}) ask(s, c, 3000);
                status = "Connected";
                for (int i = 0; run; i++) {
                    rpm = ObdParser.value(ask(s, "010C", 5000), 0x0C);
                    throttle = ObdParser.value(ask(s, "0111", 2000), 0x11);
                    if (i % 15 == 0) {
                        temp = ObdParser.value(ask(s, "0105", 2000), 0x05);
                        volts = ObdParser.volts(ask(s, "ATRV", 2000));
                    }
                    sleep(60);
                }
            } catch (IOException | SecurityException | IllegalArgumentException e) {
                status = "No connection, trying again";
            } catch (InterruptedException e) { return; }
            rpm = temp = throttle = volts = Double.NaN;
            try { sleep(5000); } catch (InterruptedException e) { return; }
        }
    }

    /** Sends one command and collects the reply up to the adapter's ">" prompt. */
    private String ask(BluetoothSocket s, String cmd, long wait) throws IOException, InterruptedException {
        InputStream in = s.getInputStream();
        while (in.available() > 0) in.read();
        s.getOutputStream().write((cmd + "\r").getBytes("US-ASCII"));
        StringBuilder b = new StringBuilder();
        long end = System.currentTimeMillis() + wait;
        while (System.currentTimeMillis() < end) {
            if (in.available() == 0) { sleep(8); continue; }
            int c = in.read();
            if (c < 0) throw new IOException("closed");
            if (c == '>') break;
            b.append((char) c);
        }
        return b.toString();
    }
}
