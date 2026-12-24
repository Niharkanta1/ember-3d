package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.ReflectionProbe;
import org.junit.jupiter.api.Test;

/** Which reflection probes a place has its surroundings from (F3-154); no OpenGL. */
class ProbeBlendTest {

    private final World world = new World(false);
    private final Surroundings surroundings = new Surroundings(true, null);
    private final ProbeChoice choice = new ProbeChoice();

    private ReflectionProbe probe(float x, float width, float turn) {
        int e = world.create();
        Transform t = new Transform();
        t.position.set(x, 0f, 0f);
        t.setRotation(turn, 0f, 0f);
        world.add(e, t);
        ReflectionProbe probe = new ReflectionProbe();
        probe.size.set(width, 4f, 6f);
        world.add(e, probe);
        return probe;
    }

    /** The share that a place has of a probe; null is the sky. */
    private float share(ReflectionProbe probe, float x) {
        surroundings.choose(x, 0f, 0f, choice);
        float share = 0f;
        if ((choice.a == null ? null : choice.a.probe) == probe) {
            share += 1f - choice.share;
        }
        if (choice.share > 0f && (choice.b == null ? null : choice.b.probe) == probe) {
            share += choice.share;
        }
        return share;
    }

    @Test
    void goesFromOneRoomToTheNextOverTheMargin() {
        ReflectionProbe red = probe(-3f, 6f, 0f);
        ReflectionProbe blue = probe(3f, 6f, 0f);
        surroundings.gather(world);
        assertThat(share(red, -0.6f)).isEqualTo(1f);
        assertThat(share(blue, 0.6f)).isEqualTo(1f);
        assertThat(share(red, 0f)).isCloseTo(0.5f, within(1e-4f));
        float before = 1f;
        for (float x = -0.6f; x <= 0.6f; x += 0.01f) {
            float now = share(red, x);
            assertThat(now + share(blue, x)).isCloseTo(1f, within(1e-4f));
            assertThat(now).isLessThanOrEqualTo(before + 1e-5f).isGreaterThan(before - 0.03f);
            before = now;
        }
        assertThat(before).isZero();
        assertThat(share(null, -7f)).isEqualTo(1f);   // outside: the sky
        assertThat(share(null, -6f)).isCloseTo(0.5f, within(1e-4f));
    }

    @Test
    void theSmallerBoxComesFirstAndNothingBrokenCounts() {
        ReflectionProbe hall = probe(0f, 20f, 0f);
        ReflectionProbe room = probe(0f, 4f, 90f);   // turned: 6 m along x
        ReflectionProbe flat = probe(0f, 0f, 0f);
        surroundings.gather(world);
        assertThat(share(room, 0f)).isEqualTo(1f);
        assertThat(share(room, 2.4f)).isEqualTo(1f);
        assertThat(share(room, 3f)).isCloseTo(0.5f, within(1e-3f));
        assertThat(share(hall, 3f)).isCloseTo(0.5f, within(1e-3f));
        assertThat(share(hall, 4f)).isEqualTo(1f);
        assertThat(share(flat, 0f)).isZero();
        room.margin = 0f;
        assertThat(share(room, 2.99f)).isEqualTo(1f);
        assertThat(share(hall, 3.01f)).isEqualTo(1f);
        Surroundings lowPoly = new Surroundings(false, null);
        lowPoly.gather(world);
        lowPoly.choose(0f, 0f, 0f, choice);
        assertThat(choice.a).isNull();
    }
}
