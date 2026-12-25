package dev.ember3d.spike.s314.desktop;

import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.desktop.DesktopGraphics;
import dev.ember3d.spike.s314.EngineMood;
import dev.ember3d.spike.s314.Mood;

/** Looks at the pictures of spike S3-14 on the desktop; its times say nothing about a phone. */
public final class DesktopLauncher {

    private DesktopLauncher() {
    }

    /** Seconds for each part, and a folder for the pictures or nothing. */
    public static void main(String[] args) {
        Lwjgl3ApplicationConfiguration window = new Lwjgl3ApplicationConfiguration();
        window.setTitle("Ember3D Spike S3-14");
        window.setWindowedMode(1600, 720);
        window.setInitialVisible(false);
        window.useVsync(false);
        window.setForegroundFPS(0);
        DesktopGraphics.configure(window, new EngineConfig());
        if (args.length > 2 && args[2].equals("engine")) {
            new Lwjgl3Application(new EngineMood(line -> {
                System.out.println(line);
                if (line.equals("done")) {
                    com.badlogic.gdx.Gdx.app.exit();
                }
            }, Float.parseFloat(args[0]), 0, args[1],
                    args[3], args[4], System::nanoTime), window);
            return;
        }
        new Lwjgl3Application(new Mood(System.out::println, Float.parseFloat(args[0]), args.length > 1 ? args[1] : ""),
                window);
    }
}
