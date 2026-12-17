package dev.ember3d.kit.physics;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.common.Intent;

/** A character with an {@link Intent} on a {@link Ground}, for the tests of the abilities. */
final class Abler {

    final Ground g;
    final int entity;
    final CharacterController c;
    final Intent intent;

    Abler(Ground g, float x, float y, float z) {
        this.g = g;
        entity = g.hero(x, y, z);
        c = g.walker(entity);
        intent = g.world.add(entity, new Intent());
    }

    <T> T with(T component) {
        return g.world.add(entity, component);
    }

    Vector3 at() {
        return g.pos(entity);
    }

    Abler go(float x, float z) {
        intent.moveX = x;
        intent.moveZ = z;
        return this;
    }

    void press() {
        intent.jump = true;
        intent.jumpHeld = true;
    }

    void drop() {
        intent.drop = true;
    }

    /** Steps until it is so, at most so many seconds; says whether it got there. */
    boolean until(java.util.function.BooleanSupplier done, float seconds) {
        for (int i = 0; i < seconds * 60f; i++) {
            if (done.getAsBoolean()) {
                return true;
            }
            g.step();
        }
        return done.getAsBoolean();
    }
}
