package dev.ember3d.kit.character;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;

/**
 * Moves characters through the world for {@link CharacterControllerSystem}, free of any physics library (F3-064).
 * {@code PhysicsCharacters} (kit-physics) is the one for games; tests can write a simple one.
 */
@PublicApi
public interface CharacterBackend {

    /** The component a character needs besides its {@link CharacterController}. */
    Class<?> marker();

    /**
     * Moves a character for a step, writes its place into its {@code Transform} and what it met into {@code out}.
     *
     * @param velocity metres per second; with {@code stick} relative to what it stands on
     * @param stick    it keeps to the ground, down slopes and steps too, and is carried by it
     * @return false if it cannot move it, after saying why in the log; {@code out} is then left alone
     */
    boolean move(int entity, Vector3 velocity, boolean stick, float delta, CharacterMove out);

    /**
     * The same, going through one body: a ledge the character holds on to, which is moved only after it and would be in
     * the way (F3-065).
     */
    default boolean move(int entity, Vector3 velocity, boolean stick, float delta, int through, CharacterMove out) {
        return move(entity, velocity, stick, delta, out);
    }

    /** The character's radius in metres. */
    float radius(int entity);

    /** The character's height in metres. */
    float height(int entity);

    /** Degrees; it can stand on ground up to this steep. */
    float maxSlope(int entity);

    /** The layers it collides with (bit {@code 1 << layer}); what it can stand on, for {@link GroundShadowSystem}. */
    default int mask(int entity) {
        return ~0;
    }

    /** Lets it fall through the one-way body it stands on (F3-065); false if it stands on none. */
    default boolean dropThrough(int entity) {
        return false;
    }

    /** How deep the water at the character's feet is, in metres; 0 when dry (F3-082). */
    default float waterDepth(int entity) {
        return 0f;
    }

    /**
     * Whether the ground under a place near the character lies under water too deep to step in, and deeper than where it
     * is now: out of deep water it may always walk.
     *
     * @param feet where its feet would be, at the height they have now
     */
    default boolean tooDeep(int entity, Vector3 feet) {
        return false;
    }

    /**
     * Where a point in the world is on a body that a {@link #cast} met, for {@link #follow}.
     *
     * @return false if the entity has no body to hold on to
     */
    boolean hold(int body, Vector3 point, Vector3 local);

    /**
     * Where that point of the body will be in the world after the step of {@code delta} seconds that begins now, also
     * when the body moves and turns.
     *
     * @return false if the body is gone
     */
    boolean follow(int body, Vector3 local, float delta, Vector3 out);

    /**
     * Makes the character so many metres high, with its feet where they are (F3-127).
     *
     * @return false if it has no room for that, or the backend cannot do it; nothing changes then
     */
    default boolean resize(int entity, float height) {
        return false;
    }

    /** Whether the character has room with its feet at a place. */
    boolean fits(int entity, Vector3 feet);

    /**
     * Finds what a ball, or a ray with radius 0, meets first on its way; the character itself does not count.
     *
     * @param mask the layers that count (bit {@code 1 << layer})
     */
    boolean cast(int entity, Vector3 from, Vector3 to, float radius, int mask, CharacterHit out);
}
