package dev.ember3d.kit.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import dev.ember3d.ecs.Transform;
import dev.ember3d.kit.common.Health;
import org.junit.jupiter.api.Test;

/** Swarm steering (F3-030), criterion 5. Swarmers run at 4 m/s. */
class SwarmSystemTest extends AiTestBase {

    static final float EPS = 1e-3f;

    @Test
    void anAwareSwarmerReachesItsTargetAroundAWallAlongTheSharedField() {
        wall(0f, 0f, 6f, 0.3f);   // x from -6 to 6 across the room at z = 0
        buildGrid();
        int player = player(9f, -6f);   // first in plain sight
        int a = swarmer(0f, -6f);
        int b = swarmer(-2f, -7f);
        senses(a).memorySeconds = 100f;
        senses(b).memorySeconds = 100f;
        frames(7);
        assertThat(senses(a).seeing).isTrue();
        transform(player).teleport(0f, 0f, 6f);   // now behind the wall, out of sight: remembered
        frames(7);
        assertThat(senses(a).seeing).isFalse();
        assertThat(senses(a).aware).isTrue();

        float closest = Float.MAX_VALUE;
        for (int i = 0; i < 600 && closest > 1f; i++) {
            frames(1);
            Transform t = transform(a);
            float ox = Math.max(0f, Math.abs(t.position.x) - 6f);   // distance from the wall box
            float oz = Math.max(0f, Math.abs(t.position.z) - 0.3f);
            assertThat((float) Math.sqrt(ox * ox + oz * oz)).as("clearance at %s", t.position)
                    .isGreaterThan(0.38f);
            closest = distance(a, player);
        }
        assertThat(closest).isLessThan(1f);
        assertThat(swarm.fields()).isEqualTo(1);   // one field for both swarmers
        frames(120);
        assertThat(distance(b, player)).isLessThan(2f);
    }

    @Test
    void itGoesStraightWhenCloseStopsAtTheStopDistanceAndFacesTheTarget() {
        buildGrid();
        int player = player(0f, 8f);
        int e = swarmer(0.3f, 0f);
        world.get(e, Swarm.class).stopDistance = 3f;
        frames(240);
        assertThat(distance(e, player)).isCloseTo(3f, within(0.1f));
        assertThat(intent(e).moveX).isZero();
        assertThat(intent(e).moveZ).isZero();
        assertThat(intent(e).faceZ).isGreaterThan(0.99f);
        assertThat(transform(e).position.x).isCloseTo(0.3f, within(0.05f));   // straight on, not along cell centres
    }

    @Test
    void separationKeepsSwarmersApart() {
        buildGrid();
        player(0f, 6f);
        int[] s = {swarmer(-0.85f, 0f), swarmer(0f, 0f), swarmer(0.85f, 0f)};
        for (int e : s) {
            Swarm sw = world.get(e, Swarm.class);
            sw.stopDistance = 8f;   // all stopped: only separation moves them
            sw.separation = 2f;
            sw.separationWeight = 0f;
        }
        frames(120);
        assertThat(distance(s[0], s[1])).isCloseTo(0.85f, within(EPS));
        for (int e : s) {
            world.get(e, Swarm.class).separationWeight = 1.5f;
        }
        frames(180);
        assertThat(distance(s[0], s[1])).isGreaterThan(1.6f);
        assertThat(distance(s[1], s[2])).isGreaterThan(1.6f);
        assertThat(transform(s[1]).position.x).isCloseTo(0f, within(0.05f));   // pushed evenly
    }

    @Test
    void itStandsWhenUnawareOrInactiveAndADeadTargetsFieldIsDropped() {
        wall(0f, 0f, 6f, 0.3f);
        buildGrid();
        int e = swarmer(0f, -4f);
        frames(30);
        assertThat(transform(e).position.z).isCloseTo(-4f, within(EPS));   // nothing to hunt
        int player = player(8f, -3f);   // in sight
        world.get(e, Swarm.class).active = false;
        frames(30);
        assertThat(senses(e).seeing).isTrue();
        assertThat(intent(e).moveX).isZero();
        assertThat(transform(e).position.z).isCloseTo(-4f, within(EPS));

        world.get(e, Swarm.class).active = true;
        transform(player).teleport(0f, 0f, 4f);   // behind the wall: followed along a field
        frames(30);
        assertThat(swarm.fields()).isEqualTo(1);
        world.get(player, Health.class).dead = true;
        frames(1);
        assertThat(swarm.fields()).isZero();
        assertThat(intent(e).moveX).isZero();
        assertThat(intent(e).moveZ).isZero();
    }

    @Test
    void aSwarmerOutsideTheGridDoesNotMove() {
        int east = world.family(dev.ember3d.collision.Collider.class).entities().get(0);
        assertThat(transform(east).position.x).isEqualTo(10.5f);
        world.destroy(east);   // open the room to the east
        buildGrid();
        int player = player(9f, 0f);
        int e = swarmer(14f, 0f);   // outside the grid (x up to 10), 5 m away: beyond the direct distance
        frames(60);
        assertThat(senses(e).seeing).isTrue();
        assertThat(intent(e).moveX).isZero();
        assertThat(transform(e).position.x).isCloseTo(14f, within(EPS));
        assertThat(world.isAlive(player)).isTrue();
    }

    @Test
    void oneOnAClosedCellGoesBackOntoTheGridAndOnItsWay() {
        wall(0f, 0f, 0.5f, 3f);
        buildGrid();
        int player = player(4f, 0f);
        int e = swarmer(-0.95f, 0.1f);   // beside the wall, in a cell closed for the bodies' radius
        assertThat(grid.isWalkable(grid.cellX(-0.95f), grid.cellZ(0.1f))).isFalse();
        senses(e).aware = true;
        senses(e).target = player;
        senses(e).memorySeconds = 30f;
        frames(240);
        assertThat(distance(e, player)).isLessThan(1.5f);
    }

    @Test
    void spreadFieldsLeadTheSameWayAfterAMomentAndAreMadeOnceInHalfASecond() {
        swarm.spreadFields();
        wall(0f, 0f, 0.5f, 6f);
        buildGrid();
        int player = player(5f, 0f);
        int e = swarmer(-5f, 0f);
        senses(e).aware = true;
        senses(e).target = player;
        senses(e).memorySeconds = 30f;
        frames(1);
        assertThat(intent(e).moveX).as("its way is not made yet").isZero();
        frames(420);
        assertThat(distance(e, player)).isLessThan(1.5f);
    }
}
