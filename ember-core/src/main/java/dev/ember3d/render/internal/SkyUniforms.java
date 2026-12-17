package dev.ember3d.render.internal;

import static dev.ember3d.render.internal.EnvironmentStage.SKY_TOP;
import static dev.ember3d.render.internal.EnvironmentStage.SUN_COLOR;
import static dev.ember3d.render.internal.EnvironmentStage.SUN_DIRECTION;
import static dev.ember3d.render.internal.EnvironmentStage.SUN_GLOW;
import static dev.ember3d.render.internal.EnvironmentStage.SUN_SIZE;

import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g3d.utils.RenderContext;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.math.MathUtils;

/**
 * The uniforms of {@code ember/sky.glsl} in one program (F3-072). A picture's average colours are part of the gradient
 * in a {@link EnvironmentStage.Look}; they are taken out here where the picture itself is drawn, so that blends and
 * what the game writes work for pictures too.
 */
final class SkyUniforms {

    private static final int MAX = EnvironmentStage.MAX_PICTURES;

    private final int[] gradient = new int[3];
    private final int toSun;
    private final int sunColor;
    private final int sunShape;
    private final int[] picture = new int[MAX];
    private final int[] pictureShape = new int[MAX];
    private final float[] colors = new float[9];

    SkyUniforms(ShaderProgram program) {
        gradient[0] = program.fetchUniformLocation("u_emberSkyTop", false);
        gradient[1] = program.fetchUniformLocation("u_emberSkyHorizon", false);
        gradient[2] = program.fetchUniformLocation("u_emberSkyGround", false);
        toSun = program.fetchUniformLocation("u_emberToSun", false);
        sunColor = program.fetchUniformLocation("u_emberSunColor", false);
        sunShape = program.fetchUniformLocation("u_emberSunShape", false);
        for (int i = 0; i < MAX; i++) {
            picture[i] = program.fetchUniformLocation("u_emberSkyPicture" + i, false);
            pictureShape[i] = program.fetchUniformLocation("u_emberSkyPicture" + i + "Shape", false);
        }
    }

    /** How many of the look's pictures can be drawn now. */
    static int loaded(EnvironmentStage.Look look) {
        int n = 0;
        for (int i = 0; i < look.pictureCount; i++) {
            n += look.pictures[i].texture != null ? 1 : 0;
        }
        return n;
    }

    void set(ShaderProgram program, EnvironmentStage.Look look, RenderContext context) {
        float[] v = look.v;
        System.arraycopy(v, SKY_TOP, colors, 0, 9);
        int n = 0;
        for (int i = 0; i < look.pictureCount; i++) {
            SkyPicture p = look.pictures[i];
            if (p.texture == null) {
                continue;
            }
            float weight = look.weights[i];
            for (int c = 0; c < 9; c++) {
                colors[c] -= p.average[c] * weight;
            }
            program.setUniformi(picture[n], context.textureBinder.bind(p.texture));
            program.setUniformf(pictureShape[n], 0.5f + p.turn / 360f, weight);
            n++;
        }
        colors(program, v);
    }

    /** The same for fog (F3-073), which reads the blurred copies of at most two pictures; the rest are averages. */
    void setForFog(ShaderProgram program, EnvironmentStage.Look look, SkyBlurs blurs) {
        System.arraycopy(look.v, SKY_TOP, colors, 0, 9);
        int n = 0;
        for (int i = 0; i < look.pictureCount && n < ExtrasAttribute.FOG_PICTURE_COUNT; i++) {
            SkyPicture p = look.pictures[i];
            if (blurs.of(p) == null || pictureShape[n] < 0) {
                continue;
            }
            for (int c = 0; c < 9; c++) {
                colors[c] -= p.average[c] * look.weights[i];
            }
            program.setUniformf(pictureShape[n++], 0.5f + p.turn / 360f, look.weights[i]);
        }
        for (; n < ExtrasAttribute.FOG_PICTURE_COUNT; n++) {
            if (pictureShape[n] >= 0) {
                program.setUniformf(pictureShape[n], 0f, 0f);
            }
        }
        colors(program, look.v);
    }

    /** Binds what {@link #setForFog} chose; before every draw, as the binder may hand the unit to another texture. */
    void bindForFog(ShaderProgram program, EnvironmentStage.Look look, SkyBlurs blurs, RenderContext context,
            Texture white) {
        int n = 0;
        for (int i = 0; i < look.pictureCount && n < ExtrasAttribute.FOG_PICTURE_COUNT; i++) {
            Texture blur = blurs.of(look.pictures[i]);
            if (blur != null) {
                program.setUniformi(picture[n++], context.textureBinder.bind(blur));
            }
        }
        for (; n < ExtrasAttribute.FOG_PICTURE_COUNT; n++) {
            program.setUniformi(picture[n], context.textureBinder.bind(white));
        }
    }

    private void colors(ShaderProgram program, float[] v) {
        for (int i = 0; i < 3; i++) {
            program.setUniformf(gradient[i], colors[i * 3], colors[i * 3 + 1], colors[i * 3 + 2]);
        }
        program.setUniformf(toSun, -v[SUN_DIRECTION], -v[SUN_DIRECTION + 1], -v[SUN_DIRECTION + 2]);
        program.setUniformf(sunColor, v[SUN_COLOR], v[SUN_COLOR + 1], v[SUN_COLOR + 2]);
        program.setUniformf(sunShape, v[SUN_SIZE] * 0.5f * MathUtils.degreesToRadians, v[SUN_GLOW]);
    }
}
