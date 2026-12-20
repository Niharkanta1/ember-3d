package dev.ember3d.spike.s304.android;

import dev.ember3d.android.EmberAndroidLauncher;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.spike.s304.SpikeDemo;

/** Launches spike S3-04 on Android (OpenGL ES 3.0). */
public final class AndroidLauncher extends EmberAndroidLauncher {

    @Override
    protected EngineConfig config(boolean devMode) {
        SpikeDemo.nativeBytes = AndroidLauncher::residentBytes;
        SpikeDemo.allocatedBytes = () -> Long.parseLong(
                android.os.Debug.getRuntimeStat("art.gc.bytes-allocated"));
        SpikeDemo.gcCount = () -> Long.parseLong(android.os.Debug.getRuntimeStat("art.gc.gc-count"));
        SpikeDemo.gcMillis = () -> Long.parseLong(android.os.Debug.getRuntimeStat("art.gc.gc-time"));
        SpikeDemo.blockingGcMillis = () -> Long.parseLong(android.os.Debug.getRuntimeStat("art.gc.blocking-gc-time"));
        SpikeDemo.device = android.os.Build.MODEL + ", API " + android.os.Build.VERSION.SDK_INT;
        java.io.File file = new java.io.File(getExternalFilesDir(null), "results.txt");
        file.delete();
        SpikeDemo.out = line -> {
            try (java.io.FileWriter writer = new java.io.FileWriter(file, true)) {
                writer.write(line + "\n");
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        };
        return SpikeDemo.config(devMode);
    }

    /** Resident memory of the process; Debug.getNativeHeapAllocatedSize fell to 0.5 MB and cannot be trusted. */
    private static long residentBytes() {
        try (java.io.BufferedReader in = new java.io.BufferedReader(new java.io.FileReader("/proc/self/status"))) {
            for (String line = in.readLine(); line != null; line = in.readLine()) {
                if (line.startsWith("VmRSS:")) {
                    return Long.parseLong(line.replaceAll("[^0-9]", "")) * 1024L;
                }
            }
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        return 0L;
    }
}
