package dev.ember3d.editor;

import java.io.IOException;
import java.util.List;

/** Looks every few seconds which devices are connected, on its own thread, once somebody asks (F3-108). */
final class DeviceWatch {

    private static final long EVERY = 2500;

    private final Adb adb;
    private volatile List<Device> devices = List.of();
    private volatile String problem;
    private volatile boolean looked;
    private Thread thread;

    /** @param adb null if there is none */
    DeviceWatch(Adb adb) {
        this.adb = adb;
        if (adb == null) {
            problem = "adb was not found: neither in ANDROID_HOME nor in sdk.dir of local.properties";
        }
    }

    void start() {
        if (thread == null && adb != null) {
            thread = new Thread(this::look, "editor-devices");
            thread.setDaemon(true);
            thread.start();
        }
    }

    void stop() {
        if (thread != null) {
            thread.interrupt();
            thread = null;
        }
    }

    private void look() {
        try {
            while (true) {
                try {
                    devices = adb.devices(devices);
                    problem = null;
                } catch (IOException e) {
                    devices = List.of();
                    problem = "adb: " + e.getMessage();
                }
                looked = true;
                Thread.sleep(EVERY);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();   // stopped
        }
    }

    List<Device> devices() {
        return devices;
    }

    /** Why no devices are known, or null. */
    String problem() {
        return problem;
    }

    /** Whether the list is an answer already. */
    boolean looked() {
        return looked;
    }
}
