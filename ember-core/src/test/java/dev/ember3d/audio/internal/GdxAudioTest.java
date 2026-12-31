package dev.ember3d.audio.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.audio.Music;
import com.badlogic.gdx.audio.Sound;
import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.AsyncLoad;
import dev.ember3d.audio.AudioCategory;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** The audio service (F-011, I-210) with recording sounds and music. */
class GdxAudioTest {

    /** A recording {@link Sound}: every call as "name args". */
    static final class FakeSound {
        final List<String> calls = new ArrayList<>();
        final List<float[]> plays = new ArrayList<>();
        final List<float[]> loops = new ArrayList<>();
        long next = 1;
        final Sound sound = (Sound) Proxy.newProxyInstance(Sound.class.getClassLoader(), new Class<?>[] {Sound.class},
                (proxy, method, args) -> {
                    String name = method.getName();
                    calls.add(name + (args == null ? "" : " " + java.util.Arrays.toString(args)));
                    if (name.equals("play") || name.equals("loop")) {
                        float[] p = {(Float) args[0], (Float) args[1], (Float) args[2]};
                        (name.equals("play") ? plays : loops).add(p);
                        return next++;
                    }
                    return method.getReturnType() == long.class ? 0L : null;
                });
    }

    /** A {@link Music} with state: playing, paused, volume, looping. */
    static final class FakeMusic {
        boolean playing;
        boolean looping;
        float volume = 1f;
        int plays;
        int stops;
        int volumeCalls;
        final Music music = (Music) Proxy.newProxyInstance(Music.class.getClassLoader(), new Class<?>[] {Music.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "play" -> {
                        playing = true;
                        plays++;
                        yield null;
                    }
                    case "pause" -> {
                        playing = false;
                        yield null;
                    }
                    case "stop" -> {
                        playing = false;
                        stops++;
                        yield null;
                    }
                    case "isPlaying" -> playing;
                    case "setLooping" -> {
                        looping = (Boolean) args[0];
                        yield null;
                    }
                    case "isLooping" -> looping;
                    case "setVolume" -> {
                        volume = (Float) args[0];
                        volumeCalls++;
                        yield null;
                    }
                    case "getVolume" -> volume;
                    default -> method.getReturnType() == float.class ? 0f
                            : method.getReturnType() == boolean.class ? false : null;
                });
    }

    final Map<String, Object> files = new HashMap<>();
    final FakeSound jump = new FakeSound();
    final FakeSound coin = new FakeSound();
    final FakeMusic level = new FakeMusic();
    final FakeMusic boss = new FakeMusic();
    final GdxAudio audio;

    GdxAudioTest() {
        files.put("sfx.jump", jump.sound);
        files.put("sfx.coin", coin.sound);
        files.put("music.level", level.music);
        files.put("music.boss", boss.music);
        audio = new GdxAudio(new Assets() {
            @Override
            public <T> T get(String id, Class<T> type) {
                Object asset = files.get(id);
                if (asset == null) {
                    throw new IllegalArgumentException("Unknown asset id " + id);
                }
                if (!type.isInstance(asset)) {
                    throw new IllegalArgumentException("Asset " + id + " is not a " + type.getSimpleName());
                }
                return type.cast(asset);
            }

            @Override
            public TextureRegion region(String id) {
                return null;
            }

            @Override
            public AsyncLoad loadGroup(String group) {
                return null;
            }

            @Override
            public void unloadGroup(String group) {
            }

            @Override
            public boolean isLoaded(String id) {
                return true;
            }

            @Override
            public boolean contains(String id) {
                return files.containsKey(id);
            }
        }, new Random(42));
    }

    @Test
    void soundsPlayWithCategoryVolumesAndClampedValues() {
        audio.setVolume(AudioCategory.MASTER, 0.5f);
        audio.setVolume(AudioCategory.SFX, 0.5f);
        audio.play("sfx.jump");
        audio.play("sfx.jump", 0.8f, 3f, -2f);

        assertThat(jump.plays.get(0)).containsExactly(0.25f, 1f, 0f);
        assertThat(jump.plays.get(1)[0]).isCloseTo(0.2f, within(1e-6f));
        assertThat(jump.plays.get(1)[1]).as("pitch clamped").isEqualTo(2f);
        assertThat(jump.plays.get(1)[2]).as("pan clamped").isEqualTo(-1f);

        audio.setVolume(AudioCategory.SFX, 0f);
        assertThat(audio.play("sfx.jump")).as("silent: not played").isEqualTo(-1);
        assertThat(jump.plays).hasSize(2);
        assertThat(audio.volume(AudioCategory.MASTER)).isEqualTo(0.5f);
    }

    @Test
    void variedSoundsStayInTheirRange() {
        for (int i = 0; i < 200; i++) {
            audio.playVaried("sfx.coin", 0.1f);
        }
        assertThat(coin.plays).allSatisfy(p -> {
            assertThat(p[0]).isBetween(0.9f, 1f);
            assertThat(p[1]).isBetween(0.9f, 1.1f);
        });
        assertThat(coin.plays.stream().map(p -> p[1]).distinct().count()).isGreaterThan(100);
    }

    // ---- positional sound (F3-032); the listener starts at the origin, right = +X ----

    @Test
    void positionedSoundsFadeLinearlyWithDistanceAndFarOnesAreNotPlayed() {   // criterion 1
        audio.playAt("sfx.coin", 0f, 0f, 0f);
        audio.playAt("sfx.coin", 0f, 0f, 4f);   // at near
        audio.playAt("sfx.coin", 0f, 0f, 17f);   // half way from near (4) to far (30)
        audio.setVolume(AudioCategory.SFX, 0.5f);
        audio.playAt("sfx.coin", 0f, 0f, 17f, 0.5f, 1.5f);
        long far = audio.playAt("sfx.coin", 0f, 0f, 30f);
        long nan = audio.playAt("sfx.coin", Float.NaN, 0f, 0f);

        assertThat(coin.plays).extracting(p -> p[0]).containsExactly(1f, 1f, 0.5f, 0.125f);
        assertThat(coin.plays).extracting(p -> p[2]).containsOnly(0f);
        assertThat(coin.plays.get(3)[1]).isEqualTo(1.5f);
        assertThat(far).as("at far").isEqualTo(-1);
        assertThat(nan).isEqualTo(-1);
    }

    @Test
    void positionedSoundsArePannedByTheSideOfTheListenerTheyAreOn() {   // criterion 2
        audio.playAt("sfx.coin", 10f, 0f, 0f);
        audio.playAt("sfx.coin", -10f, 0f, 0f);
        audio.playAt("sfx.coin", 2f, 0f, 0f);   // within near: half way to the centre
        audio.playAt("sfx.coin", 3f, 0f, 4f);   // 5 m away, 0.6 to the right
        audio.playAt("sfx.coin", 0f, 8f, 0f);   // straight above

        assertThat(coin.plays).extracting(p -> p[2]).containsExactly(1f, -1f, 0.5f, 0.6f, 0f);
        assertThat(coin.plays.get(3)[0]).isCloseTo(25f / 26f, within(1e-6f));
    }

    @Test
    void distancesCanBeSetPerSoundAndByDefault() {   // criterion 3
        audio.setDistances("sfx.coin", 1f, 10f);
        audio.playAt("sfx.coin", 0f, 0f, 5.5f);
        audio.playAt("sfx.jump", 0f, 0f, 3f);
        audio.setDefaultDistances(2f, 12f);
        audio.playAt("sfx.jump", 0f, 0f, 7f);
        assertThat(audio.playAt("sfx.coin", 0f, 0f, 11f)).as("beyond its own far").isEqualTo(-1);

        assertThat(coin.plays.get(0)[0]).isCloseTo(0.5f, within(1e-6f));
        assertThat(jump.plays).extracting(p -> p[0]).containsExactly(1f, 0.5f);
        assertThatThrownBy(() -> audio.setDistances("sfx.coin", -1f, 10f)).isInstanceOf(
                IllegalArgumentException.class);
        assertThatThrownBy(() -> audio.setDefaultDistances(5f, 5f)).hasMessageContaining("0 <= near < far");
        assertThatThrownBy(() -> audio.setDefaultDistances(1f, Float.NaN)).isInstanceOf(
                IllegalArgumentException.class);
    }

    @Test
    void theListenerFollowsTheCameraUnlessTheGameSetsIt() {   // criterion 4
        Camera camera = new Camera() {   // no matrices needed (they would need the natives)
            @Override
            public void update() {
            }

            @Override
            public void update(boolean updateFrustum) {
            }
        };
        camera.position.set(2f, 10f, -10f);
        camera.lookAt(2f, 0f, 0f);   // looking down towards +Z: right is -X
        audio.setCamera(camera);
        assertListener(2f, 0f, 0f, -1f, 0f, 0f);

        camera.position.set(5f, 2f, 0f);
        camera.direction.set(0f, 0f, -1f);
        camera.up.set(0f, 1f, 0f);   // level, towards -Z
        audio.setCamera(camera);
        assertListener(5f, 2f, 0f, 1f, 0f, 0f);

        camera.position.set(0f, 60f, 0f);
        camera.direction.set(0f, -0.3f, 0.954f).nor();   // looking down, but the ground is 200 m away
        audio.setCamera(camera);
        assertThat(audio.listener()[1]).isEqualTo(60f);

        audio.setListener(1f, 1f, 1f, 0f, 0f, -3f);
        audio.setCamera(camera);
        assertListener(1f, 1f, 1f, 0f, 0f, -1f);
        audio.playAt("sfx.coin", 1f, 1f, -9f);
        assertThat(coin.plays.get(0)[2]).as("towards the listener's right").isEqualTo(1f);
        audio.listenFromCamera();
        audio.setCamera(camera);
        assertThat(audio.listener()[1]).isEqualTo(60f);
    }

    @Test
    void severalCamerasHearAndTheNearestCounts() {
        PerspectiveCamera left = new PerspectiveCamera();
        left.position.set(0f, 1f, 0f);
        left.direction.set(0f, 0f, 1f);
        PerspectiveCamera right = new PerspectiveCamera();
        right.position.set(100f, 1f, 0f);
        right.direction.set(0f, 0f, -1f);
        audio.listenFrom(left, right);
        audio.playAt("sfx.coin", 104f, 1f, 0f);
        audio.playAt("sfx.coin", -4f, 1f, 0f);
        audio.playAt("sfx.coin", 50f, 1f, 0f);
        assertThat(coin.plays).as("out of earshot of both is not played").hasSize(2);
        assertThat(coin.plays.get(0)[0]).as("as loud as beside it").isEqualTo(1f);
        assertThat(coin.plays.get(0)[2]).as("to the right of the second").isEqualTo(1f);
        assertThat(coin.plays.get(1)[2]).as("to the right of the first, who looks the other way").isEqualTo(1f);
        left.position.x = 50f;
        audio.setCamera(new PerspectiveCamera());
        assertListener(50f, 1f, 0f, -1f, 0f, 0f);
        assertThatThrownBy(() -> audio.listenFrom()).isInstanceOf(IllegalArgumentException.class);
        audio.listenFromCamera();
        audio.setCamera(right);
        assertListener(100f, 1f, 0f, 1f, 0f, 0f);
    }

    private void assertListener(float x, float y, float z, float rx, float ry, float rz) {
        float[] l = audio.listener();
        assertThat(l).containsExactly(new float[] {x, y, z, rx, ry, rz}, within(1e-4f));
    }

    @Test
    void aLoopGetsLouderAndHigherWhileItPlays() {   // an engine (F3-142)
        long id = audio.loopAt("sfx.coin", 0f, 0f, 0f, 0.5f, 1f);
        audio.setLoop(id, 0.8f, 3f);
        assertThat(coin.calls).last().isEqualTo("setPitch [" + id + ", 2.0]");
        audio.update(0.016f);
        assertThat(coin.calls).last().isEqualTo("setPan [" + id + ", 0.0, 0.8]");
        int calls = coin.calls.size();
        audio.setLoop(id, 0.8f, 2f);
        audio.setLoop(12345L, 0.1f, 1f);
        assertThat(coin.calls).as("nothing new").hasSize(calls);
    }

    @Test
    void loopsFollowTheirPositionAndTheListenerEveryFrame() {   // criterion 5
        long id = audio.loopAt("sfx.coin", 4f, 0f, 0f, 0.8f, 1.2f);
        assertThat(coin.loops.get(0)).containsExactly(0.8f, 1.2f, 1f);
        assertThat(audio.isLooping(id)).isTrue();

        audio.setSoundPosition(id, -2f, 0f, 0f);
        audio.update(0.016f);
        assertThat(coin.calls).last().isEqualTo("setPan [" + id + ", -0.5, 0.8]");
        audio.setListener(-2f, 0f, 17f, 1f, 0f, 0f);   // 17 m away: half volume
        audio.update(0.016f);
        assertThat(coin.calls).last().isEqualTo("setPan [" + id + ", 0.0, 0.4]");
        audio.setSoundPosition(id, 0f, 0f, 60f);
        audio.update(0.016f);
        assertThat(coin.calls).last().isEqualTo("setPan [" + id + ", 0.0, 0.0]");
        assertThat(audio.isLooping(id)).as("silent beyond far, still running").isTrue();

        audio.stop(id);
        assertThat(coin.calls).last().isEqualTo("stop [" + id + "]");
        assertThat(audio.isLooping(id)).isFalse();
        audio.update(0.016f);
        assertThat(coin.calls).last().isEqualTo("stop [" + id + "]");
        audio.stop(-1);
        audio.setSoundPosition(id, 0f, 0f, 0f);   // ignored
        audio.tether(id);

        long a = audio.loopAt("sfx.coin", 0f, 0f, 0f, 1f, 1f);
        long b = audio.loopAt("sfx.jump", 0f, 0f, 0f, 1f, 1f);
        audio.stop("sfx.coin");
        audio.release("sfx.jump");
        assertThat(audio.isLooping(a)).isFalse();
        assertThat(audio.isLooping(b)).isFalse();
        long c = audio.loopAt("sfx.coin", 0f, 0f, 0f, 1f, 1f);
        audio.stopAll();
        assertThat(audio.isLooping(c)).isFalse();
    }

    @Test
    void aOneShotCanBeStoppedByItsInstance() {
        long id = audio.playAt("sfx.jump", 1f, 0f, 1f);
        audio.play("sfx.coin");
        audio.stop(id);
        assertThat(jump.calls).last().isEqualTo("stop [" + id + "]");
    }

    @Test
    void aTetheredLoopStopsAtTheFirstFrameItWasNotMoved() {   // criterion 6
        long kept = audio.loopAt("sfx.coin", 0f, 0f, 0f, 1f, 1f);
        long left = audio.loopAt("sfx.coin", 0f, 0f, 0f, 1f, 1f);
        long free = audio.loopAt("sfx.coin", 0f, 0f, 0f, 1f, 1f);
        audio.tether(kept);
        audio.tether(left);
        audio.update(0.016f);   // the frame they were started in counts as moved
        assertThat(audio.isLooping(left)).isTrue();
        for (int frame = 0; frame < 5; frame++) {
            audio.setSoundPosition(kept, frame, 0f, 0f);
            audio.update(0.016f);
        }
        assertThat(audio.isLooping(kept)).isTrue();
        assertThat(audio.isLooping(free)).as("not tethered").isTrue();
        assertThat(audio.isLooping(left)).isFalse();
        assertThat(coin.calls).contains("stop [" + left + "]").doesNotContain("stop [" + kept + "]");

        audio.suspend();
        audio.update(0.016f);
        audio.update(0.016f);
        assertThat(audio.isLooping(kept)).as("no tether checks while suspended").isTrue();
        assertThat(audio.loopAt("sfx.coin", 0f, 0f, 0f, 1f, 1f)).isEqualTo(-1);
        audio.resume();
        audio.pauseMusic();
        audio.setSoundPosition(kept, 0f, 0f, 0f);
        audio.update(0.016f);
        assertThat(audio.isLooping(kept)).as("loops run while the game pauses its music").isTrue();
        audio.update(0.016f);
        assertThat(audio.isLooping(kept)).isFalse();
    }

    @Test
    void theLimitStopsTheOldestInstance() {
        audio.setLimit("sfx.coin", 2);
        audio.play("sfx.coin");
        audio.play("sfx.coin");
        audio.play("sfx.coin");
        audio.play("sfx.coin");

        assertThat(coin.calls).filteredOn(c -> c.startsWith("stop")).containsExactly("stop [1]", "stop [2]");
        audio.stop("sfx.coin");
        assertThat(coin.calls).last().isEqualTo("stop");
        assertThatThrownBy(() -> audio.setLimit("sfx.coin", -1)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void musicCrossfadesOverTheGivenTime() {
        audio.playMusic("music.level", 0f);
        assertThat(level.playing).isTrue();
        assertThat(level.looping).isTrue();
        assertThat(level.volume).isEqualTo(1f);

        audio.playMusic("music.boss", 1f);
        assertThat(audio.currentMusic()).isEqualTo("music.boss");
        assertThat(boss.volume).isZero();
        audio.update(0.25f);
        assertThat(level.volume).isCloseTo(0.75f, within(1e-5f));
        assertThat(boss.volume).isCloseTo(0.25f, within(1e-5f));
        audio.update(0.75f);
        assertThat(boss.volume).isEqualTo(1f);
        assertThat(level.playing).as("faded out and stopped").isFalse();
        assertThat(level.stops).isEqualTo(1);

        audio.playMusic("music.boss", 1f);
        assertThat(boss.plays).as("same track: nothing happens").isEqualTo(1);
    }

    @Test
    void aNewTrackDuringAFadeEndsTheOutgoingOneAtOnce() {
        audio.playMusic("music.level", 0f);
        audio.playMusic("music.boss", 2f);
        audio.update(0.5f);
        audio.playMusic("music.level", 2f, false);

        assertThat(level.stops).as("the fading level track stopped at once").isEqualTo(1);
        assertThat(audio.currentMusic()).isEqualTo("music.level");
        assertThat(level.looping).isFalse();
        assertThat(level.playing).isTrue();
    }

    @Test
    void stopMusicFadesOutAndCategoryVolumeAppliesAtOnce() {
        audio.playMusic("music.level", 0f);
        audio.setVolume(AudioCategory.MUSIC, 0.5f);
        assertThat(level.volume).isEqualTo(0.5f);
        audio.stopMusic(1f);
        assertThat(audio.currentMusic()).isNull();
        audio.update(0.5f);
        assertThat(level.volume).isCloseTo(0.25f, within(1e-5f));
        audio.update(0.6f);
        assertThat(level.playing).isFalse();
    }

    @Test
    void gamePauseAndAppSuspendPauseMusicAndFadesWait() {
        audio.playMusic("music.level", 1f);
        audio.pauseMusic();
        assertThat(level.playing).isFalse();
        audio.update(5f);
        assertThat(level.volume).as("fade waits while paused").isZero();
        audio.resumeMusic();
        assertThat(level.playing).isTrue();

        audio.play("sfx.jump");
        audio.suspend();
        assertThat(level.playing).isFalse();
        assertThat(jump.calls).contains("pause");
        assertThat(audio.play("sfx.jump")).as("nothing plays while suspended").isEqualTo(-1);
        audio.resume();
        assertThat(level.playing).isTrue();
        assertThat(jump.calls).contains("resume");

        audio.pauseMusic();
        audio.suspend();
        audio.resume();
        assertThat(level.playing).as("the game's pause outlasts a suspend").isFalse();
    }

    @Test
    void releasingAnAssetStopsItFirst() {
        audio.playMusic("music.level", 0f);
        audio.play("sfx.jump");
        audio.release("music.level");
        audio.release("sfx.jump");

        assertThat(level.playing).isFalse();
        assertThat(audio.currentMusic()).isNull();
        assertThat(jump.calls).last().isEqualTo("stop");
        audio.update(1f);   // nothing left to touch
        audio.stopAll();
    }

    @Test
    void wrongTypesAndUnknownIdsFail() {
        assertThatThrownBy(() -> audio.play("music.level")).hasMessageContaining("is not a Sound");
        assertThatThrownBy(() -> audio.playMusic("sfx.jump", 0f)).hasMessageContaining("is not a Music");
        assertThatThrownBy(() -> audio.play("sfx.nope")).hasMessageContaining("Unknown asset id");
    }

    /** F3-052: setting it goes to a system service on Android, so a steady volume is not set again each frame. */
    @Test
    void musicVolumeIsSetOnlyWhenItChanges() {
        audio.playMusic("music.level", 0f);
        int after = level.volumeCalls;
        for (int i = 0; i < 60; i++) {
            audio.update(1f / 60f);
        }
        assertThat(level.volumeCalls).isEqualTo(after);
        audio.setVolume(AudioCategory.MUSIC, 0.5f);
        assertThat(level.volumeCalls).isEqualTo(after + 1);
    }
}
