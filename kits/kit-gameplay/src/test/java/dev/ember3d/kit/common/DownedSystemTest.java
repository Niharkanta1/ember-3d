package dev.ember3d.kit.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.testing.Garbage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Going down and being helped up (F3-182). */
class DownedSystemTest extends KitTestBase {

    private int hero;
    private int friend;
    private Downed down;
    private DownedSystem system;

    @BeforeEach
    void setUp() {
        system = new DownedSystem(world, events);
        world.addSystem(system);
        for (Class<?> type : new Class<?>[] {WentDown.class, StoodUp.class, HelpTooLate.class}) {
            events.onGlobal(type, seen::add);
        }
        hero = person(0f, 1);
        friend = person(5f, 1);
        down = world.get(hero, Downed.class);
        frames(2);
    }

    private int person(float x, int team) {
        int e = target(x, 0f, team);
        world.get(e, Health.class).max = 9;
        world.add(e, new Downed());
        world.add(e, new Intent());
        return e;
    }

    private void fall(int entity) {
        health.kill(entity, World.NONE);
        frames(1);
    }

    private void stand(int entity, float x) {
        world.get(entity, Transform.class).teleport(x, 0f, 0f);
    }

    @Test
    void itLiesAndDoesNothingUntilItIsTooLate() {
        fall(hero);
        assertThat(down.down).isTrue();
        assertThat(count(WentDown.class)).isEqualTo(1);
        Intent in = world.get(hero, Intent.class);
        in.moveX = 1f;
        in.firing = true;
        frames(1);
        assertThat(in.moveX).isZero();
        assertThat(in.firing).isFalse();
        frames(18 * 60);
        assertThat(down.left).isCloseTo(2f, within(0.1f));
        frames(3 * 60);
        assertThat(count(HelpTooLate.class)).isEqualTo(1);
        stand(friend, 1f);
        frames(5 * 60);
        assertThat(down.down).as("nobody can help any more").isTrue();
        system.standUp(hero, 0.5f);
        assertThat(down.down).isFalse();
        assertThat(world.get(hero, Health.class).current).isEqualTo(5);
    }

    @Test
    void aFriendWhoStandsBesideItHelpsItUp() {
        fall(hero);
        stand(friend, 1f);
        frames(60);
        assertThat(down.helper).isEqualTo(friend);
        float left = down.left;
        frames(60);
        assertThat(down.left).as("time does not pass meanwhile").isEqualTo(left);
        assertThat(down.helped).isBetween(0.5f, 0.8f);
        frames(80);
        assertThat(down.down).isFalse();
        Health h = world.get(hero, Health.class);
        assertThat(h.dead).isFalse();
        assertThat(h.current).isEqualTo(3);
        assertThat(health.damage(hero, 1, World.NONE, 0f, 0f, 0f)).as("safe for a moment").isFalse();
        events.flush();
        assertThat(seen).contains(new StoodUp(hero, friend));
    }

    @Test
    void helpGoesBackWhenTheFriendLeavesAndWalkingPastIsNoHelp() {
        fall(hero);
        stand(friend, 1f);
        frames(92);
        assertThat(down.helped).isCloseTo(0.5f, within(0.05f));
        stand(friend, 5f);
        frames(45);
        assertThat(down.helped).isCloseTo(0.25f, within(0.05f));
        for (int i = 0; i < 120; i++) {
            stand(friend, i % 2 == 0 ? 0.9f : 1.1f);
            frames(1);
        }
        assertThat(down.helped).isZero();
    }

    @Test
    void neitherEnemiesNorWhoLiesHelp() {
        stand(friend, 1f);
        int enemy = person(-1f, 2);
        frames(2);
        fall(friend);
        fall(hero);
        frames(60);
        assertThat(down.helper).isEqualTo(World.NONE);
        assertThat(world.get(friend, Downed.class).helper).isEqualTo(World.NONE);
        IntArray people = new IntArray(new int[] {hero, friend, enemy});
        assertThat(DownedSystem.standing(world, people)).isEqualTo(1);
    }

    @Test
    void itCanFallAgain() {
        fall(hero);
        stand(friend, 1f);
        frames(200);
        assertThat(down.down).isFalse();
        frames(120);
        fall(hero);
        assertThat(down.down).isTrue();
        assertThat(count(WentDown.class)).isEqualTo(2);
        assertThat(down.left).isGreaterThan(19f);
    }

    @Test
    void itMakesNoGarbage() {
        fall(hero);
        Runnable frame = () -> world.runPhase(dev.ember3d.core.Phase.FIXED, time);
        Garbage.fewest(1, 20_000, frame);
        assertThat(Garbage.fewest(4, 1_000, frame)).isZero();
    }
}
