package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.EnvironmentArea;
import dev.ember3d.render.Model;
import dev.ember3d.render.PointLight;
import dev.ember3d.render.SpotLight;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The dots of lights and areas, and how many lights reach an object (F3-124). */
class LightsTest {

    private final World world = new World(true);

    private int at(float x, float y, float z) {
        int e = world.create();
        world.add(e, new Transform()).teleport(x, y, z);
        return e;
    }

    private PointLight point(float x, float range) {
        PointLight light = world.add(at(x, 0f, 0f), new PointLight());
        light.range = range;
        return light;
    }

    private static Vector3 dot(ShapeHandles.Dot d) {
        return d.at();
    }

    @Test
    void aPointLightsDotsAreAtItsRange() {
        point(1f, 5f);
        List<ShapeHandles.Dot> dots = ShapeHandles.of(world, world.family(PointLight.class).entities().get(0));
        assertThat(dots).hasSize(2);
        assertThat(dot(dots.get(0))).isEqualTo(new Vector3(6f, 0f, 0f));
        assertThat(dots.get(0).value().of(7.12345f).asDouble()).isEqualTo(7.123);
        assertThat(dots.get(0).value().of(-3f).asFloat()).as("never nothing").isEqualTo(0.1f);
    }

    @Test
    void aSpotLightsAnglesComeFromTheRimOfItsCone() {
        int e = at(0f, 4f, 0f);
        SpotLight spot = world.add(e, new SpotLight());
        spot.range = 10f;
        spot.innerAngle = 20f;
        spot.outerAngle = 45f;
        List<ShapeHandles.Dot> dots = ShapeHandles.of(world, e);
        assertThat(dots).extracting(ShapeHandles.Dot::field).containsExactly("range", "outerAngle", "innerAngle");
        assertThat(dots.get(1).distance()).isEqualTo(10f, within(1e-3f));
        assertThat(dots.get(1).value().of(10f).asFloat()).isEqualTo(45f, within(0.05f));
        assertThat(dots.get(1).value().of(0f).asFloat()).as("not inside the inner one").isEqualTo(20f);
        assertThat(dots.get(2).value().of(1000f).asFloat()).as("not outside the outer one").isEqualTo(45f);
    }

    @Test
    void anAreasSidesAreDraggedInItsOwnScale() {
        int e = at(0f, 0f, 0f);
        EnvironmentArea area = world.add(e, new EnvironmentArea());
        area.halfSize.set(4f, 2f, 1f);
        world.get(e, Transform.class).scale.set(2f, 1f, 1f);
        List<ShapeHandles.Dot> dots = ShapeHandles.of(world, e);
        assertThat(dots).hasSize(6);
        assertThat(dot(dots.get(0)).x).isEqualTo(8f, within(1e-4f));
        assertThat(dot(dots.get(1)).x).isEqualTo(-8f, within(1e-4f));
        float[] now = dots.get(0).value().of(10f).asFloatArray();
        assertThat(now).containsExactly(5f, 2f, 1f);
    }

    @Test
    void aRayFindsThePlaceOnALine() {
        Ray down = new Ray(new Vector3(3f, 10f, 1f), new Vector3(0f, -1f, 0f));
        assertThat(ShapeHandles.nearest(Vector3.Zero, Vector3.X, down)).isEqualTo(3f, within(1e-4f));
        assertThat(ShapeHandles.nearest(new Vector3(1f, 0f, 0f), new Vector3(-1f, 0f, 0f), down))
                .isEqualTo(-2f, within(1e-4f));
        assertThat(ShapeHandles.nearest(Vector3.Zero, Vector3.Y, down)).as("along the ray").isZero();
    }

    @Test
    void theObjectLitByMostIsFound() {
        int near = at(0f, 0f, 0f);
        world.add(near, new Model("model.a"));
        int far = at(20f, 0f, 0f);
        world.add(far, new Model("model.a"));
        point(3f, 3f);
        point(4f, 3f);     // to 1.0, and the box's ball reaches 1.7
        point(18f, 1f);
        point(1f, 5f).intensity = 0f;
        LightCount count = LightCount.of(world, (e, box) -> {
            Vector3 p = world.transforms().getWorldPosition(e, new Vector3());
            box.set(new Vector3(p).sub(1f), new Vector3(p).add(1f));
            return true;
        });
        assertThat(count.allPoints()).isEqualTo(4);
        assertThat(count.points()).isEqualTo(2);
        assertThat(count.pointsOn()).isEqualTo(near);
        assertThat(count.spots()).isZero();
        assertThat(count.any()).isTrue();
    }
}
