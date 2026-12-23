package dev.ember3d.kit.dialogue;

import dev.ember3d.core.PublicApi;

/**
 * Game code called from an Ink {@code EXTERNAL} function (F3-132; Ember2D F-021).
 * Arguments and result are Ink values.
 */
@PublicApi
@FunctionalInterface
public interface DialogueFunction {

    /** @return the function's value in Ink (may be null for none) */
    Object call(Object... args);
}
