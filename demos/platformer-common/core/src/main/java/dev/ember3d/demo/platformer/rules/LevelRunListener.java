package dev.ember3d.demo.platformer.rules;

import com.badlogic.gdx.math.Vector3;

/** Told what happens in a {@link LevelRun}, to show it and make it heard. The vectors are only valid in the call. */
public interface LevelRunListener {

    /** A new hero stands at the start or at the last checkpoint. */
    void heroSpawned(int hero);

    void coinTaken(Vector3 place);

    /** @param left how many crystals there are still; at 0 the gate opens */
    void crystalTaken(Vector3 place, int left);

    void checkpointReached(int checkpoint);

    /** The hero was hurt and is gone; a new one comes within a second. */
    void heroHurt(Vector3 place);

    void springUsed(Vector3 place);

    void environmentEntered(String environment, float blendSeconds);

    void finished();
}
