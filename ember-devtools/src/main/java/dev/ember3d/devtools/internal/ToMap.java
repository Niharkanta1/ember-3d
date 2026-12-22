package dev.ember3d.devtools.internal;

import dev.ember3d.devtools.internal.editor.GameValue;

/** Takes values of the played game into the map it was made from (F3-108). */
public interface ToMap {

    /** Opens the map when needed, and changes the object in it as one step. */
    void take(GameValue value);
}
