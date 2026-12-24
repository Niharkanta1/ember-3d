package dev.ember3d.render.internal;

/** What a model has its surroundings' light from (F3-154): up to two probes; null is the sky. */
final class ProbeChoice {
    ProbeState a;
    ProbeState b;
    /** The share of {@link #b}; {@link #a} has the rest. */
    float share;

    ProbeChoice() {
    }

    ProbeChoice(ProbeState only) {
        a = only;
    }
}
