package dev.ember3d.kit.combat;

import dev.ember3d.core.PublicApi;

/**
 * Reloading step by step (F3-163), beside an {@link Ammo}: the magazine comes out, a full one goes in and, when no round
 * was left in the barrel, the bolt is pulled. Whoever breaks it off, by taking back {@link Ammo#reload}, goes on later
 * with the step that was not done. The rounds of the old magazine go back to the reserve; the one in the barrel stays.
 * {@link WeaponSystem} does it and sends a {@link ReloadStep} at the beginning of each, for clips and sounds.
 */
@PublicApi
public final class ReloadSteps {

    public enum Step { NONE, OUT, IN, BOLT }

    /** Seconds of each step; {@link Ammo#reloadSeconds} is not used. */
    public float outSeconds = 0.7f;
    public float inSeconds = 0.9f;
    public float boltSeconds = 0.5f;

    /** Written: what is going on. */
    public Step step = Step.NONE;
    /** Written: of this step, seconds left. */
    public float left;
    /** Written: there is no magazine in it. */
    public boolean open;
    /** Written: the bolt has to be pulled before it fires. */
    public boolean uncocked;

    /** What comes next if it reloads, or {@link Step#NONE}. */
    Step next(Ammo ammo) {
        if (open) {
            return Step.IN;
        }
        if (uncocked && ammo.loaded > 0) {
            return Step.BOLT;
        }
        return ammo.canReload() ? Step.OUT : Step.NONE;
    }

    float seconds(Step of) {
        return Math.max(0f, switch (of) {
            case NONE -> 0f;
            case OUT -> outSeconds;
            case IN -> inSeconds;
            case BOLT -> boltSeconds;
        });
    }
}
