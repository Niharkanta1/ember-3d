package dev.ember3d.kit.selection;

import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntityRef;
import java.util.Objects;

/**
 * What units are told to do (F3-145): a kind, and a place or a target. All who get the same object act as a group. The
 * kit's own kinds are the constants here; a game may add words of its own.
 *
 * @param kind such as {@link #MOVE}
 * @param x metres; of the place, or where the target was
 * @param z metres
 * @param target null for a place
 * @param yaw degrees the group faces on arriving; {@code NaN} for the way it came
 * @param detail a word more, such as the formation or the building to put up; may be empty
 */
@PublicApi
public record Order(String kind, float x, float z, EntityRef target, float yaw, String detail) {

    public static final String MOVE = "move";
    /** Goes to a target and fights it. */
    public static final String ATTACK = "attack";
    /** Goes to a place and fights what it meets. */
    public static final String ATTACK_MOVE = "attack-move";
    /** Goes to and fro between here and the place. */
    public static final String PATROL = "patrol";
    /** Stays where it is, whatever comes, until another order. */
    public static final String HOLD = "hold";
    /** Forgets all orders. */
    public static final String STOP = "stop";

    public Order {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(detail, "detail");
    }

    /** An order without a place, such as {@link #HOLD}. */
    public static Order of(String kind) {
        return new Order(kind, 0f, 0f, null, Float.NaN, "");
    }

    public static Order at(String kind, float x, float z) {
        return new Order(kind, x, z, null, Float.NaN, "");
    }

    public static Order to(String kind, EntityRef target, float x, float z) {
        return new Order(kind, x, z, Objects.requireNonNull(target, "target"), Float.NaN, "");
    }

    /** The same, facing somewhere on arriving. */
    public Order facing(float degrees) {
        return new Order(kind, x, z, target, degrees, detail);
    }

    /** The same with a word more. */
    public Order with(String word) {
        return new Order(kind, x, z, target, yaw, word);
    }

    public boolean is(String other) {
        return kind.equals(other);
    }
}
