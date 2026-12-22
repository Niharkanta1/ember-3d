package dev.ember3d.app;

import dev.ember3d.ecs.World;
import dev.ember3d.particles.internal.EffectHost;
import dev.ember3d.render.DecalStyle;
import dev.ember3d.terrain.Terrain;

/** The game around the effects that play (F3-120): its scenes, terrain, sounds and decals. */
final class GameEffects implements EffectHost {

    private final EngineContext context;

    GameEffects(EngineContext context) {
        this.context = context;
    }

    @Override
    public World world() {
        return context.scenes().currentWorld();
    }

    @Override
    public boolean lives(World world) {
        return world != null && context.scenes().holds(world);
    }

    @Override
    public boolean hasGround() {
        World world = world();
        return world != null && Terrain.isIn(world);
    }

    @Override
    public float ground(float x, float z) {
        World world = world();
        return world == null ? Float.NaN : Terrain.heightIn(world, x, z);
    }

    @Override
    public void sound(String id, float x, float y, float z, float volume) {
        context.audio().playAt(id, x, y, z, volume, 1f);
    }

    @Override
    public void decal(DecalStyle style, float x, float y, float z, float normalX, float normalY, float normalZ,
            float turn) {
        if (context.rendererOrNull() != null) {
            context.renderer().decals().spawn(style, x, y, z, normalX, normalY, normalZ, turn);
        }
    }
}
