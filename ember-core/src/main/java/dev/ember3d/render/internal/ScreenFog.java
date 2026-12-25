package dev.ember3d.render.internal;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.VertexAttributes;
import com.badlogic.gdx.graphics.g3d.environment.DirectionalLight;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Disposable;
import dev.ember3d.core.Log;
import java.util.List;
import net.mgsx.gltf.scene3d.lights.DirectionalShadowLight;
import net.mgsx.gltf.scene3d.lights.PointLightEx;
import net.mgsx.gltf.scene3d.lights.SpotLightEx;

/**
 * Lit fog on LOW_POLY (F3-167). {@link LitFogCells} fills cells of the view before it is drawn, which is too much for a
 * phone; this works the fog out for each point of a picture a quarter as wide and high, from the depth of the finished
 * one, and lays it over. So see-through things have the fog of what is behind them. Lamps count by their strength, the
 * strongest {@link #LAMPS}; volumes of fog are left out.
 */
final class ScreenFog implements Disposable {

    static final int LAMPS = 8;
    private static final int SUNS = 2;
    /** The picture of the fog is this much smaller, across and up. */
    static final int SMALLER = 4;
    private static final Log LOG = Log.get("render");

    /** {@code GraphicsSettings.litFog}: 0 for none, 1 in one go, from 2 on in steps with the sun's shadow. */
    int level = 1;
    private final float[] v;
    private final GlslAssembler.Sources sources;

    // The view that was drawn last.
    private boolean on;
    private final Matrix4 inverse = new Matrix4();
    private final Vector3 eye = new Vector3();
    private final Vector3 ambient = new Vector3();
    private final float[] suns = new float[SUNS * 4];
    private final float[] sunColors = new float[SUNS * 3];
    final float[] lamps = new float[LAMPS * 4];
    final float[] lampColors = new float[LAMPS * 3];
    private final float[] lampCones = new float[LAMPS * 4];
    private final float[] scores = new float[LAMPS];
    int lampCount;
    private Texture sunMap;
    private final Matrix4 sunMatrix = new Matrix4();
    private float sunShadow;
    private float sunBias;
    private float sunDistance;

    private Mesh triangle;
    private final ShaderProgram[] programs = new ShaderProgram[2];
    private ShaderProgram over;
    private boolean broken;

    ScreenFog(EnvironmentStage stage, GlslAssembler.Sources sources) {
        this.v = stage.look.v;
        this.sources = sources;
    }

    /** Whether the frame needs a picture that it can be laid over; from the environment of the last frame. */
    boolean wanted() {
        return level > 0 && !broken && v[EnvironmentStage.LIT_THICKNESS] > 0f;
    }

    boolean on() {
        return on;
    }

    void none() {
        on = false;
    }

    /** Takes over a view and its lights, right after they were worked out; {@code none} leaves the fog out. */
    void follow(Camera camera, SceneLights lights, boolean none, boolean shadows) {
        on = !none && wanted();
        if (!on) {
            return;
        }
        inverse.set(camera.combined).inv();
        eye.set(camera.position);
        lights.fogAmbient(ambient);
        java.util.Arrays.fill(suns, 0f);
        for (int i = 0; i < Math.min(SUNS, lights.directional.size); i++) {
            DirectionalLight l = lights.directional.get(i);
            float bright = SceneLights.intensity(l);
            float length = Math.max(1e-6f, l.direction.len());
            suns[i * 4] = -l.direction.x / length;
            suns[i * 4 + 1] = -l.direction.y / length;
            suns[i * 4 + 2] = -l.direction.z / length;
            suns[i * 4 + 3] = 1f;
            sunColors[i * 3] = l.color.r * bright;
            sunColors[i * 3 + 1] = l.color.g * bright;
            sunColors[i * 3 + 2] = l.color.b * bright;
        }
        DirectionalShadowLight map = shadows && level > 1 ? lights.shadowLightThisFrame() : null;
        sunShadow = map == null ? 0f : v[EnvironmentStage.SHADOW_STRENGTH];
        if (map != null) {
            sunMap = (Texture) map.getDepthMap().texture;
            sunMatrix.set(map.getProjViewTrans());
            sunBias = 0.001f;
            sunDistance = Math.max(1f, v[EnvironmentStage.SHADOW_DISTANCE]);
        }
        lampCount = 0;
        for (int i = 0; i < lights.points.size; i++) {
            PointLightEx l = lights.points.get(i);
            offer(camera, l.position, lights.pointRanges.get(i), l.color, l.intensity * lights.pointFog(i), null, 0f, 1f);
        }
        for (int i = 0; i < lights.spots.size; i++) {
            SpotLightEx l = lights.spots.get(i);
            offer(camera, l.position, lights.spotRanges.get(i), l.color, l.intensity * lights.spotFog(i), l.direction,
                    l.exponent, l.cutoffAngle);
        }
    }

    private void offer(Camera camera, Vector3 at, float range, Color color, float bright, Vector3 way, float scale,
            float offset) {
        float score = ShadowPlaces.score(bright * Math.max(color.r, Math.max(color.g, color.b)), 1f, range,
                at.dst(eye));
        if (!(score > 0f) || !camera.frustum.sphereInFrustum(at, range)) {
            return;
        }
        int to = lampCount;
        while (to > 0 && scores[to - 1] < score) {
            to--;
        }
        if (to >= LAMPS) {
            return;
        }
        lampCount = Math.min(LAMPS, lampCount + 1);
        int moved = lampCount - 1 - to;
        System.arraycopy(scores, to, scores, to + 1, moved);
        System.arraycopy(lamps, to * 4, lamps, to * 4 + 4, moved * 4);
        System.arraycopy(lampColors, to * 3, lampColors, to * 3 + 3, moved * 3);
        System.arraycopy(lampCones, to * 4, lampCones, to * 4 + 4, moved * 4);
        scores[to] = score;
        lamps[to * 4] = at.x;
        lamps[to * 4 + 1] = at.y;
        lamps[to * 4 + 2] = at.z;
        lamps[to * 4 + 3] = range;
        lampColors[to * 3] = color.r * bright;
        lampColors[to * 3 + 1] = color.g * bright;
        lampColors[to * 3 + 2] = color.b * bright;
        lampCones[to * 4] = way == null ? 0f : way.x * scale;
        lampCones[to * 4 + 1] = way == null ? 0f : way.y * scale;
        lampCones[to * 4 + 2] = way == null ? 0f : way.z * scale;
        lampCones[to * 4 + 3] = way == null ? 1f : offset;
    }

    /** Draws the fog before a depth into {@code to}, which is bound; false when it cannot. */
    boolean draw(Texture depth) {
        int kind = sunShadow > 0f ? 1 : 0;
        if (programs[kind] == null && !broken) {
            programs[kind] = program(kind == 1 ? "#define EMBER_FOG_STEPS\n" : "", "ember/screen_fog.frag");
        }
        ShaderProgram p = programs[kind];
        if (broken) {
            return false;
        }
        p.bind();
        depth.bind(0);
        p.setUniformi("u_depth", 0);
        body(p);
        p.setUniformf("u_emberFogTint", v[EnvironmentStage.LIT_COLOR], v[EnvironmentStage.LIT_COLOR + 1],
                v[EnvironmentStage.LIT_COLOR + 2]);
        p.setUniformf("u_emberFogAmbient", ambient);
        p.setUniformf("u_emberFogForward", Math.max(0f, Math.min(0.9f, v[EnvironmentStage.LIT_FORWARD])));
        p.setUniform4fv("u_emberFogSunWay[0]", suns, 0, suns.length);
        p.setUniform3fv("u_emberFogSunColor[0]", sunColors, 0, sunColors.length);
        p.setUniformi("u_emberFogLamps", lampCount);
        if (lampCount > 0) {
            p.setUniform4fv("u_emberFogLamp[0]", lamps, 0, lampCount * 4);
            p.setUniform3fv("u_emberFogLampColor[0]", lampColors, 0, lampCount * 3);
            p.setUniform4fv("u_emberFogLampCone[0]", lampCones, 0, lampCount * 4);
        }
        if (kind == 1) {
            sunMap.bind(1);
            p.setUniformi("u_emberFogSunMap", 1);
            p.setUniformMatrix("u_emberFogSunMatrix", sunMatrix);
            p.setUniformf("u_emberFogSunShadow", sunShadow, sunBias, sunDistance);
        }
        triangle().render(p, GL20.GL_TRIANGLES);
        Gdx.gl.glActiveTexture(GL20.GL_TEXTURE0);
        return true;
    }

    /** Lays the fog over a picture as on the screen, into the target that is bound. */
    boolean over(Texture picture, Texture fog, Texture depth) {
        if (over == null && !broken) {
            over = program("", "ember/fog_over.frag");
        }
        if (broken) {
            return false;
        }
        over.bind();
        picture.bind(0);
        over.setUniformi("u_source", 0);
        laid(over, fog, depth, 1);
        triangle().render(over, GL20.GL_TRIANGLES);
        Gdx.gl.glActiveTexture(GL20.GL_TEXTURE0);
        return true;
    }

    /** For a shader with {@code ember/fog_over.glsl}: the fog's picture and the depth, in two units from this one on. */
    void laid(ShaderProgram p, Texture fog, Texture depth, int unit) {
        body(p);
        fog.bind(unit);
        p.setUniformi("u_emberFogPicture", unit);
        depth.bind(unit + 1);
        p.setUniformi("u_emberFogBehind", unit + 1);
        p.setUniformf("u_emberFogOver", 1f / fog.getWidth(), 1f / fog.getHeight(), 1f, 0f);
    }

    private void body(ShaderProgram p) {
        p.setUniformMatrix("u_emberFogInverse", inverse);
        p.setUniformf("u_emberFogEye", eye);
        p.setUniformf("u_emberFogBody", v[EnvironmentStage.LIT_THICKNESS],
                1.0986f / Math.max(0.01f, v[EnvironmentStage.LIT_HEIGHT]), v[EnvironmentStage.LIT_TOP],
                Math.max(1f, v[EnvironmentStage.LIT_DISTANCE]));
    }

    private Mesh triangle() {
        if (triangle == null) {
            triangle = new Mesh(true, 3, 0, new VertexAttribute(VertexAttributes.Usage.Position, 2, "a_position"));
            triangle.setVertices(new float[] {-1f, -1f, 3f, -1f, -1f, 3f});
        }
        return triangle;
    }

    private ShaderProgram program(String defines, String fragment) {
        String prefix = Glsl.versionPrefix() + defines;
        ShaderProgram p = new ShaderProgram(
                prefix + GlslAssembler.assemble(GlslAssembler.header(true, List.of()), "ember/post.vert", sources).text,
                prefix + GlslAssembler.assemble(GlslAssembler.header(false, List.of()), fragment, sources).text);
        if (!p.isCompiled()) {
            broken = true;
            LOG.error("The shader " + fragment + " does not compile; there is no lit fog:\n" + p.getLog());
        }
        return p;
    }

    @Override
    public void dispose() {
        on = false;
        for (int i = 0; i < programs.length; i++) {
            if (programs[i] != null) {
                programs[i].dispose();
                programs[i] = null;
            }
        }
        if (over != null) {
            over.dispose();
            over = null;
        }
        if (triangle != null) {
            triangle.dispose();
            triangle = null;
        }
    }
}
