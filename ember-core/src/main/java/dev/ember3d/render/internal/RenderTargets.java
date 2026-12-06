package dev.ember3d.render.internal;

import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.GL30;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.graphics.glutils.GLFrameBuffer;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Disposable;
import dev.ember3d.core.Log;
import dev.ember3d.render.QualityTier;

/**
 * Render targets made on demand (F3-014): the scene target (colour and depth), the post chain's ping-pong targets,
 * glow's small targets and the scene depth copy (F3-016). A target is created at its first use, re-created when its
 * size changes and disposed after {@link #IDLE_FRAMES} frames unused. libGDX frame buffers are managed: Android
 * re-creates them after a context loss.
 * Render thread only.
 */
final class RenderTargets implements Disposable {

    /** Frames a target may go unused before it is disposed. */
    static final int IDLE_FRAMES = 120;

    private static final Log LOG = Log.get("render");

    /** One colour target, with a depth texture or a depth render buffer when asked for. */
    static final class Target {
        final String name;
        final boolean depth;
        FrameBuffer buffer;
        Texture color;
        /** The depth texture, or null (no depth, or the driver took only a render buffer). */
        Texture depthTexture;
        int width;
        int height;
        int lastUsed;

        Target(String name, boolean depth) {
            this.name = name;
            this.depth = depth;
        }

        /** Binds the frame buffer and sets the viewport to its size. */
        void begin() {
            buffer.bind();
            com.badlogic.gdx.Gdx.gl.glViewport(0, 0, width, height);
        }

        boolean exists() {
            return buffer != null;
        }
    }

    final Target scene = new Target("scene", true);
    final Target pingA = new Target("post A", false);
    final Target pingB = new Target("post B", false);
    /** Ping-pong targets at the scene's low resolution, for effects before pixelate (ADR3-011). */
    final Target lowA = new Target("post low A", false);
    final Target lowB = new Target("post low B", false);
    final Target glowA = new Target("glow A", false);
    final Target glowB = new Target("glow B", false);
    /** The scene depth copied for shaders that read it (F3-016); laid out as the scene target. */
    final Target depthCopy = new Target("scene depth copy", true);
    private final Array<Target> all = Array.with(scene, pingA, pingB, lowA, lowB, glowA, glowB, depthCopy);
    private int frame;
    private boolean depthTextures = true;
    private Texture white;

    /** The target at {@code width} x {@code height}, created or re-sized as needed, marked used this frame. */
    Target use(Target t, int width, int height) {
        width = Math.max(1, width);
        height = Math.max(1, height);
        if (t.buffer != null && (t.width != width || t.height != height)) {
            free(t);
        }
        if (t.buffer == null) {
            create(t, width, height);
        }
        t.lastUsed = frame;
        return t;
    }

    /** Ends a frame: disposes targets unused for {@link #IDLE_FRAMES} frames. */
    void endFrame() {
        frame++;
        for (int i = 0; i < all.size; i++) {
            Target t = all.get(i);
            if (t.buffer != null && frame - t.lastUsed > IDLE_FRAMES) {
                LOG.debug("Render target '" + t.name + "' unused for " + IDLE_FRAMES + " frames; disposed");
                free(t);
            }
        }
    }

    /** Number of targets that exist (tests, debug). */
    int count() {
        int n = 0;
        for (int i = 0; i < all.size; i++) {
            n += all.get(i).buffer != null ? 1 : 0;
        }
        return n;
    }

    /** A 1x1 white texture: the depth stand-in when the scene has no depth texture, and unset texture parameters. */
    Texture white() {
        if (white == null) {
            Pixmap p = new Pixmap(1, 1, Pixmap.Format.RGBA8888);
            p.setColor(1f, 1f, 1f, 1f);
            p.fill();
            white = new Texture(p);
            p.dispose();
        }
        return white;
    }

    /** Glow's target size along one axis: a quarter of the window on {@code LOW_POLY}, half on others. */
    static int glowSize(QualityTier tier, int windowSize) {
        int divisor = tier == QualityTier.LOW_POLY ? 4 : 2;
        return Math.max(1, (windowSize + divisor - 1) / divisor);
    }

    @Override
    public void dispose() {
        for (int i = 0; i < all.size; i++) {
            free(all.get(i));
        }
        if (white != null) {
            white.dispose();
            white = null;
        }
    }

    private void create(Target t, int width, int height) {
        t.width = width;
        t.height = height;
        if (t.depth && depthTextures) {
            try {
                GLFrameBuffer.FrameBufferBuilder b = new GLFrameBuffer.FrameBufferBuilder(width, height);
                b.addBasicColorTextureAttachment(Pixmap.Format.RGBA8888);
                b.addDepthTextureAttachment(GL30.GL_DEPTH_COMPONENT24, GL20.GL_UNSIGNED_INT);
                t.buffer = b.build();
                t.color = t.buffer.getTextureAttachments().get(0);
                t.depthTexture = t.buffer.getTextureAttachments().get(1);
                // GLES 3.0 cannot filter depth textures linearly: sampling one would read 0.
                t.depthTexture.setFilter(Texture.TextureFilter.Nearest, Texture.TextureFilter.Nearest);
                return;
            } catch (IllegalStateException e) {
                depthTextures = false;
                LOG.warn("Scene target with a depth texture rejected by the driver (" + e.getMessage()
                        + "); using a depth render buffer, so post effects read no depth");
            }
        }
        GLFrameBuffer.FrameBufferBuilder b = new GLFrameBuffer.FrameBufferBuilder(width, height);
        b.addBasicColorTextureAttachment(Pixmap.Format.RGBA8888);
        if (t.depth) {
            b.addDepthRenderBuffer(GL20.GL_DEPTH_COMPONENT16);
        }
        t.buffer = b.build();
        t.color = t.buffer.getColorBufferTexture();
        t.depthTexture = null;
    }

    private static void free(Target t) {
        if (t.buffer != null) {
            t.buffer.dispose();
        }
        t.buffer = null;
        t.color = null;
        t.depthTexture = null;
    }
}
