package dev.ember3d.kit.physics;

import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.TimeState;

/** Only the fixed step, without the event bus, for counting garbage. */
final class CharacterMoves {

    private final Ground ground;
    private final TimeState time = new TimeState(Ground.STEP);

    CharacterMoves(Ground ground) {
        this.ground = ground;
    }

    void step() {
        ground.world.runPhase(Phase.FIXED, time);
    }
}
