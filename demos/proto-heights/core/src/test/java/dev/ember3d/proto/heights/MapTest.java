package dev.ember3d.proto.heights;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.ecs.Transform;
import dev.ember3d.physics.CastHit;
import dev.ember3d.proto.heights.component.LedgeEdge;
import dev.ember3d.proto.heights.component.Target;
import dev.ember3d.proto.heights.scene.HeightsScene;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The area comes from its map alone, loaded strictly, with the heights F3-075 asks for (criterion 5). */
class MapTest {

    private final HeadlessArea area;
    private final CastHit hit = new CastHit();

    MapTest() throws Exception {
        area = new HeadlessArea();
    }

    @AfterEach
    void close() {
        area.close();
    }

    @Test
    void theMapLoadsWithASpawnPointAndEightTargets() {
        assertThat(area.level.problems()).isEmpty();
        assertThat(area.level.spawnPoints(HeightsScene.PLAYER_SPAWN, new IntArray()).size).isEqualTo(1);
        IntArray targets = area.world.family(Target.class).entities();
        assertThat(targets.size).isEqualTo(8);
        for (int i = 0; i < targets.size; i++) {
            assertThat(area.physics.hasBody(targets.get(i))).isTrue();
        }
    }

    @Test
    void theGroundHasEveryHeightOfTheSpec() {
        assertThat(groundAt(0f, -16f)).isCloseTo(0f, within(0.01f));
        assertThat(groundAt(11f, 11f)).as("terrace").isCloseTo(2f, within(0.01f));
        assertThat(groundAt(-13f, -15f)).as("ledge").isCloseTo(3.5f, within(0.01f));
        assertThat(groundAt(-8.7f, -13.1f)).as("crate").isCloseTo(1.8f, within(0.01f));
        assertThat(groundAt(-15f, 7.5f)).as("pit").isCloseTo(-4f, within(0.01f));
        assertThat(groundAt(15f, -8f)).as("step").isCloseTo(1f, within(0.01f));
        assertThat(groundAt(2f, -2f)).as("lookout").isCloseTo(2f, within(0.01f));
        assertThat(groundAt(9.5f, 1f)).as("middle of the south ramp").isCloseTo(1f, within(0.05f));
        assertThat(groundAt(-2f, -4f)).as("middle of the slope").isGreaterThan(0.5f).isLessThan(1.5f);
        assertThat(hit.normal.y).as("the slope is 25 degrees").isCloseTo((float) Math.cos(Math.toRadians(25)),
                within(0.01f));
    }

    @Test
    void everyTargetStandsOnGround() {
        IntArray targets = area.world.family(Target.class).entities();
        for (int i = 0; i < targets.size; i++) {
            Vector3 feet = area.world.get(targets.get(i), Transform.class).position;
            assertThat(groundAt(feet.x + 0.6f, feet.z)).as(area.world.name(targets.get(i)))
                    .isCloseTo(feet.y, within(0.01f));
        }
    }

    @Test
    void theLedgeEdgesMarkDropsOfMoreThanHalfAMetre() {
        IntArray edges = area.world.family(LedgeEdge.class).entities();
        assertThat(edges.size).isGreaterThanOrEqualTo(20);
        for (int i = 0; i < edges.size; i++) {
            assertThat(area.world.get(edges.get(i), LedgeEdge.class).drop).isGreaterThan(0.5f);
        }
    }

    private float groundAt(float x, float z) {
        assertThat(area.physics.raycast(new Vector3(x, 20f, z), new Vector3(0f, -1f, 0f), 40f, ~0, -1, hit))
                .as("ground at " + x + ", " + z).isTrue();
        return hit.point.y;
    }
}
