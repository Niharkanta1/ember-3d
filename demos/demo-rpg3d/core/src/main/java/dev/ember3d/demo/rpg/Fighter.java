package dev.ember3d.demo.rpg;

import dev.ember3d.ecs.World;

/** Someone who strikes or shoots; what they fight with comes from the prefab, or for the player from what they wear. */
public final class Fighter {

    /** What they are doing. */
    enum Act { READY, STRIKES, RESTS, DODGES, REELS }

    /** The clip of a blow; its events {@code swing} and {@code swung}, or {@code release}, say when it hurts. */
    public String clip = "1H_Melee_Attack_Slice_Diagonal";
    /** Another one for every second blow; empty for none. */
    public String second = "";
    public float clipSpeed = 1f;
    public int damage = 2;
    /** Metres before the feet to the middle of the blow, and how wide it is. */
    public float reach = 1f;
    public float width = 0.8f;
    /** Shoots an arrow with its {@code Weapon}. */
    public boolean shoots;
    /** Seconds between two blows. */
    public float rest = 1f;
    /** A blow does not stop it. */
    public boolean steady;

    /** What input, a script or a brain asks for. */
    boolean strike;
    boolean block;
    boolean dodge;

    Act act = Act.READY;
    float since;
    int blows;
    boolean blocks;
    int hitbox = World.NONE;
    float dodgeX;
    float dodgeZ;

    boolean busy() {
        return act == Act.STRIKES || act == Act.DODGES || act == Act.REELS;
    }
}
