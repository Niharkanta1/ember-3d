package dev.ember3d.editor;

/**
 * A phone, tablet or emulator that {@code adb} knows (F3-108).
 *
 * @param serial how {@code adb} calls it
 * @param name what a person calls it
 * @param android the version, for example 13; empty while it is not known
 * @param api its API level; 0 while it is not known
 */
record Device(String serial, String name, String android, int api, State state) {

    /** The oldest Android that is played on: 10. */
    static final int LEAST_API = 29;

    enum State { READY, NOT_ALLOWED, OFFLINE }

    /** Why nothing can be played on it, or null. */
    String problem() {
        return switch (state) {
            case NOT_ALLOWED -> "Allow USB debugging on the phone";
            case OFFLINE -> "It does not answer; unlock it, or plug it in again";
            case READY -> api < LEAST_API ? "Android " + android + " is too old; 10 is needed" : null;
        };
    }
}
