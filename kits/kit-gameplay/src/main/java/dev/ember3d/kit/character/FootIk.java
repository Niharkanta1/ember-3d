package dev.ember3d.kit.character;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.animation.LimbIk;
import dev.ember3d.core.PublicApi;

/**
 * Puts a character's feet on the ground that is really there (F3-161): on stairs one foot is higher, on slopes they are
 * tilted, and while it stands they stay where they are. A component beside a {@link CharacterController} and an
 * {@code Animator}; {@link FootIkSystem} does it.
 */
@PublicApi
public final class FootIk {

    /** Upper bone, lower bone, foot. */
    public String[] rightLeg = {"upperleg.r", "lowerleg.r", "foot.r"};
    public String[] leftLeg = {"upperleg.l", "lowerleg.l", "foot.l"};
    /** The bone that both legs hang on; it goes down as far as the lower foot needs. */
    public String hips = "hips";
    /** Ground so much higher or lower than the character's own place is reached, in metres. */
    public float most = 0.35f;
    /** How fast the feet follow the ground, per second. */
    public float follow = 14f;
    /** From 0, the feet as the clips have them, to 1. */
    public float weight = 1f;

    final Foot right = new Foot();
    final Foot left = new Foot();
    float down;
    float stands;
    float yaw;

    /** One foot's state. */
    static final class Foot {
        LimbIk leg;
        /** How much higher the ground is than the character's place, eased. */
        float higher;
        final Vector3 normal = new Vector3(0f, 1f, 0f);
        /** Where it stands, from the character's place. */
        boolean kept;
        final Vector3 keeps = new Vector3();
    }
}
