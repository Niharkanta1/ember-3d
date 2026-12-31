package dev.ember3d.input.internal;

import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.Log;
import dev.ember3d.core.Time;
import dev.ember3d.event.EventBus;
import dev.ember3d.input.Input;
import dev.ember3d.input.InputBindings;
import dev.ember3d.input.InputDevice;
import dev.ember3d.input.PlayerDeviceFound;
import dev.ember3d.input.PlayerDeviceLost;
import dev.ember3d.input.PlayerInputs;
import dev.ember3d.input.PlayerJoined;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/** The seats (F3-180). The shared input drives them after itself; while nobody sits or may join no gamepad is asked. */
public final class DefaultPlayerInputs implements PlayerInputs {

    private static final Log LOG = Log.get("input");
    private static final String JOIN = "join";
    private static final List<String> USUAL = List.of("PAD_START", "PAD_A", "ENTER");
    /** Gamepads looked at: more are not heard. */
    private static final int PADS = 8;

    private static final class Seat {
        final SeatInput input;
        /** Null for a free seat. */
        InputDevice device;
        /** The gamepad's, null for none. */
        String pad;
        /** Where the gamepad is in the list now, or -1. */
        int at = -1;

        Seat(SeatInput input) {
            this.input = input;
        }
    }

    private final EventBus events;
    private final DefaultInput all;
    private final Seat[] seats = new Seat[MOST];
    private GamepadList pads = new GdxGamepads();
    private int padCount;
    private boolean joining;
    /** What <em>join</em> is bound to now. */
    private InputBindings joinOf;
    private final IntArray joinCodes = new IntArray();
    /** Who held <em>join</em> in the last frame. */
    private final String[] heldBy = new String[PADS];
    private final boolean[] held = new boolean[PADS];
    private final float[] values = new float[InputNames.PAD_COUNT];

    public DefaultPlayerInputs(Time time, EventBus events, DefaultInput all) {
        this.events = Objects.requireNonNull(events, "events");
        this.all = Objects.requireNonNull(all, "all");
        for (int i = 0; i < MOST; i++) {
            Seat seat = new Seat(new SeatInput(time, all));
            seat.input.own.setGamepadSource(out -> poll(seat, out));
            seats[i] = seat;
        }
        all.setSeats(this);
        follow();
    }

    /** Bindings or contexts have changed. */
    void follow() {
        for (Seat s : seats) {
            s.input.own.follow(all);
        }
    }

    /** Replaces the gamepads (tests). */
    public void setGamepads(GamepadList pads) {
        this.pads = Objects.requireNonNull(pads, "pads");
        padCount = 0;
        Arrays.fill(heldBy, null);
    }

    private String poll(Seat seat, float[] out) {
        if (seat.at < 0) {
            Arrays.fill(out, 0f);
            return null;
        }
        pads.read(seat.at, out);
        return pads.name(seat.at);
    }

    private Seat get(int seat) {
        if (seat < 0 || seat >= MOST) {
            throw new IllegalArgumentException("Seats are 0 to " + (MOST - 1) + ", not " + seat);
        }
        return seats[seat];
    }

    // ---- PlayerInputs ----

    @Override
    public Input input(int seat) {
        return get(seat).input;
    }

    @Override
    public void setJoining(boolean joining) {
        this.joining = joining;
    }

    @Override
    public boolean joining() {
        return joining;
    }

    @Override
    public void seat(int seat, InputDevice device, int gamepad) {
        Seat s = get(seat);
        Objects.requireNonNull(device, "device");
        boolean pad = device == InputDevice.GAMEPAD;
        if (pad) {
            padCount = pads.refresh();
            if (gamepad < 0 || gamepad >= padCount) {
                throw new IllegalArgumentException("There is no gamepad " + gamepad + "; " + padCount + " connected");
            }
        }
        for (int i = 0; i < MOST; i++) {
            Seat other = seats[i];
            if (other != s && other.device != null && (pad ? pads.id(gamepad).equals(other.pad)
                    : other.device != InputDevice.GAMEPAD)) {
                throw new IllegalStateException((pad ? "Gamepad " + gamepad : "The keyboard") + " has seat " + i
                        + " already; call leave(" + i + ") first");
            }
        }
        leave(seat);
        sit(s, pad ? gamepad : -1);
    }

    /** @param gamepad -1 for the keyboard with mouse and touch */
    private void sit(Seat s, int gamepad) {
        s.device = gamepad < 0 ? InputDevice.KEYBOARD : InputDevice.GAMEPAD;
        s.input.desk = gamepad < 0;
        s.at = gamepad;
        s.pad = gamepad < 0 ? null : pads.id(gamepad);
    }

    @Override
    public void leave(int seat) {
        Seat s = get(seat);
        if (s.input.desk) {
            s.input.setMouseCaught(false);
        }
        s.device = null;
        s.pad = null;
        s.at = -1;
        s.input.desk = false;
        s.input.own.releaseAll();
    }

    @Override
    public void leaveAll() {
        for (int i = 0; i < MOST; i++) {
            leave(i);
        }
    }

    @Override
    public boolean isTaken(int seat) {
        return get(seat).device != null;
    }

    @Override
    public boolean isLost(int seat) {
        Seat s = get(seat);
        return s.pad != null && s.at < 0;
    }

    @Override
    public int count() {
        int count = 0;
        for (Seat s : seats) {
            count += s.device != null ? 1 : 0;
        }
        return count;
    }

    @Override
    public InputDevice device(int seat) {
        return get(seat).device;
    }

    @Override
    public int gamepads() {
        padCount = pads.refresh();
        return padCount;
    }

    // ---- driven by the shared input ----

    /** Whether the shared input should keep what it hears for a seat, or for who joins with a key. */
    boolean listens() {
        return joining || count() > 0;
    }

    void beginFrame() {
        if (!listens()) {
            Arrays.fill(heldBy, null);
            for (Seat s : seats) {   // who has just left lets go in this frame
                s.input.own.beginSeatFrame(all, false);
            }
            return;
        }
        padCount = Math.min(PADS, pads.refresh());
        for (int i = 0; i < MOST; i++) {
            find(i);
        }
        join();
        for (Seat s : seats) {
            s.input.own.beginSeatFrame(all, s.input.desk);
        }
    }

    /** Looks where a seat's gamepad is now. */
    private void find(int seat) {
        Seat s = seats[seat];
        if (s.pad == null) {
            return;
        }
        int at = -1;
        for (int i = 0; i < padCount; i++) {
            if (s.pad.equals(pads.id(i))) {
                at = i;
                break;
            }
        }
        if (at < 0 && s.at >= 0) {
            LOG.info("The gamepad of seat " + seat + " is away");
            events.queue(new PlayerDeviceLost(seat));
        }
        // One that comes back by the same name still has to press join: it may be in other hands.
        s.at = s.at < 0 ? -1 : at;
    }

    private void join() {
        if (joinOf != all.bindings()) {
            joinOf = all.bindings();
            joinCodes.clear();
            for (String name : joinOf.actions().contains(JOIN) ? joinOf.actionInputs(JOIN) : USUAL) {
                joinCodes.add(InputNames.code(name));
            }
        }
        for (int i = 0; i < padCount; i++) {
            String id = pads.id(i);
            boolean known = id.equals(heldBy[i]);
            boolean was = !known || held[i];   // one held down while it is plugged in does not join
            heldBy[i] = id;
            held[i] = false;
            if (sits(id)) {
                held[i] = true;
                continue;
            }
            pads.read(i, values);
            for (int k = 0; k < joinCodes.size; k++) {
                int code = joinCodes.get(k);
                held[i] |= InputNames.isPad(code) && values[code - InputNames.PAD_BASE] > DefaultInput.PAD_PRESS;
            }
            if (held[i] && !was) {
                int lost = firstLost();
                int seat = lost >= 0 ? lost : joining ? firstFree() : -1;
                if (seat >= 0) {
                    sit(seats[seat], i);
                    for (int b = 0; b < DefaultInput.LSTICK; b++) {   // the buttons
                        if (values[b] > DefaultInput.PAD_PRESS) {
                            seats[seat].input.own.swallow(InputNames.PAD_BASE + b);
                        }
                    }
                    tell(seat, lost >= 0);
                }
            }
        }
        for (int i = padCount; i < PADS; i++) {
            heldBy[i] = null;
        }
        if (joining && !deskSits()) {
            IntArray heard = all.heard();
            for (int i = 0; i < heard.size; i++) {
                int code = heard.get(i) >>> 1;
                if ((heard.get(i) & 1) == 1 && joinCodes.contains(code)) {
                    int seat = firstFree();
                    if (seat >= 0) {
                        sit(seats[seat], -1);
                        seats[seat].input.own.swallow(code);
                        tell(seat, false);
                    }
                    return;
                }
            }
        }
    }

    private void tell(int seat, boolean again) {
        LOG.info("Seat " + seat + (again ? " has a gamepad again" : " is taken by " + seats[seat].device));
        events.queue(again ? new PlayerDeviceFound(seat) : new PlayerJoined(seat));
    }

    /** Whether a gamepad has a seat now, not only once had it. */
    private boolean sits(String id) {
        for (Seat s : seats) {
            if (id.equals(s.pad) && s.at >= 0) {
                return true;
            }
        }
        return false;
    }

    private boolean deskSits() {
        for (Seat s : seats) {
            if (s.input.desk) {
                return true;
            }
        }
        return false;
    }

    private int firstFree() {
        for (int i = 0; i < MOST; i++) {
            if (seats[i].device == null) {
                return i;
            }
        }
        return -1;
    }

    private int firstLost() {
        for (int i = 0; i < MOST; i++) {
            if (isLost(i)) {
                return i;
            }
        }
        return -1;
    }

    void beginFixedStep() {
        for (Seat s : seats) {
            s.input.own.beginFixedStep();
        }
    }

    void endFixedStep() {
        for (Seat s : seats) {
            s.input.own.endFixedStep();
        }
    }

    void releaseAll() {
        for (Seat s : seats) {
            s.input.own.releaseAll();
        }
    }
}
