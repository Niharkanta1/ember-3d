package dev.ember3d.devtools.internal.editor;

/**
 * One change the editor can do and take back (F3-055, F3-103). Both must set exact values, so undo never drifts. An
 * edit holds only what it changes, and nothing of a game's classes when its document outlives the game.
 */
interface Edit {

    void apply();

    void revert();

    /** A short name for the menu and the toolbar, for example {@code "Move barrel-1"}. */
    String label();

    /** About how much memory it holds, for the limit on all undo steps. */
    default long bytes() {
        return 200;
    }

    /** Whether nothing is different after it, so that it needs no step. */
    default boolean changesNothing() {
        return false;
    }
}
