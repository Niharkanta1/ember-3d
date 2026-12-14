package dev.ember3d.kit.stats;

import dev.ember3d.core.PublicApi;
import java.util.Objects;

/**
 * A change to one attribute (F3-045): its kind and value, the source it belongs to (an upgrade, a buff, an item; used
 * to count stacks and to remove it) and its duration in seconds of game time, 0 for permanent.
 */
@PublicApi
public record Modifier(String attribute, ModifierKind kind, float value, String source, float seconds) {

    public Modifier {
        if (attribute == null || attribute.isBlank()) {
            throw new IllegalArgumentException("A modifier needs an attribute");
        }
        if (source == null || source.isBlank()) {
            throw new IllegalArgumentException("A modifier of " + attribute + " needs a source");
        }
        Objects.requireNonNull(kind, "kind");
        if (!Float.isFinite(value)) {
            throw new IllegalArgumentException("Modifier of " + attribute + ": value must be finite (was " + value + ")");
        }
        if (!(seconds >= 0f) || Float.isInfinite(seconds)) {
            throw new IllegalArgumentException("Modifier of " + attribute + ": seconds must be 0 or more (was "
                    + seconds + ")");
        }
    }

    /** Adds {@code value} to the attribute's base. */
    public static Modifier add(String attribute, float value, String source) {
        return new Modifier(attribute, ModifierKind.ADD, value, source, 0f);
    }

    /** Adds {@code fraction} (0.2 = +20%) to the attribute's summed percentage. */
    public static Modifier multiply(String attribute, float fraction, String source) {
        return new Modifier(attribute, ModifierKind.MULTIPLY, fraction, source, 0f);
    }

    /** Sets the attribute to {@code value} while it lasts. */
    public static Modifier override(String attribute, float value, String source) {
        return new Modifier(attribute, ModifierKind.OVERRIDE, value, source, 0f);
    }

    /** The same modifier lasting {@code seconds} of game time. */
    public Modifier timed(float seconds) {
        return new Modifier(attribute, kind, value, source, seconds);
    }

    /** Whether it runs out. */
    public boolean isTimed() {
        return seconds > 0f;
    }
}
