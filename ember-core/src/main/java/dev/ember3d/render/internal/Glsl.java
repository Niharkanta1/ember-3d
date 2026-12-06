package dev.ember3d.render.internal;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;

/**
 * The GLSL version line for this platform (F3-010; S3-01, surprise 2): GLSL 3.30 on the desktop core profile, GLSL ES
 * 3.00 on Android. gdx-gltf's own default for GL 3 is {@code #version 130}, which core profiles (macOS) reject.
 */
public final class Glsl {

    /** The prefix for desktop OpenGL 3.3 core. */
    public static final String DESKTOP = "#version 330\n#define GLSL3\n";
    /** The prefix for OpenGL ES 3.0. */
    public static final String ANDROID = "#version 300 es\n#define GLSL3\n";

    private Glsl() {
    }

    /** The prefix for the running platform: {@link #ANDROID} on Android, else {@link #DESKTOP}. */
    public static String versionPrefix() {
        return Gdx.app != null && Gdx.app.getType() == Application.ApplicationType.Android ? ANDROID : DESKTOP;
    }
}
