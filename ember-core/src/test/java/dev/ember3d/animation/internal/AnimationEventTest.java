package dev.ember3d.animation.internal;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.animation.AnimationEvent;
import dev.ember3d.animation.AnimationFinished;
import dev.ember3d.animation.AnimationLayer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** Named moments of clips (F3-068, criteria 5 and 6). */
class AnimationEventTest {

    private static final String RUN = "Running_A";

    private static String marks(String clip, float... at) {
        StringBuilder b = new StringBuilder("\"clips\": { \"" + clip + "\": { \"events\": [");
        for (int i = 0; i < at.length; i++) {
            b.append(i > 0 ? "," : "").append("{ \"at\": ").append(at[i]).append(", \"name\": \"e").append(i)
                    .append("\" }");
        }
        return b + "] } }";
    }

    private static List<String> names(Stage s) {
        return s.events.stream().map(AnimationEvent::name).toList();
    }

    @Test
    void everyMomentIsSentOnceInAHundredThousandPassesAtRandomFrameTimes() {
        float length = new Stage(null, RUN).set.clip(RUN).duration;
        for (float direction : new float[] {1f, -1f}) {
            Stage s = new Stage(marks(RUN, 0f, 0.1f, length * 0.5f, length), RUN);
            s.animator.speed = direction;
            Random random = new Random(7);
            Map<String, Integer> sent = new HashMap<>();
            int passes = 0;
            float before = direction > 0f ? 0f : 1f;
            while (passes < 100_000) {
                float share = random.nextInt(20) == 0 ? random.nextFloat() * 3f : random.nextFloat() * 0.2f;
                s.frame(share * length, 1f, false);
                for (AnimationEvent e : s.events) {
                    sent.merge(e.name(), 1, Integer::sum);
                }
                s.events.clear();
                s.frame(0f, 1f, false);   // writes the time
                float place = s.animator.time / s.animator.duration;
                passes += Math.round(Math.abs(share - (place - before) * direction));
                before = place;
            }
            assertThat(sent.get("e0")).isEqualTo(sent.get("e3"));   // the same moment of a loop
            for (int i = 0; i < 4; i++) {
                assertThat(sent.get("e" + i)).as("e" + i + " at speed " + direction).isBetween(passes, passes + 1);
            }
        }
    }

    @Test
    void aClipThatDoesNotLoopSendsItsEndTooAndOnlyOnce() {
        Stage s = new Stage(marks("Throw", 0f, 0.35f, 1.0f), "Throw");
        float length = s.set.clip("Throw").duration;
        s = new Stage(marks("Throw", 0f, 0.35f, length), "Throw");
        s.animator.loop = false;
        List<AnimationFinished> finished = new ArrayList<>();
        s.bus.onGlobal(AnimationFinished.class, finished::add);
        for (int i = 0; i < 200; i++) {
            s.frame(0.02f);
        }
        assertThat(names(s)).containsExactly("e0", "e1", "e2");
        assertThat(finished).hasSize(1);
        s.events.clear();
        s.animator.speed = -1f;
        s.animator.restart();
        s.frame(10f);
        assertThat(names(s)).containsExactly("e2", "e1", "e0");
        s.frame(10f);
        assertThat(s.events).hasSize(3);
    }

    @Test
    void theHeavierOfTwoClipsSendsAndInAFadeTheNewOne() {
        Stage s = new Stage("\"clips\": { \"Walking_A\": { \"events\": [ { \"at\": 0.2, \"name\": \"walk\" } ] }, "
                + "\"Running_A\": { \"events\": [ { \"at\": 0.2, \"name\": \"run\" } ] } }", "Walking_A");
        s.animator.blendClip = RUN;
        s.animator.blend = 0.3f;
        s.frame(0.6f);
        assertThat(names(s)).containsExactly("walk");
        s.events.clear();
        s.animator.blend = 0.7f;
        s.frame(1f);
        assertThat(names(s)).containsOnly("run").isNotEmpty();
        s.events.clear();
        s.animator.clip = "Idle";
        s.animator.blendClip = null;
        s.animator.fade = 2f;
        s.frame(1.5f);
        assertThat(s.events).isEmpty();
    }

    @Test
    void aLayerSendsAsWell() {
        Stage s = new Stage(marks("Throw", 0.35f), "Idle");
        AnimationLayer upper = s.world.add(s.hero, new AnimationLayer("spine"));
        upper.play("Throw");
        for (int i = 0; i < 100; i++) {
            s.frame(0.02f, 1f, false);
        }
        assertThat(s.events).containsExactly(new AnimationEvent(s.hero, "Throw", "e0"));
        upper.play("Throw");
        for (int i = 0; i < 100; i++) {
            s.frame(0.02f, 1f, false);
        }
        assertThat(s.events).hasSize(2);
    }
}
