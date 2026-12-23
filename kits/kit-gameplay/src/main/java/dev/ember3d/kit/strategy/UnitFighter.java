package dev.ember3d.kit.strategy;

import dev.ember3d.core.FieldHelp;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntityRef;

/**
 * Fights by order and by itself (F3-147), driven by {@link UnitFightSystem}. A tower has one without a {@link Unit}: it
 * stays where it is. Whom it may fight and how much it hurts them is said by the {@link DamageTable}.
 */
@PublicApi
public final class UnitFighter {
    @FieldHelp("a row of damage.json: sword, arrow, ram")
    public String weapon = "sword";
    @FieldHelp(value = "of a strike, before the table", min = 0f)
    public int damage = 10;
    @FieldHelp(value = "from edge to edge", unit = "m", min = 0f)
    public float range = 0.6f;
    @FieldHelp(value = "from one strike to the next", unit = "s", min = 0.05f)
    public float every = 1f;
    @FieldHelp(value = "from the start of a strike until it lands or flies", unit = "s", min = 0f)
    public float strikeAfter = 0.4f;
    @FieldHelp(value = "of what it shoots; 0 for a blow", unit = "m/s", min = 0f)
    public float shotSpeed;
    @FieldHelp(value = "how far it notices enemies", unit = "m", min = 0f)
    public float look = 9f;
    @FieldHelp(value = "how far from its place it follows them when DEFENSIVE", unit = "m", min = 0f)
    public float chase = 8f;
    public Mood mood = Mood.AGGRESSIVE;

    /** Runtime: strikes begun, for the animation. */
    public int strikes;

    // Runtime state of UnitFightSystem.
    EntityRef target;
    boolean engaged;
    float cooldown;
    float strikeLeft = -1f;
    boolean hasPost;
    float postX;
    float postZ;
    boolean returning;
    int serial = -1;
    float lastX;
    float lastZ;
    float chased;

    /** Whom it fights, or null. */
    public EntityRef target() {
        return target;
    }

    /** Whether it is fighting or on its way to somebody. */
    public boolean fighting() {
        return engaged;
    }
}
