package dev.ember3d.particles.internal;

import dev.ember3d.ecs.World;
import dev.ember3d.render.DecalStyle;

/** What effects need of the game around them (F3-120); the app connects it. */
public interface EffectHost {

    /** The world that is drawn and played, or null. */
    World world();

    /** Whether a world that is not drawn now, such as one under a pause menu, comes back. */
    boolean lives(World world);

    /** Whether the world has a ground of its own; otherwise it is flat at the effect's place. */
    boolean hasGround();

    /** The height of the ground, or NaN where there is none. */
    float ground(float x, float z);

    void sound(String id, float x, float y, float z, float volume);

    void decal(DecalStyle style, float x, float y, float z, float normalX, float normalY, float normalZ, float turn);

    /** Without a game. */
    EffectHost NONE = new EffectHost() {
        @Override
        public World world() {
            return null;
        }

        @Override
        public boolean lives(World world) {
            return false;
        }

        @Override
        public boolean hasGround() {
            return false;
        }

        @Override
        public float ground(float x, float z) {
            return Float.NaN;
        }

        @Override
        public void sound(String id, float x, float y, float z, float volume) {
        }

        @Override
        public void decal(DecalStyle style, float x, float y, float z, float normalX, float normalY, float normalZ,
                float turn) {
        }
    };
}
