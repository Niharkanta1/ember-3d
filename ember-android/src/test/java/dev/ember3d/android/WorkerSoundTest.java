package dev.ember3d.android;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.audio.Sound;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Sounds played from the worker (ADR3-012), with the worker's queue run by hand. */
class WorkerSoundTest {

    final List<String> calls = new ArrayList<>();
    final List<Runnable> queue = new ArrayList<>();
    long now = 1_000_000_000L;
    long nextReal = 500;
    final Sound real = (Sound) Proxy.newProxyInstance(Sound.class.getClassLoader(), new Class<?>[] {Sound.class},
            (proxy, method, args) -> {
                calls.add(method.getName() + (args == null ? "" : " " + Arrays.toString(args)));
                return method.getReturnType() == long.class ? nextReal++ : null;
            });
    final WorkerSound sound = new WorkerSound(real, queue::add, () -> now);

    void work() {
        queue.forEach(Runnable::run);
        queue.clear();
    }

    @Test
    void playingOnlyQueuesAndLaterCallsFindTheInstance() {
        long id = sound.play(0.5f, 1f, 0f);
        sound.setVolume(id, 0.25f);
        sound.stop(id);
        assertThat(calls).as("nothing on the caller's thread").isEmpty();
        work();
        assertThat(calls).containsExactly("play [0.5, 1.0, 0.0]", "setVolume [500, 0.25]", "stop [500]");
    }

    @Test
    void copiesWithinAMomentPlayOnce() {
        for (int i = 0; i < 12; i++) {
            sound.stop(sound.play(1f, 1f, 0f) + 1_000_000);   // an unknown ID does nothing
        }
        work();
        assertThat(calls).hasSize(1);
        now += WorkerSound.REPEAT_NANOS;
        sound.play();
        work();
        assertThat(calls).hasSize(2);
    }

    @Test
    void idsDifferBetweenSoundsAndOldOnesAreForgotten() {
        WorkerSound other = new WorkerSound(real, queue::add, () -> now);
        assertThat(sound.play()).isNotEqualTo(other.play());
        long first = sound.loop();
        for (int i = 0; i < WorkerSound.REMEMBERED; i++) {
            sound.loop();
        }
        work();
        calls.clear();
        sound.stop(first);
        work();
        assertThat(calls).isEmpty();
    }
}
