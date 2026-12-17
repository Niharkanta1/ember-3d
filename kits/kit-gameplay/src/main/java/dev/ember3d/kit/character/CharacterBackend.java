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

    /** Whether the character has room with its feet at a place. */
    boolean fits(int entity, Vector3 feet);

    /**
     * Finds what a ball, or a ray with radius 0, meets first on its way; the character itself does not count.
     *
     * @param mask the layers that count (bit {@code 1 << layer})
     */
    boolean cast(int entity, Vector3 from, Vector3 to, float radius, int mask, CharacterHit out);
}
