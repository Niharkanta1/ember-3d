package dev.ember3d.particles.internal;

import dev.ember3d.ecs.World;

/** An effect that plays (F3-120); used again for others. */
final class PlayedEffect {

    final int slot;
    /** Goes up with each use, so that old handles are nobody's. */
    int generation = 1;
    boolean used;
    String id;
    EffectData data;
    World world;
    Cloud[] clouds = new Cloud[0];
    float[] carry = new float[0];       // of the rate
    float[] walked = new float[0];      // metres that made no particle yet
    float[] shownLight = new float[0];
    double time;
    float speed = 1f;
    float scale = 1f;
    boolean once;                       // does not loop, whatever the file says
    boolean stopped;
    boolean away;                       // its world is not the one that is drawn
    boolean asleep;                     // too far away
    // its source
    float x;
    float y;
    float z;
    float wasX;
    float wasY;
    float wasZ;
    final float[] turn = new float[9];  // rows
    boolean followed;                   // by a component, which must ask for it each frame
    long asked;
    long stepped = -1;
    float distance;

    PlayedEffect(int slot) {
        this.slot = slot;
    }

    int handle() {
        return generation << EffectPool.SLOT_BITS | slot;
    }

    int alive() {
        int out = 0;
        for (int i = 0; data != null && i < data.emitters.length; i++) {
            out += clouds[i] == null ? 0 : clouds[i].count;
        }
        return out;
    }
}
