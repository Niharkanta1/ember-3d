package dev.ember3d.kit.ai;

import dev.ember3d.core.PublicApi;

/**
 * A small state machine (F3-030): {@link #state} names one of the {@link AiState}s registered with the
 * {@link BrainSystem}, which enters it, updates it every fixed step and follows the name it returns.
 */
@PublicApi
public final class Brain {
    /** The current state's name. */
    public String state = "";
    /** Seconds in the current state. */
    public float stateTime;

    String requested;

    /** Asks to change to another state at the next step. */
    public void change(String state) {
        requested = state;
    }
}
