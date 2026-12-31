package dev.ember3d.input.internal;

/** Every connected gamepad by itself (F3-180); a fake one in tests. */
public interface GamepadList {

    /** Looks which gamepads are there; once a frame, before the others. */
    int refresh();

    /** The same as long as the gamepad stays connected, and another for each. */
    String id(int gamepad);

    String name(int gamepad);

    /** Writes a gamepad's values as {@link GamepadSource#poll} does. */
    void read(int gamepad, float[] values);
}
