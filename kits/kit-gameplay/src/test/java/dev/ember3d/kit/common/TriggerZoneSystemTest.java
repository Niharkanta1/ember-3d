package dev.ember3d.kit.common;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.collision.Collider;
import dev.ember3d.collision.Collision;
import dev.ember3d.collision.CollisionSystem;
import dev.ember3d.collision.Mover;
import org.junit.jupiter.api.Test;

/** Trigger zones on planar colliders (F3-029, criterion 2; Ember2D F-021's filters). */
class TriggerZoneSystemTest extends KitTestBase {

    final Collision collision = new Collision(world, events);

    TriggerZoneSystemTest() {
        world.addSystem(new CollisionSystem(world, collision));
        world.addSystem(new TriggerZoneSystem(world, events));
    }

    /** A 2 x 2 m trigger box centred at (x, 0). */
    TriggerZone zone(float x, String name) {
        int e = body(x, 0f);
        world.setName(e, name);
        Collider c = world.add(e, new Collider());
        c.shape = Collider.Shape.BOX;
        c.halfX = 1f;
        c.halfZ = 1f;
        c.trigger = true;
        return world.add(e, new TriggerZone());
    }

    int walker(float x, String tag, int team) {
        int e = body(x, 0f);
        world.add(e, new Collider()).radius = 0.3f;
        world.add(e, new Mover());
        world.add(e, new Team()).id = team;
        if (tag != null) {
            world.tag(e, tag);
        }
        return e;
    }

    void walk(int e, float dx) {
        collision.move(e, dx, 0f);
        frames(1);
    }

    @Test
    void entitiesPassingTheFiltersEnterAndExit() {
        TriggerZone z = zone(0f, "door");
        z.tag = "player";
        int player = walker(-3f, "player", 1);
        int other = walker(-3.5f, null, 1);
        frames(1);
        walk(player, 3f);
        walk(other, 3.5f);
        assertThat(count(ZoneEntered.class)).isEqualTo(1);
        ZoneEntered in = (ZoneEntered) seen.stream().filter(ZoneEntered.class::isInstance).findFirst().orElseThrow();
        assertThat(in.entity()).isEqualTo(player);
        assertThat(in.name()).isEqualTo("door");
        walk(player, 3f);
        assertThat(count(ZoneExited.class)).isEqualTo(1);
    }

    @Test
    void teamAndOnceFilters() {
        TriggerZone z = zone(0f, "");
        z.team = 2;
        z.once = true;
        int blue = walker(-3f, null, 1);
        int red = walker(-3f, null, 2);
        int red2 = walker(-3f, null, 2);
        frames(1);
        walk(blue, 3f);
        assertThat(count(ZoneEntered.class)).isZero();
        walk(red, 3f);
        walk(red2, 3f);
        assertThat(count(ZoneEntered.class)).isEqualTo(1);
        assertThat(z.fired).isTrue();
    }
}
