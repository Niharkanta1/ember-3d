package dev.ember3d.input;

import dev.ember3d.core.PublicApi;

/**
 * Up to {@value #MOST} people at one computer or phone (F3-180): each has a seat with an {@link Input} of its own that
 * hears only its devices, a gamepad or the keyboard with mouse and touch. {@code context.playerInputs()} gives it.
 *
 * <pre>{@code
 * PlayerInputs seats = context.playerInputs();
 * seats.setJoining(true);                                   // in the lobby
 * events.on(PlayerJoined.class, e -> spawnHero(e.seat()));
 * events.on(PlayerDeviceLost.class, e -> pause(e.seat()));
 * world.addSystem(new TwinStickControlSystem(world, seats));   // reads TwinStickControl.seat
 * }</pre>
 *
 * <p>{@code context.input()} goes on hearing all devices together, for menus and games for one. The seats follow its
 * bindings and contexts. A person takes the lowest free seat with <em>join</em>: the action of that name in the
 * bindings file, or {@code PAD_START}, {@code PAD_A} and {@code ENTER} without one. That press does nothing else in the
 * seat's input. Seats stay when the scene changes; empty them in the game's menu.
 */
@PublicApi
public interface PlayerInputs {

    /** The most seats there are. */
    int MOST = 4;

    /**
     * A seat's input, always the same object. Nothing is pressed in it while nobody has the seat. Bindings, contexts,
     * the touch layout and the capture hook belong to everybody: change them on {@code context.input()}; here that is
     * an {@link UnsupportedOperationException}. {@link Input#setMouseCaught} works only for the seat with the mouse.
     *
     * @throws IllegalArgumentException if the seat is not 0 to 3
     */
    Input input(int seat);

    /** Whether people may take free seats with <em>join</em>; false at first. A lost gamepad's seat can always be. */
    void setJoining(boolean joining);

    boolean joining();

    /**
     * Gives a seat to a device yourself; no event tells of it. {@code KEYBOARD}, {@code MOUSE} and {@code TOUCH} are
     * one device here.
     *
     * @param gamepad which of the {@link #gamepads()} connected now; not used for the others
     * @throws IllegalStateException if the device sits elsewhere already
     */
    void seat(int seat, InputDevice device, int gamepad);

    /** Empties a seat; what was held in it is let go. */
    void leave(int seat);

    /** Empties all seats. */
    void leaveAll();

    /** Whether somebody has the seat, also while their gamepad is away. */
    boolean isTaken(int seat);

    /** Whether the seat's gamepad is away; any free one takes the seat back with <em>join</em>. */
    boolean isLost(int seat);

    /** Seats taken. */
    int count();

    /** {@code GAMEPAD}, or {@code KEYBOARD} for keyboard, mouse and touch; null for a free seat. */
    InputDevice device(int seat);

    /** Gamepads connected now. */
    int gamepads();
}
