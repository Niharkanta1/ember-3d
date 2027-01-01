package dev.ember3d.spike.s315.android;

import dev.ember3d.android.EmberAndroidLauncher;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.spike.s315.SpikeDemo;

/** Launches spike S3-15 on Android (OpenGL ES 3.0). */
public final class AndroidLauncher extends EmberAndroidLauncher {

    @Override
    protected EngineConfig config(boolean devMode) {
        SpikeDemo.cpuNanos = android.os.Debug::threadCpuTimeNanos;
        SpikeDemo.folder = getFilesDir();
        if (getIntent() != null) {
            String run = getIntent().getStringExtra("run");
            SpikeDemo.run = run == null ? SpikeDemo.run : run;
            SpikeDemo.seconds = getIntent().getFloatExtra("seconds", 30f);
            SpikeDemo.budget = getIntent().getFloatExtra("budget", SpikeDemo.budget);
            SpikeDemo.reach = getIntent().getFloatExtra("reach", SpikeDemo.reach);
        }
        SpikeDemo.nativeBytes = AndroidLauncher::residentBytes;
        SpikeDemo.allocatedBytes = () -> Long.parseLong(
                android.os.Debug.getRuntimeStat("art.gc.bytes-allocated"));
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
