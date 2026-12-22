package dev.ember3d.render;

import dev.ember3d.core.FieldHelp;
import dev.ember3d.core.PublicApi;

/**
 * Makes its entity's {@link PointLight} or {@link SpotLight} flicker like a flame (F3-074). A component: add it beside
 * the light, whose own values are not changed. It stands still in a paused game. In prefab JSON:
 * {@code "PointLight": { "range": 6 }, "Flicker": { "amount": 0.3, "speed": 7 }}.
 */
@PublicApi
public final class Flicker {

    /** The most that is taken from the light's intensity, as a share of it, 0 to 1. */
    @FieldHelp(value = "how much of the light comes and goes", min = 0f, max = 1f)
    public float amount = 0.3f;
    /** Changes per second, about; 0 or more. */
    @FieldHelp(min = 0f)
    public float speed = 6f;
    /**
     * Metres by which the light wanders to each side, 0 or more: what is lit nearby seems to move with the flame. The
     * entity stays where it is.
     */
    @FieldHelp(value = "how far the light wanders", unit = "m", min = 0f)
    public float move;
}
