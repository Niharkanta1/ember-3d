package dev.ember3d.kit.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.utils.Array;
import dev.ember3d.core.internal.GameLoop;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.event.internal.DefaultEventBus;
import org.junit.jupiter.api.Test;

/** Paused, and 1 to 3 times (F3-149, criterion 5). */
class GameSpeedTest {

    private final TimeState time = new TimeState(1f / 60f);
    private final DefaultEventBus events = new DefaultEventBus(false);
    private final Array<SpeedChanged> changes = new Array<>();
    private long frame = 16_666_668L;
    private final GameLoop loop = new GameLoop(() -> frame, time, phase -> { }, 5);
    private final GameSpeed speed = new GameSpeed(time, events);

    GameSpeedTest() {
        events.on(SpeedChanged.class, changes::add);
    }

    private long ticks(int frames) {
        long before = time.fixedTick();
        for (int i = 0; i < frames; i++) {
            loop.frame();
            speed.update();
        }
        return time.fixedTick() - before;
    }

    @Test
    void theSpeedIsThatOfTheSteps() {
        assertThat(ticks(60)).isBetween(59L, 61L);
        speed.set(3);
        assertThat(ticks(60)).isBetween(179L, 181L);
        speed.toggle();
        assertThat(speed.speed()).isZero();
        assertThat(ticks(60)).isLessThan(2);
        assertThat(time.paused()).as("menus have their own pause").isFalse();
        speed.toggle();
        assertThat(speed.speed()).isEqualTo(3);
        assertThat(changes).extracting(SpeedChanged::speed).containsExactly(3, 0, 3);
        assertThat(changes).noneMatch(SpeedChanged::tooSlow);
        assertThatThrownBy(() -> speed.set(4)).hasMessage("speed must be 0 to 3 (was 4)");
    }

    @Test
    void aDeviceThatCannotHoldItGoesBack() {
        speed.set(3);
        frame = 38_000_000L;   // 26 frames a second: five steps each are 132 a second, not 180
        ticks(140);
        assertThat(speed.speed()).isEqualTo(2);
        assertThat(changes.peek()).isEqualTo(new SpeedChanged(2, true));
        ticks(200);
        assertThat(speed.speed()).as("120 a second it can").isEqualTo(2);
    }

    @Test
    void oneLongFrameIsNoReason() {
        speed.set(3);
        frame = 900_000_000L;
        ticks(1);
        frame = 16_666_668L;
        ticks(400);
        assertThat(speed.speed()).isEqualTo(3);
        assertThat(changes).noneMatch(SpeedChanged::tooSlow);
    }
}
