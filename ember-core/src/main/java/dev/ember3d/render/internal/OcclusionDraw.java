package dev.ember3d.render.internal;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.GL30;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.VertexAttributes;
import com.badlogic.gdx.graphics.g3d.RenderableProvider;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.math.Matrix3;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.BufferUtils;
import com.badlogic.gdx.utils.Disposable;
import dev.ember3d.core.Log;
import java.nio.IntBuffer;
import java.util.List;

/**
 * Darker corners and contact shadows (F3-157): has {@link FirstPass} draw depths and directions, hands the depths to the
 * picture of the scene, and works out for each pixel how much light from around reaches it and whether something close
 * by hides the sun. Materials read both from one texture ({@code ember/occlusion.glsl}).
 */
final class OcclusionDraw implements Disposable {

    private static final Log LOG = Log.get("render");
    /** Planes through the line of sight, and points to each side, for each {@code GraphicsSettings.occlusion}. */
    private static final int[][] EFFORT = {{0, 0}, {1, 5}, {2, 6}};
    /** The farthest a point looks, as a part of the picture's height. */
    private static final float WIDEST = 0.5f;

    /** A picture that is drawn into. */
    private static final class Target {
        final int texture;
        final int buffer;
        final int width;
        final int height;

        Target(int format, int channels, int type, int width, int height) {
            this.width = width;
            this.height = height;
            texture = texture(format, channels, type, width, height);
            buffer = Gdx.gl.glGenFramebuffer();
            Gdx.gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, buffer);
            Gdx.gl.glFramebufferTexture2D(GL20.GL_FRAMEBUFFER, GL20.GL_COLOR_ATTACHMENT0, GL20.GL_TEXTURE_2D, texture,
                    0);
        }

        boolean complete() {
            Gdx.gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, buffer);
            return Gdx.gl.glCheckFramebufferStatus(GL20.GL_FRAMEBUFFER) == GL20.GL_FRAMEBUFFER_COMPLETE;
        }

        void begin() {
            Gdx.gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, buffer);
            Gdx.gl.glViewport(0, 0, width, height);
        }

        void dispose() {
            Gdx.gl.glDeleteTexture(texture);
            Gdx.gl.glDeleteFramebuffer(buffer);
        }

        static int texture(int format, int channels, int type, int width, int height) {
            GL20 gl = Gdx.gl;
            int t = gl.glGenTexture();
            gl.glActiveTexture(GL20.GL_TEXTURE0);
            gl.glBindTexture(GL20.GL_TEXTURE_2D, t);
            gl.glTexImage2D(GL20.GL_TEXTURE_2D, 0, format, width, height, 0, channels, type, null);
            gl.glTexParameteri(GL20.GL_TEXTURE_2D, GL20.GL_TEXTURE_MIN_FILTER, GL20.GL_NEAREST);
            gl.glTexParameteri(GL20.GL_TEXTURE_2D, GL20.GL_TEXTURE_MAG_FILTER, GL20.GL_NEAREST);
            gl.glTexParameteri(GL20.GL_TEXTURE_2D, GL20.GL_TEXTURE_WRAP_S, GL20.GL_CLAMP_TO_EDGE);
            gl.glTexParameteri(GL20.GL_TEXTURE_2D, GL20.GL_TEXTURE_WRAP_T, GL20.GL_CLAMP_TO_EDGE);
            return t;
        }
    }

    /** What materials read, as a libGDX texture for its binder. */
    private static final class Shown extends Texture {
        Shown(int handle, int width, int height) {
            super(GL20.GL_TEXTURE_2D, handle, new com.badlogic.gdx.graphics.glutils.GLOnlyTextureData(width, height, 0,
                    GL30.GL_RG8, GL30.GL_RG, GL20.GL_UNSIGNED_BYTE));
            Gdx.gl.glBindTexture(GL20.GL_TEXTURE_2D, 0);
        }
    }

    /** One size of picture; views of other sizes have their own. */
    private static final class Size {
        final int width;
        final int height;
        final int samples;
        final Target first;
        /** The first pass itself where a pixel has several samples (F3-158), else null. */
        final Multisampled multi;
        final int depth;
        final Target away;
        final Target found;
        final Target smooth;
        final Target screen;
        final Shown shown;
        int used;

        Size(int width, int height, int samples) {
            this.width = width;
            this.height = height;
            this.samples = samples;
            multi = samples > 1 ? new Multisampled(width, height, samples, GL30.GL_RGBA8, null) : null;
            int w = (width + 1) / 2;
            int h = (height + 1) / 2;
            first = new Target(GL30.GL_RGBA8, GL20.GL_RGBA, GL20.GL_UNSIGNED_BYTE, width, height);
            depth = Target.texture(GL30.GL_DEPTH_COMPONENT24, GL20.GL_DEPTH_COMPONENT, GL20.GL_UNSIGNED_INT, width,
                    height);
            Gdx.gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, first.buffer);
            Gdx.gl.glFramebufferTexture2D(GL20.GL_FRAMEBUFFER, GL20.GL_DEPTH_ATTACHMENT, GL20.GL_TEXTURE_2D, depth, 0);
            away = new Target(GL30.GL_R32F, GL30.GL_RED, GL20.GL_FLOAT, w, h);
            found = new Target(GL30.GL_RG16F, GL30.GL_RG, GL20.GL_FLOAT, w, h);
            smooth = new Target(GL30.GL_RG16F, GL30.GL_RG, GL20.GL_FLOAT, w, h);
            screen = new Target(GL30.GL_RG8, GL30.GL_RG, GL20.GL_UNSIGNED_BYTE, width, height);
            shown = new Shown(screen.texture, width, height);
        }

        boolean complete() {
            return (multi == null || multi.complete) && first.complete() && away.complete() && found.complete() && smooth.complete() && screen.complete();
        }

        void dispose() {
            if (multi != null) {
                multi.dispose();
            }
            first.dispose();
            Gdx.gl.glDeleteTexture(depth);
            away.dispose();
            found.dispose();
            smooth.dispose();
            screen.dispose();
        }
    }

    /** A step's program and its uniforms. */
    private static final class Step {
        final ShaderProgram program;
        final int lens;
        final int flat;
        final int size;
        final int normals;
        final int turn;
        final int depth;
        final int away;
        final int reach;
        final int found;
        final int radius;
        final int strength;
        final int sun;

        Step(String file, String defines, GlslAssembler.Sources sources) {
            program = new ShaderProgram(source(true, "ember/post.vert", "", sources),
                    source(false, file, defines, sources));
            lens = program.fetchUniformLocation("u_emberAoLens", false);
            flat = program.fetchUniformLocation("u_emberAoFlat", false);
            size = program.fetchUniformLocation("u_emberAoSize", false);
            normals = program.fetchUniformLocation("u_emberAoNormals", false);
            turn = program.fetchUniformLocation("u_emberAoTurn", false);
            depth = program.fetchUniformLocation("u_emberAoDepth", false);
            away = program.fetchUniformLocation("u_emberAoAway", false);
            reach = program.fetchUniformLocation("u_emberAoReach", false);
            found = program.fetchUniformLocation("u_emberAoFound", false);
            radius = program.fetchUniformLocation("u_emberAoRadius", false);
            strength = program.fetchUniformLocation("u_emberAoStrength", false);
            sun = program.fetchUniformLocation("u_emberAoSun", false);
        }
    }

    /** {@code GraphicsSettings.occlusion}: 0 for none, and no first pass. */
    int level = 2;
    /** Whether the frame has a first pass, and the pictures of the view that is drawn. */
    private boolean on;
    private boolean drawn;
    private float radius;
    private float strength;
    private float contact;

    private final GlslAssembler.Sources sources;
    private final Array<Size> sizes = new Array<>(true, 4);
    private Size now;
    private int frame;
    private boolean broken;
    private Step away;
    private final Step[] find = new Step[EFFORT.length];
    private Step smooth;
    private Step screen;
    private Step show;
    private Mesh triangle;
    private final Matrix3 turn = new Matrix3();
    private final Vector3 scratch = new Vector3();
    private final IntBuffer kept = BufferUtils.newIntBuffer(16);

    OcclusionDraw(GlslAssembler.Sources sources) {
        this.sources = sources;
    }

    static String source(boolean vertex, String file, String defines, GlslAssembler.Sources sources) {
        return Glsl.versionPrefix() + defines
                + GlslAssembler.assemble(GlslAssembler.header(vertex, List.of()), file, sources).text;
    }

    /** Takes over this frame's numbers; whether materials are drawn with the variant that reads the picture. */
    boolean begin(EnvironmentStage.Look look, float contactShadows) {
        frame++;
        for (int i = sizes.size - 1; i >= 0; i--) {   // of views that are gone
            if (frame - sizes.get(i).used > RenderTargets.IDLE_FRAMES) {
                sizes.removeIndex(i).dispose();
            }
        }
        radius = look.v[EnvironmentStage.OCCLUSION_RADIUS];
        strength = Math.max(0f, Math.min(1f, look.v[EnvironmentStage.OCCLUSION]));
        radius = radius >= 0.01f ? Math.min(10f, radius) : 0.01f;
        contact = contactShadows;
        on = level > 0 && !broken && (strength > 0f || contact > 0f);
        return on;
    }

    boolean on() {
        return on;
    }

    /** For a view without: {@link #set} then leaves everything open. */
    void none() {
        drawn = false;
    }

    /**
     * Draws the first pass of a view and what follows from it; what is bound before is bound again after, with the
     * depths of the first pass in it. {@code sun} is the way the light of the sun falls if it casts shadows, else null.
     */
    void draw(Camera camera, int width, int height, FirstPass pass, Array<RenderableProvider> models,
            RenderableProvider instanced, Vector3 sun) {
        drawn = false;
        kept.clear();
        Gdx.gl.glGetIntegerv(GL20.GL_FRAMEBUFFER_BINDING, kept);
        int bound = kept.get(0);
        if (!create(width, height, Multisampled.bound())) {
            Gdx.gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, bound);
            Gdx.gl.glViewport(0, 0, width, height);
            return;
        }
        GL30 gl = Gdx.gl30;
        if (now.multi != null) {
            now.multi.begin();
        } else {
            now.first.begin();
        }
        gl.glDisable(GL20.GL_SCISSOR_TEST);
        gl.glColorMask(true, true, true, true);
        gl.glDepthMask(true);
        gl.glClearColor(0.5f, 0.5f, 0.5f, 0f);
        gl.glClear(GL20.GL_COLOR_BUFFER_BIT | GL20.GL_DEPTH_BUFFER_BIT);
        pass.draw(camera, models, instanced);
        if (now.multi != null) {
            now.multi.copy(now.first.buffer, GL20.GL_COLOR_BUFFER_BIT | GL20.GL_DEPTH_BUFFER_BIT);
        }
        gl.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, now.multi != null ? now.multi.framebuffer : now.first.buffer);
        gl.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, bound);
        gl.glBlitFramebuffer(0, 0, width, height, 0, 0, width, height, GL20.GL_DEPTH_BUFFER_BIT, GL20.GL_NEAREST);

        gl.glDisable(GL20.GL_DEPTH_TEST);
        gl.glDisable(GL20.GL_CULL_FACE);
        gl.glDepthMask(false);
        turn.set(camera.view);
        if (strength > 0f) {
            now.away.begin();
            run(away, camera, now.depth, 0, 0, null);
            now.found.begin();
            run(find[Math.min(level, EFFORT.length - 1)], camera, 0, now.away.texture, 0, null);
            now.smooth.begin();
            run(smooth, camera, 0, 0, now.found.texture, null);
        }
        now.screen.begin();
        run(screen, camera, now.depth, 0, now.smooth.texture, sun);
        gl.glDepthMask(true);
        gl.glActiveTexture(GL20.GL_TEXTURE0);
        gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, bound);
        gl.glViewport(0, 0, width, height);
        drawn = true;
    }

    private void run(Step step, Camera camera, int depth, int away, int found, Vector3 sun) {
        ShaderProgram p = step.program;
        p.bind();
        float[] m = camera.projection.val;
        boolean flat = m[Matrix4.M32] == 0f;
        float high = 1f / m[Matrix4.M11];
        p.setUniformf(step.lens, 1f / m[Matrix4.M00], high, m[Matrix4.M22], m[Matrix4.M23]);
        p.setUniformf(step.flat, flat ? 1f : 0f);
        p.setUniformf(step.size, now.width, now.height);
        p.setUniformMatrix(step.turn, turn);
        p.setUniformf(step.reach, radius, now.height * 0.25f / high, now.height * 0.5f * WIDEST);
        p.setUniformf(step.radius, radius);
        p.setUniformf(step.strength, strength);
        if (sun != null && contact > 0f) {
            scratch.set(sun).rot(camera.view).nor();
            p.setUniformf(step.sun, -scratch.x, -scratch.y, -scratch.z, contact);
        } else {
            p.setUniformf(step.sun, 0f, 1f, 0f, 0f);
        }
        texture(p, step.normals, 0, now.first.texture);
        texture(p, step.depth, 1, depth);
        texture(p, step.away, 2, away);
        texture(p, step.found, 3, found);
        triangle.render(p, GL20.GL_TRIANGLES);
    }

    private static void texture(ShaderProgram p, int location, int unit, int texture) {
        if (location >= 0) {
            Gdx.gl.glActiveTexture(GL20.GL_TEXTURE0 + unit);
            Gdx.gl.glBindTexture(GL20.GL_TEXTURE_2D, texture);
            p.setUniformi(location, unit);
        }
    }

    /** Draws the occlusion alone over the picture that is bound. */
    void show() {
        if (!drawn) {
            return;
        }
        Gdx.gl.glDisable(GL20.GL_DEPTH_TEST);
        Gdx.gl.glDisable(GL20.GL_CULL_FACE);
        Gdx.gl.glDisable(GL20.GL_BLEND);
        Gdx.gl.glDepthMask(false);
        show.program.bind();
        texture(show.program, show.found, 0, now.screen.texture);
        triangle.render(show.program, GL20.GL_TRIANGLES);
        Gdx.gl.glActiveTexture(GL20.GL_TEXTURE0);
        Gdx.gl.glDepthMask(true);
    }

    private boolean create(int width, int height, int samples) {
        if (broken) {
            return false;
        }
        if (triangle == null) {
            triangle = new Mesh(true, 3, 0, new VertexAttribute(VertexAttributes.Usage.Position, 2, "a_position"));
            triangle.setVertices(new float[] {-1f, -1f, 3f, -1f, -1f, 3f});
            away = step("ember/occlusion_away.frag", "");
            smooth = step("ember/occlusion_smooth.frag", "");
            screen = step("ember/occlusion_screen.frag", "");
            show = step("ember/occlusion_show.frag", "");
        }
        int effort = Math.min(level, EFFORT.length - 1);
        if (find[effort] == null) {
            find[effort] = step("ember/occlusion_find.frag", "#define EMBER_AO_PLANES " + EFFORT[effort][0]
                    + "\n#define EMBER_AO_STEPS " + EFFORT[effort][1] + "\n");
        }
        if (now == null || now.width != width || now.height != height || now.samples != samples) {
            now = null;
            for (int i = 0; i < sizes.size; i++) {
                if (sizes.get(i).width == width && sizes.get(i).height == height
                        && sizes.get(i).samples == samples) {
                    now = sizes.get(i);
                }
            }
            if (now == null) {
                now = new Size(width, height, samples);
                sizes.add(now);
                if (!now.complete()) {
                    broken = true;
                    LOG.error("This device cannot draw into the pictures for occlusion; there is none, and no contact "
                            + "shadows");
                }
            }
        }
        now.used = frame;
        return !broken;
    }

    private Step step(String file, String defines) {
        Step s = new Step(file, defines, sources);
        if (!s.program.isCompiled()) {
            broken = true;
            LOG.error("The shader " + file + " does not compile; there is no occlusion:\n" + s.program.getLog());
        }
        return s;
    }

    /** Where a shader has the picture. */
    static final class Places {
        private final int map;
        private final int takes;

        Places(ShaderProgram program) {
            map = program.fetchUniformLocation("u_emberOcclusionMap", false);
            takes = program.fetchUniformLocation("u_emberOcclusion", false);
        }
    }

    /** For a part: {@code inPass} is whether the first pass has it, {@code darkens} whether its material wants it. */
    void set(ShaderProgram program, Places p, com.badlogic.gdx.graphics.g3d.utils.RenderContext context,
            boolean inPass, boolean darkens, Texture white) {
        boolean used = drawn && inPass;
        if (p.takes >= 0) {
            program.setUniformf(p.takes, used && darkens ? 1f : 0f, used ? 1f : 0f);
        }
        if (p.map >= 0) {
            program.setUniformi(p.map, context.textureBinder.bind(used ? now.shown : white));
        }
    }

    @Override
    public void dispose() {
        for (int i = 0; i < sizes.size; i++) {
            sizes.get(i).dispose();
        }
        sizes.clear();
        now = null;
        drawn = false;
        Step[] all = {away, smooth, screen, show};
        for (Step s : all) {
            if (s != null) {
                s.program.dispose();
            }
        }
        for (int i = 0; i < find.length; i++) {
            if (find[i] != null) {
                find[i].program.dispose();
                find[i] = null;
            }
        }
        if (triangle != null) {
            triangle.dispose();
            triangle = null;
        }
    }
}
