package dev.ember3d.kit.character;

import dev.ember3d.core.PublicApi;

/**
 * Lets the entity's {@link CharacterController} and abilities drive its {@code AnimationStates} (F3-069), a component;
 * {@link CharacterAnimationSystem} does it. From data: {@code "CharacterAnimation": {}}. It sets these parameters, each
 * only when the state machine's file declares it:
 *
 * <ul>
 *   <li>{@code speed} (float): m/s over the ground, without what a platform adds; {@code rise} (float): m/s upwards;
 *       {@code grounded} (bool); {@code ahead} and {@code aside} (float): m/s to its front and to its right, for one
 *       that faces another way than it goes (F3-161);</li>
 *   <li>{@code slide} (bool): down a wall, {@link WallMoves}; {@code hang}, {@code climb} (bool) and
 *       {@code climbProgress} (float, 0 to 1): {@link LedgeGrab};</li>
 *   <li>{@code jump}, {@code airJump}, {@code wallJump} (trigger): {@link Jumped};</li>
 *   <li>{@code land} (trigger): {@link Landed} with at least {@link #landSpeed}.</li>
 * </ul>
 */
@PublicApi
public final class CharacterAnimation {

    /** A landing slower than this many metres per second is none for the {@code land} trigger. */
    public float landSpeed = 4f;
}
