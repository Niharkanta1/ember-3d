package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.camera.ViewModel;
import dev.ember3d.camera.ViewSight;
import dev.ember3d.ecs.World;
import org.junit.jupiter.api.Test;

/** F3-163: the dots of a weapon in the prefab editor say what its component has, and move the eye as they are dragged. */
class HeldShapesTest {

    private final World world = new World(true);
    private final int gun = world.create();
    private final ViewModel model = world.add(gun, new ViewModel());

    private static Vector3 numbers(JsonValue v) {
        return new Vector3(v.getFloat(0), v.getFloat(1), v.getFloat(2));
    }

    private Vector3 field(ShapeHandles.Dot dot, ViewSight s) {
        return switch (dot.component() + "." + dot.field()) {
            case "ViewModel.hip" -> model.hip;
            case "ViewModel.sight" -> model.sight;
            case "ViewModel.muzzle" -> model.muzzle;
            case "ViewSight.place" -> s.place;
            case "ViewSight.front" -> s.front;
            default -> throw new AssertionError(dot.field());
        };
    }

    @Test
    void aDotThatIsNotMovedChangesNothing() {
        ViewSight sight = world.add(gun, new ViewSight());
        for (ShapeHandles.Dot dot : HeldShapes.dots(world, gun)) {
            JsonValue v = dot.value().of(dot.distance());
            if (dot.field().equals("eyeDistance")) {
                assertThat(v.asFloat()).isCloseTo(sight.eyeDistance, within(1e-4f));
            } else {
                assertThat(numbers(v).dst(field(dot, sight))).as(dot.field()).isLessThan(2e-4f);
            }
        }
        assertThat(HeldShapes.dots(world, gun)).hasSize(13);
    }

    @Test
    void draggingTheEyeMovesItThatWay() {
        for (ShapeHandles.Dot dot : HeldShapes.dots(world, gun)) {
            boolean aimed = dot.field().equals("sight");
            if (!aimed && !dot.field().equals("hip")) {
                continue;
            }
            Vector3 before = HeldShapes.eye(world, gun, aimed);
            Vector3 kept = new Vector3(field(dot, null));
            field(dot, null).set(numbers(dot.value().of(dot.distance() + 0.1f)));
            Vector3 moved = HeldShapes.eye(world, gun, aimed).sub(before);
            assertThat(moved.dst(new Vector3(dot.along()).scl(0.1f))).isLessThan(5e-4f);
            field(dot, null).set(kept);
        }
    }

    @Test
    void behindTheSightTheEyeLooksThroughIt() {
        ViewSight sight = world.add(gun, new ViewSight());
        sight.place.set(0f, 0.11f, -0.1f);
        sight.eyeDistance = 0.2f;
        assertThat(HeldShapes.eye(world, gun, true).dst(0f, 0.11f, -0.3f)).isLessThan(1e-5f);
    }
}
