package dev.ember3d.android;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.audio.Music;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Music driven from the worker (ADR3-012), with the worker's queue run by hand. */
class WorkerMusicTest {

    final List<String> calls = new ArrayList<>();
    final List<Runnable> queue = new ArrayList<>();
    final Music real = (Music) Proxy.newProxyInstance(Music.class.getClassLoader(), new Class<?>[] {Music.class},
            (proxy, method, args) -> {
                calls.add(method.getName() + (args == null ? "" : " " + Arrays.toString(args)));
                return null;
            });
    final WorkerMusic music = new WorkerMusic(real, queue::add);

    void work() {
        List<Runnable> now = new ArrayList<>(queue);
        queue.clear();
        now.forEach(Runnable::run);
    }

    @Test
    void callsKeepTheirOrderAndTheGettersAnswerAtOnce() {
        music.setLooping(true);
        music.play();
        assertThat(calls).as("nothing on the caller's thread").isEmpty();
        assertThat(music.isPlaying()).isTrue();
        assertThat(music.isLooping()).isTrue();
        music.stop();
        assertThat(music.isPlaying()).isFalse();
        work();
        assertThat(calls).containsExactly("setLooping [true]", "play", "stop");
    }

    @Test
    void aFadeTheWorkerCannotFollowSetsOnlyTheNewestVolume() {
        for (int i = 1; i <= 10; i++) {
            music.setVolume(i / 10f);
        }
        work();
        assertThat(calls).containsExactly("setVolume [1.0]");
        music.setVolume(0.5f);
        work();
        assertThat(calls).containsExactly("setVolume [1.0]", "setVolume [0.5]");
        assertThat(music.getVolume()).isEqualTo(0.5f);
    }
}
