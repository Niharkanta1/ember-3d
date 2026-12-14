package dev.ember3d.scene3d;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Room modules made in code (F3-038): {@link RoomModule#of} checks them as {@link RoomModules} checks files. */
class RoomModuleTest {

    private static RoomSocket door(int index, int x, int z, int side) {
        return new RoomSocket(index, x, z, side, "door", 0f, "socket-" + index);
    }

    @Test
    void aValidModuleKeepsItsValues() {
        RoomModule hall = RoomModule.of("room.hall", "normal", 2, 1, 2f, List.of("hall"),
                List.of(door(0, 0, 0, 3), door(1, 1, 0, 1)));

        assertThat(hall.asset()).isEqualTo("room.hall");
        assertThat(hall.width()).isEqualTo(2);
        assertThat(hall.weight()).isEqualTo(2f);
        assertThat(hall.socketAt(1, 0, 1).node()).isEqualTo("socket-1");
        assertThat(hall.hasTag("hall")).isTrue();
    }

    @Test
    void everyProblemIsReportedTogether() {
        RoomModuleException e = catchThrowableOfType(RoomModuleException.class, () -> RoomModule.of("room.bad", " ",
                2, 1, 0f, List.of(),
                List.of(door(0, 0, 0, 1), door(2, 1, 0, 1), door(2, 1, 0, 1),
                        new RoomSocket(3, 0, 0, 0, "", 0f, "s"))));

        assertThat(e.problems()).containsExactly(
                "room.bad: the role must not be empty",
                "room.bad: the weight must be above 0 (was 0.0)",
                "room.bad, socket 0: cell 0, 0, side +X is not an outer edge of the footprint",
                "room.bad, socket 1: its index is 2; sockets are numbered in list order",
                "room.bad, socket 2: socket 1 is on the same edge",
                "room.bad, socket 3: the tag must not be empty");
    }

    @Test
    void theFootprintIsLimited() {
        RoomModuleException e = catchThrowableOfType(RoomModuleException.class,
                () -> RoomModule.of("room.big", "normal", 17, 0, 1f, List.of(), List.of()));

        assertThat(e.problems()).containsExactly("room.big: the footprint must be 1 to 16 cells each way (was 17 x 0)");
    }
}
