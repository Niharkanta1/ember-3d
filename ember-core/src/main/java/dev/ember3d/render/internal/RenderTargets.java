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
import dev.ember3d.render.MultisampleTextures;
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
    static final int BLOOM_SIZES = 5;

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

        /** Whether its colours can go above 1: half floats (F3-153). */
        boolean bright;
        /** Three floats of 10 and 11 bits in place of them (F3-167): half the memory, no alpha, nothing below 0. */
        boolean small;

        Target(String name, boolean depth) {
            this(name, depth, false);
        }

        Target(String name, boolean depth, boolean bright) {
            this.name = name;
            this.depth = depth;
            this.bright = bright;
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
    /** For effects before the tone mapping (F3-153), which take and give more than white. */
    final Target brightA = new Target("post bright A", false, true);
    final Target brightB = new Target("post bright B", false, true);
    /** The two steps of {@code ember.focus} (F3-158). */
    final Target unsharpA = new Target("focus A", false, true);
    final Target unsharpB = new Target("focus B", false, true);
    /** The sizes of the bloom, each half of the one before. */
    final Target[] bloom = new Target[BLOOM_SIZES];
    final Target measured = new Target("brightness", false, true);
    /** One pixel each: the exposure found by itself, of the last frame and of this one. */
    final Target adaptedA = new Target("exposure A", false, true);
    final Target adaptedB = new Target("exposure B", false, true);
    private final Array<Target> all = Array.with(scene, pingA, pingB, lowA, lowB, glowA, glowB, depthCopy, brightA,
            brightB, measured, adaptedA, adaptedB, unsharpA, unsharpB);
    private int frame;
    private boolean depthTextures = true;
    private boolean halfFloats = true;
    private Texture white;
    /** The scene with several samples (F3-158), or null; and that this computer refused one. */
    private Multisampled multi;
    private int multiUsed;
    private boolean multiRefused;

    /** Lit fog on LOW_POLY (F3-167): its light, and what it leaves of what is behind it. */
    final Target fog = new Target("lit fog", false, true);
    /** The scene with it, where no tone mapping comes. */
    final Target fogged = new Target("scene with lit fog", false);
    /** Whether the scene's colours may go above 1 (F3-153). */
    final boolean bright;

    RenderTargets(boolean bright) {
        this(bright, false);
    }

    /** @param small bright colours take as little memory as plain ones, for phones (F3-167) */
    RenderTargets(boolean bright, boolean small) {
        this.bright = bright;
        scene.bright = bright;
        scene.small = small;
        brightA.small = small;
        brightB.small = small;
        all.add(fog);
        all.add(fogged);
        for (int i = 0; i < BLOOM_SIZES; i++) {
            bloom[i] = new Target("bloom " + i, false, true);
            bloom[i].small = small;
            all.add(bloom[i]);
        }
    }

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

    /** The scene with {@code samples} samples of each pixel, as large as {@link #scene}; null where it cannot be. */
    Multisampled multi(int samples, MultisampleTextures textures) {
        if (samples <= 1 || textures == null || multiRefused || scene.depthTexture == null) {
            return null;
        }
        int format = !scene.bright || !halfFloats ? GL30.GL_RGBA8 : scene.small ? GL30.GL_R11F_G11F_B10F
                : GL30.GL_RGBA16F;
        if (multi == null || !multi.is(scene.width, scene.height, samples, format)) {
            freeMulti();
            multi = new Multisampled(scene.width, scene.height, samples, format, textures);
            if (samples > Multisampled.most() || !multi.complete) {
                multiRefused = true;
                freeMulti();
                LOG.warn("This computer cannot draw with " + samples + " samples; edges have one");
                return null;
            }
        }
        multiUsed = frame;
        return multi;
    }

    private void freeMulti() {
        if (multi != null) {
            multi.dispose();
            multi = null;
        }
    }

    /** Ends a frame: disposes targets unused for {@link #IDLE_FRAMES} frames. */
    void endFrame() {
        frame++;
        if (multi != null && frame - multiUsed > 2) {   // large, and not needed again once it is turned off
            freeMulti();
        }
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
        int n = multi != null ? 1 : 0;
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
        freeMulti();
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
        if (t.bright && halfFloats) {
            try {
                build(t, width, height);
                return;
            } catch (IllegalStateException e) {
                halfFloats = false;
                depthTextures = true;   // it may be the colours that were refused
                LOG.warn("Render target '" + t.name + "' with half floats rejected by the driver (" + e.getMessage()
                        + "); colours end at white");
            }
        }
        build(t, width, height);
    }

    private void build(Target t, int width, int height) {
        if (t.depth && depthTextures) {
            try {
                GLFrameBuffer.FrameBufferBuilder b = new GLFrameBuffer.FrameBufferBuilder(width, height);
                color(b, t);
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
        color(b, t);
        if (t.depth) {
            b.addDepthRenderBuffer(GL20.GL_DEPTH_COMPONENT16);
        }
        t.buffer = b.build();
        t.color = t.buffer.getColorBufferTexture();
        t.depthTexture = null;
    }

    private void color(GLFrameBuffer.FrameBufferBuilder b, Target t) {
        if (t.bright && halfFloats && t.small) {
            b.addColorTextureAttachment(GL30.GL_R11F_G11F_B10F, GL20.GL_RGB, GL20.GL_FLOAT);
        } else if (t.bright && halfFloats) {
            b.addColorTextureAttachment(GL30.GL_RGBA16F, GL20.GL_RGBA, GL20.GL_FLOAT);
        } else {
            b.addBasicColorTextureAttachment(Pixmap.Format.RGBA8888);
        }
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
