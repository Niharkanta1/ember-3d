package dev.ember3d.devtools.internal.editor;

/** One change the editor can do and take back (F3-055). Both must set exact values, so undo never drifts. */
interface Edit {

    void apply();

    void revert();

    /** A short name for the toolbar, for example {@code "Move barrel-1"}. */
    String label();
}
