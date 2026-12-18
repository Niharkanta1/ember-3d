package dev.ember3d.proto.heights;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.ecs.World;
import dev.ember3d.proto.heights.aim.HeightSnap;
import dev.ember3d.proto.heights.component.Target;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** A stick snaps to a standing target on another height that the gun can see, within the cone and range (F3-075). */
class HeightSnapTest {

    private final HeadlessArea area;
    private final HeightSnap snap;
    private final Vector3 chest = new Vector3();

    HeightSnapTest() throws Exception {
        area = new HeadlessArea();
        snap = new HeightSnap(area.world, area.physics);
    }

    @AfterEach
    void close() {
        area.close();
    }

    @Test
    void aTargetAboveInTheConeAndInSightIsChosen() {
        int target = snap.find(new Vector3(2.5f, 1f, -15f), 0.2f, 1f, World.NONE, chest);
        assertThat(target).isEqualTo(area.find("target-lookout"));
        assertThat(chest.y).isCloseTo(2f + HeightSnap.CHEST, within(0.001f));
    }

    @Test
    void aTargetBehindTheLipOfItsLedgeIsNotChosen() {
        assertThat(snap.find(new Vector3(2.5f, 1f, -9f), 0f, 1f, World.NONE, chest)).isEqualTo(World.NONE);
    }

    @Test
    void aTargetOutsideTheConeIsNotChosen() {
        assertThat(snap.find(new Vector3(2.5f, 1f, -15f), 1f, 0f, World.NONE, chest)).isEqualTo(World.NONE);
    }

    @Test
    void aFallenTargetIsNotChosen() {
        area.world.get(area.find("target-lookout"), Target.class).downLeft = 1f;
        assertThat(snap.find(new Vector3(2.5f, 1f, -15f), 0.2f, 1f, World.NONE, chest)).isEqualTo(World.NONE);
    }
}
