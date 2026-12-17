package dev.ember3d.demo.platformer.component;

/** A zone with a sky, light and weather of its own. Of those
 * the hero is in, the one it came into last is shown. */
public final class EnvironmentZone {

    /** The ID of an environment asset. */
    public String environment;

    /** Seconds the change takes. */
    public float blendSeconds = 2.5f;
}
