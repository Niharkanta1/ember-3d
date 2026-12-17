package dev.ember3d.animation.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.animation.AnimationStates;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Feet stay where they stand while the dummy walks and runs at any speed (F3-069, criterion 2). */
class FootSlideTest {

    private static final float STEP = 0.005f;
    /** A foot that is at most this far above the lowest place stands. */
    private static final float STANDS = 0.04f;

    @ParameterizedTest
    @ValueSource(floats = {1f, 1.5f, 2f, 2.5f, 3f, 3.5f, 4f, 4.5f, 5f, 5.5f, 6f})
    void aFootSlidesLessThanFiveCentimetresAStep(float speed) {
        Stage s = new Stage(null, null);
        AnimationStates states = s.states("""
                { "version": 1, "parameters": { "speed": "float" }, "initial": "move", "states": {
                    "move": { "blend": "speed", "clips": [ { "at": 0, "clip": "Idle" },
                        { "at": 1.4, "clip": "Walking_A", "speed": 1.86 }, { "at": 4.25, "clip": "Running_A", "speed": 0.9 },
                        { "at": 7, "clip": "Running_A", "speed": 1.55 } ] } } }""");
        states.set("speed", speed);
        s.update(0f);
        int frames = Math.round(4f / STEP);
        Vector3[] toe = new Vector3[frames];
        float lowest = Float.MAX_VALUE;
        for (int i = 0; i < frames; i++) {
            s.update(STEP);
            toe[i] = s.shown.getNode("toes.l").globalTransform.getTranslation(new Vector3());
            toe[i].z += speed * STEP * i;   // where it is in the world
            lowest = Math.min(lowest, toe[i].y);
        }
        int from = -1;
        int steps = 0;
        for (int i = 1; i < frames; i++) {
            boolean stands = toe[i].y < lowest + STANDS;
            if (stands && toe[i - 1].y >= lowest + STANDS) {
                from = i;
            } else if (!stands && from > 0) {
                assertThat(Math.abs(toe[i - 1].z - toe[from].z)).as("step " + steps + " at " + speed + " m/s")
                        .isLessThan(0.05f);
                steps++;
                from = -1;
            }
        }
        assertThat(steps).isGreaterThan(3);
    }
}
