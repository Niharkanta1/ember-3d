package dev.ember3d.proto.heights;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
import dev.ember3d.ecs.World;
import dev.ember3d.proto.heights.aim.PointerAim;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The pointer aims at what is under it: the ground on any height, or a target (F3-075). */
class PointerAimTest {

    private final HeadlessArea area;
    private final PointerAim aim;
    private final Vector3 point = new Vector3();

    PointerAimTest() throws Exception {
        area = new HeadlessArea();
        aim = new PointerAim(area.physics);
    }

    @AfterEach
    void close() {
        area.close();
    }

    @Test
    void aRayFromAboveFindsTheTerraceAtItsHeight() {
        int entity = aim.find(new Ray(new Vector3(11f, 20f, 6f), new Vector3(0.1f, -1f, 0.3f).nor()), World.NONE,
                point);
        assertThat(area.world.name(entity)).isEqualTo("terrace");
        assertThat(point.y).isCloseTo(2f, within(0.01f));
    }

    @Test
    void aRayOverTheTerraceEdgeFindsTheTargetOnIt() {
        int entity = aim.find(new Ray(new Vector3(9f, 3.2f, 0f), new Vector3(0f, 0f, 1f)), World.NONE, point);
        assertThat(entity).isEqualTo(area.find("target-terrace-1"));
        assertThat(point.z).isCloseTo(10f - 0.35f, within(0.02f));
    }

    @Test
    void aRayIntoTheSkyFindsNothingAndLeavesThePoint() {
        point.set(1f, 2f, 3f);
        assertThat(aim.find(new Ray(new Vector3(0f, 5f, 0f), new Vector3(0f, 1f, 0f)), World.NONE, point))
                .isEqualTo(World.NONE);
        assertThat(point).isEqualTo(new Vector3(1f, 2f, 3f));
    }
}
