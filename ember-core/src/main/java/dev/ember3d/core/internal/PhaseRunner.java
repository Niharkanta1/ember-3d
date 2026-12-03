package dev.ember3d.core.internal;

import dev.ember3d.core.Phase;

/** Receives each phase of a frame from the {@link GameLoop}, in order. */
@FunctionalInterface
public interface PhaseRunner {

    void run(Phase phase);
}
