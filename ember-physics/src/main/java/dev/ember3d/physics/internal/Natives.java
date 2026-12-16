package dev.ember3d.physics.internal;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import jolt.Jolt;
import jolt.JoltLoader;
import jolt.JoltNew;
import jolt.core.Factory;

/** Loads the physics library once for the process (F3-060). Nothing of the library may be touched before. */
final class Natives {

    private static boolean loaded;

    private Natives() {
    }

    /** @throws IllegalStateException if the library does not load, naming the likely reason */
    static void load() {
        if (loaded) {
            return;
        }
        boolean[] ok = new boolean[1];
        Throwable[] failure = new Throwable[1];
        try {
            JoltLoader.init((success, error) -> {
                ok[0] = success;
                failure[0] = error;
            });
        } catch (RuntimeException | LinkageError e) {
            failure[0] = e;
        }
        if (!ok[0]) {
            throw new IllegalStateException(message(), failure[0]);
        }
        Jolt.Init();
        Factory factory = JoltNew.Factory();   // lives as long as the process
        Factory.set_sInstance(factory);
        Jolt.RegisterTypes();
        loaded = true;
    }

    private static String message() {
        if (Gdx.app != null && Gdx.app.getType() == Application.ApplicationType.Android) {
            return "The physics library did not load on Android API " + Gdx.app.getVersion()
                    + "; ember-physics needs Android 10 (minSdk 29)";
        }
        return "The physics library did not load; is its desktop library on the classpath "
                + "(gradle/ember-desktop-app.gradle adds it for a game whose core uses ember-physics)?";
    }
}
