package dev.ember3d.demo.coop;

import dev.ember3d.input.Input;
import dev.ember3d.input.PlayerInputs;

/** Who is ready (F3-182), without the picture: everybody at a seat has to say so. */
final class Lobby {

    private final PlayerInputs seats;
    private final boolean[] ready = new boolean[PlayerInputs.MOST];
    private final boolean[] here = new boolean[PlayerInputs.MOST];

    Lobby(PlayerInputs seats) {
        this.seats = seats;
        seats.setJoining(true);
    }

    /** Once a frame. @return whether the game begins: somebody is here and everybody here is ready */
    boolean update() {
        int count = 0;
        boolean all = true;
        for (int seat = 0; seat < PlayerInputs.MOST; seat++) {
            boolean came = seats.isTaken(seat) && !here[seat];
            here[seat] = seats.isTaken(seat);
            if (!here[seat] || came) {
                ready[seat] = false;
            }
            if (!here[seat]) {
                continue;
            }
            Input input = seats.input(seat);
            if (!came && input.justPressed("lobby_leave")) {
                seats.leave(seat);
                here[seat] = false;
                ready[seat] = false;
                continue;
            }
            if (!came && input.justPressed("lobby_ready")) {
                toggle(seat);
            }
            count++;
            all &= ready[seat] && !seats.isLost(seat);
        }
        return count > 0 && all;
    }

    void toggle(int seat) {
        ready[seat] = here[seat] && !ready[seat];
    }

    boolean isReady(int seat) {
        return ready[seat];
    }
}
