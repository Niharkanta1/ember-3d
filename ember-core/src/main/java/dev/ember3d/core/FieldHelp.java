package dev.ember3d.core;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * What the editor and the Blender add-on show beside a component's field (F3-107); it has no effect in the game. The
 * range limits dragging in the editor, not what a file or code may set. Optional, and read once when the component is
 * registered.
 *
 * <pre>{@code
 * @FieldHelp(value = "how far the light reaches", unit = "m", min = 0f)
 * public float range = 10f;
 * }</pre>
 */
@PublicApi
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface FieldHelp {

    /** One line, or empty. */
    String value() default "";

    /** Such as {@code "m"}, {@code "deg"} or {@code "s"}; empty for none. */
    String unit() default "";

    float min() default -Float.MAX_VALUE;

    float max() default Float.MAX_VALUE;
}
