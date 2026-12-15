package dev.ember3d.games.shooter;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.audio.Audio;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The run's music (F3-051, criterion 4). */
class RunMusicTest {

    final List<String> played = new ArrayList<>();
    final Audio audio = (Audio) Proxy.newProxyInstance(Audio.class.getClassLoader(), new Class<?>[] {Audio.class},
            (proxy, method, args) -> {
                assertThat(method.getName()).isEqualTo("playMusic");
                played.add(args[0] + " " + args[1]);
                return null;
            });

    @Test
    void theMusicFollowsTheFightAndChangesOnlyWhenItMust() {
        RunMusic music = new RunMusic();
        boolean[][] play = {{false, false}, {false, false}, {true, false}, {true, false}, {false, false},
            {false, true}, {true, true}, {true, true}, {false, false}};
        for (boolean[] p : play) {
            music.update(audio, p[0], p[1]);
        }
        assertThat(played).containsExactly("music.explore 2.5", "music.fight 0.6", "music.explore 2.5",
                "music.boss 0.6", "music.explore 2.5");
    }
}
