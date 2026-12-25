package dev.ember3d.desktop;

import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration.GLEmulation;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.core.PublicApi;
import java.util.Objects;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL32;

/**
 * The desktop window settings the engine needs (F3-005): an OpenGL 3.3 core-profile context and a back buffer with a
 * 24-bit depth buffer and an 8-bit stencil buffer, for both quality tiers. Call it once in the game's desktop
 * launcher, after setting the title, size and icons:
 *
 * <pre>{@code
 * Lwjgl3ApplicationConfiguration window = new Lwjgl3ApplicationConfiguration();
 * window.setTitle("Arena");
 * DesktopGraphics.configure(window, config);
 * }</pre>
 *
 * Without it libGDX creates an OpenGL 2.0 context, and the engine stops at boot with an error naming this call.
 */
@PublicApi
public final class DesktopGraphics {

    /** OpenGL major version of the context. */
    public static final int GL_MAJOR = 3;
    /** OpenGL minor version of the context. */
    public static final int GL_MINOR = 3;
    /** Depth-buffer bits. */
    public static final int DEPTH_BITS = 24;
    /** Stencil-buffer bits. */
    public static final int STENCIL_BITS = 8;

    private DesktopGraphics() {
    }

    /**
     * Sets a GL 3.3 core-profile context ({@link GLEmulation#GL30}) and an RGBA8 back buffer with {@link #DEPTH_BITS}
     * depth and {@link #STENCIL_BITS} stencil bits, without multisampling: the engine smooths edges in pictures of its
     * own (F3-158), which {@code config} gets the means for.
     *
     * @return {@code window}
     */
    public static Lwjgl3ApplicationConfiguration configure(Lwjgl3ApplicationConfiguration window,
            EngineConfig config) {
        Objects.requireNonNull(window, "window");
        Objects.requireNonNull(config, "config");
        window.setOpenGLEmulation(GLEmulation.GL30, GL_MAJOR, GL_MINOR);
        window.setBackBufferConfig(8, 8, 8, 8, DEPTH_BITS, STENCIL_BITS, 0);
        if (config.multisample == null) {
            config.multisample = DesktopGraphics::allocateSamples;
        }
        if (config.drawIfSeen == null) {
            config.drawIfSeen = DesktopGraphics::drawIfSeen;
        }
        if (config.wireframe == null) {
            config.wireframe = DesktopGraphics::drawEdges;
        }
        return window;
    }

    /** For {@link EngineConfig#multisample} (F3-158). */
    public static void allocateSamples(int samples, int format, int width, int height) {
        GL32.glTexImage2DMultisample(GL32.GL_TEXTURE_2D_MULTISAMPLE, samples, format, width, height, true);
    }

    /** For {@link EngineConfig#drawIfSeen} (F3-159): what is drawn until 0 depends on what a query found. */
    public static void drawIfSeen(int query) {
        if (query != 0) {
            GL30.glBeginConditionalRender(query, GL30.GL_QUERY_WAIT);
        } else {
            GL30.glEndConditionalRender();
        }
    }

    /** For {@link EngineConfig#wireframe}: the GPU draws only the edges of triangles until it is switched off. */
    public static void drawEdges(boolean on) {
        GL11.glPolygonMode(GL11.GL_FRONT_AND_BACK, on ? GL11.GL_LINE : GL11.GL_FILL);
    }
}
