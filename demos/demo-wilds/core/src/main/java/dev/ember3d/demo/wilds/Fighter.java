package dev.ember3d.demo.wilds;

import dev.ember3d.ecs.World;

/** Someone who strikes with what is in their hand. */
public final class Fighter {

    /** What they are doing. */
    enum Act { READY, STRIKES, RESTS, REELS }

    /** The clip of a blow; its events {@code swing} and {@code swung} say when it hurts. */
    public String clip = "1H_Melee_Attack_Slice_Diagonal";
    /** Another one for every second blow; empty for none. */
    public String second = "";
    public float clipSpeed = 1f;
    public int damage = 2;
    /** Metres before the feet to the middle of the blow, and how wide it is. */
    public float reach = 1f;
    public float width = 0.8f;
    /** Seconds between two blows. */
    public float rest = 1f;

    /** What input, a script or a brain asks for. */
    boolean strike;
    Act act = Act.READY;
    float since;
    int blows;
    int hitbox = World.NONE;
}
