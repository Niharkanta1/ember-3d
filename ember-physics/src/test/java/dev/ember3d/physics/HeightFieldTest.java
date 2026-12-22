package dev.ember3d.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.ecs.Transform;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

/** Ground as a height field: rays, rest, walking, the inside, edges and mistakes (F3-076). */
class HeightFieldTest {

    /** Samples per side of the test grounds: 16 m at 0.5 m. */
    private static final int N = 33;
    private static final float CELL = 0.5f;
    /** Where the grids' corner is put, so the ground runs from -8 to 8. */
    private static final float CORNER = -8f;

    private final CastHit hit = new CastHit();
    private final Vector3 down = new Vector3(0f, -1f, 0f);

    /** Gentle waves of up to 0.6 m. */
    private static float wave(int x, int z) {
        return 0.6f * (float) StrictMath.sin(x * 0.35) * (float) StrictMath.cos(z * 0.27);
    }

    private static float[] heights(int n, HeightRule rule) {
        float[] out = new float[n * n];
        for (int z = 0; z < n; z++) {
            for (int x = 0; x < n; x++) {
                out[z * n + x] = rule.at(x, z);
            }
        }
        return out;
    }

    private interface HeightRule {
        float at(int x, int z);
    }

    private static int ground(Scene scene, float[] heights, int n) {
        return scene.add(new RigidBody().heightField(heights, n, CELL), CORNER, 0f, CORNER);
    }

    /** The ground's height between samples, on either of the two triangles a cell can be cut into. */
    private static boolean onATriangle(float[] h, int n, float x, float z, float y, float tolerance) {
        int i = (int) Math.floor(x);
        int j = (int) Math.floor(z);
        float fx = x - i;
        float fz = z - j;
        float h00 = h[j * n + i];
        float h10 = h[j * n + i + 1];
        float h01 = h[(j + 1) * n + i];
        float h11 = h[(j + 1) * n + i + 1];
        // Diagonal from (0,0) to (1,1).
        float a = fx >= fz ? h00 + fx * (h10 - h00) + fz * (h11 - h10) : h00 + fz * (h01 - h00) + fx * (h11 - h01);
        // Diagonal from (1,0) to (0,1).
        float b = fx + fz <= 1f ? h00 + fx * (h10 - h00) + fz * (h01 - h00)
                : h11 + (1f - fx) * (h01 - h11) + (1f - fz) * (h10 - h11);
        return Math.abs(y - a) <= tolerance || Math.abs(y - b) <= tolerance;
    }

    @Test
    void raysMeetTheTriangleUnderThemAtAndBetweenSamples() {
        float[] h = heights(N, HeightFieldTest::wave);
        try (Scene scene = new Scene()) {
            int ground = ground(scene, h, N);
            scene.steps(1);
            assertThat(scene.physics.hasBody(ground)).isTrue();
            float worst = 0f;
            for (int z = 0; z < N - 1; z++) {
                for (int x = 0; x < N - 1; x++) {
                    for (float[] at : new float[][] {{0f, 0f}, {0.5f, 0.5f}, {0.25f, 0.7f}}) {
                        float gx = x + at[0];
                        float gz = z + at[1];
                        Vector3 from = new Vector3(CORNER + gx * CELL, 5f, CORNER + gz * CELL);
                        assertThat(scene.physics.raycast(from, down, 20f, ~0, hit)).as("ray at " + from).isTrue();
                        assertThat(hit.entity).isEqualTo(ground);
                        float y = hit.point.y;
                        assertThat(onATriangle(h, N, gx, gz, y, 0.001f)).as("height at " + from + ": " + y).isTrue();
                        if (at[0] == 0f) {
                            worst = Math.max(worst, Math.abs(y - h[z * N + x]));
                        }
                    }
                }
            }
            assertThat(worst).as("at the samples").isLessThan(0.001f);
        }
    }

    @Test
    void castsAndOverlapsMeetIt() {
        float[] h = heights(N, (x, z) -> 0f);
        try (Scene scene = new Scene()) {
            int ground = ground(scene, h, N);
            scene.steps(1);
            assertThat(scene.physics.sphereCast(new Vector3(0f, 3f, 0f), 0.5f, down, 10f, ~0, -1, hit)).isTrue();
            assertThat(hit.entity).isEqualTo(ground);
            assertThat(hit.distance).isCloseTo(2.5f, within(0.01f));
            com.badlogic.gdx.utils.IntArray found = new com.badlogic.gdx.utils.IntArray();
            assertThat(scene.physics.overlapSphere(new Vector3(1f, 0.2f, 1f), 0.5f, ~0, found)).isEqualTo(1);
            assertThat(found.first()).isEqualTo(ground);
        }
    }

    @Test
    void bodiesComeToRestAndSleep() {
        float[] h = heights(N, HeightFieldTest::wave);
        try (Scene scene = new Scene()) {
            ground(scene, h, N);
            RigidBody log = new RigidBody();
            log.type = RigidBody.Type.DYNAMIC;
            log.shape = RigidBody.Shape.CYLINDER;
            log.radius = 0.2f;
            log.height = 1.2f;
            int[] bodies = {scene.add(Scene.crate(), -3f, 1.5f, 2f), scene.add(Scene.hull(), 2f, 1.5f, -1f),
                    scene.add(log, 4f, 1.5f, 4f), scene.add(Scene.box(RigidBody.Type.DYNAMIC, 0.5f, 0.2f, 0.4f),
                    -5f, 1.5f, -5f)};
            scene.seconds(3f);
            assertThat(scene.physics.awakeCount()).as("asleep within 3 s").isZero();
            for (int body : bodies) {
                Vector3 p = scene.at(body).position;
                assertThat(p.y).as("above the ground").isGreaterThan(-0.7f).isLessThan(1f);
                assertThat(Math.abs(p.x)).isLessThan(8f);
                assertThat(Math.abs(p.z)).isLessThan(8f);
            }
        }
    }

    @Test
    void capsulesWalkUpWhatTheyMayAndAreStoppedByCliffs() {
        for (float degrees : new float[] {30f, 45f, 60f}) {
            float rise = CELL * MathUtils.sinDeg(degrees) / MathUtils.cosDeg(degrees);
            float[] h = heights(N, (x, z) -> Math.max(0f, x - 8) * rise);   // flat for 4 m, then the slope
            try (Scene scene = new Scene()) {
                ground(scene, h, N);
                int walker = scene.world.create();
                scene.world.add(walker, new Transform()).teleport(-6f, 0.05f, 0f);
                scene.world.add(walker, new CapsuleBody());
                CapsuleMove out = new CapsuleMove();
                Vector3 velocity = new Vector3();
                for (int i = 0; i < 360; i++) {
                    velocity.set(3f, out.grounded ? 0f : -5f, 0f);
                    scene.physics.moveCapsule(walker, velocity, true, Scene.STEP, out);
                    scene.steps(1);
                }
                float y = scene.at(walker).position.y;
                if (degrees < 50f) {
                    assertThat(y).as("up " + degrees + " degrees").isGreaterThan(2f);
                } else {
                    assertThat(y).as("stopped by " + degrees + " degrees").isLessThan(0.6f);
                }
            }
        }
    }

    @Test
    void aSmallBodyJustUnderTheSurfaceIsPushedBackUp() {
        float[] h = heights(N, (x, z) -> 0f);
        try (Scene scene = new Scene()) {
            ground(scene, h, N);
            int pebble = scene.add(Scene.ball(0.1f), 0f, -0.3f, 0f);
            scene.steps(1);
            float after1 = scene.at(pebble).position.y;
            scene.seconds(1f);
            assertThat(scene.at(pebble).position.y).as("one step: " + after1).isGreaterThan(0f);
        }
    }

    @Test
    void oddSizesAreFilledOutWithoutGroundBeyondTheEdge() {
        int n = 31;   // not a multiple of the library's block size
        float[] h = heights(n, (x, z) -> 1f);
        try (Scene scene = new Scene()) {
            ground(scene, h, n);
            scene.steps(1);
            float edge = CORNER + (n - 1) * CELL;   // 7 m
            assertThat(scene.physics.raycast(new Vector3(edge - 0.2f, 5f, 0f), down, 20f, ~0, hit)).isTrue();
            assertThat(hit.point.y).isCloseTo(1f, within(0.001f));
            assertThat(scene.physics.raycast(new Vector3(edge + 0.3f, 5f, 0f), down, 20f, ~0, hit))
                    .as("no ground past the last sample").isFalse();
        }
    }

    @Test
    void mistakesAreNamed() {
        assertThat(rejected(b -> b.heightField(new float[4000], 65, 0.5f))).contains("4000 heights is not 65 x 65");
        assertThat(rejected(b -> {
            b.heightField(new float[4], 2, 0.5f);
            b.type = RigidBody.Type.DYNAMIC;
        })).contains("only STATIC bodies");
        assertThat(rejected(b -> b.heightField(new float[1], 1, 0.5f))).contains("at least 2");
        assertThat(rejected(b -> b.heightField(new float[4], 2, 0f))).contains("cellSize");
        assertThat(rejected(b -> b.heightField(new float[] {0f, Float.POSITIVE_INFINITY, 0f, 0f}, 2, 0.5f)))
                .contains("heights[1] is Infinity");
        assertThat(rejected(b -> {
            b.heightField(new float[4], 2, 0.5f);
            b.trigger = true;
        })).contains("not for a trigger");
        assertThat(rejected(b -> {
            b.shape = RigidBody.Shape.CYLINDER;
            b.height = 0.03f;
        })).contains("CYLINDER needs more than");
    }

    private static String rejected(Consumer<RigidBody> change) {
        try (Scene scene = new Scene(); LogCapture log = LogCapture.start()) {
            RigidBody body = Scene.crate();
            change.accept(body);
            int entity = scene.add(body, 0f, 0f, 0f);
            scene.steps(2);
            assertThat(scene.physics.hasBody(entity)).isFalse();
            assertThat(log.messages()).hasSize(1);
            return log.messages().get(0);
        }
    }
}
