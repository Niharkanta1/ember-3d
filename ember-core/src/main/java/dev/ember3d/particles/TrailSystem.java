package dev.ember3d.particles;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.particles.internal.ParticlePool;
import dev.ember3d.particles.internal.RibbonPool;
import java.util.Objects;

/**
 * Draws all {@link Trail}s, {@link BladeTrail}s and {@link Beam}s of a scene (F3-121), in {@code RENDER}, where things
 * are drawn.
 */
@PublicApi
public final class TrailSystem extends EntitySystem {

    private final RibbonPool ribbons;
    private final Family blades;
    private final Family beams;
    private final Vector3 from = new Vector3();
    private final Vector3 to = new Vector3();

    /** @param particles {@code context.particles()} */
    public TrailSystem(World world, Particles particles) {
        super(Phase.RENDER, world.family(Trail.class, Transform.class));
        Objects.requireNonNull(particles, "particles");
        if (!(particles instanceof ParticlePool)) {
            throw new IllegalArgumentException("TrailSystem needs the engine's particles, context.particles()");
        }
        ribbons = ((ParticlePool) particles).ribbons();
        blades = world.family(BladeTrail.class, Transform.class);
        beams = world.family(Beam.class, Transform.class);
    }

    @Override
    protected void process(int entity, float delta) {
        Trail t = world().get(entity, Trail.class);
        follow(entity, t.followed, t.style, t.active, t.bone, t.offset, null);
    }

    @Override
    protected void end() {
        IntArray entities = blades.entities();
        for (int i = 0; i < entities.size; i++) {
            int e = entities.get(i);
            BladeTrail t = world().get(e, BladeTrail.class);
            follow(e, t.followed, t.style, t.active, t.bone, t.base, t.tip);
        }
        entities = beams.entities();
        for (int i = 0; i < entities.size; i++) {
            beam(entities.get(i));
        }
    }

    private void follow(int entity, Trail.Followed f, String style, boolean active, String bone, Vector3 a,
            Vector3 b) {
        int jumps = 0;
        for (int e = entity; e != World.NONE;) {   // it jumps with what it hangs on
            Transform t = world().get(e, Transform.class);
            jumps += t.jumps();
            e = t.getParent();
        }
        if (f.handle != 0 && (!active || style == null || !style.equals(f.style) || jumps != f.jumps)) {
            ribbons.release(f.handle);
            f.handle = 0;
        }
        f.jumps = jumps;
        if (!active || style == null) {
            return;
        }
        if (f.handle == 0) {
            f.style = style;
            f.handle = ribbons.start(style, world());
        }
        ribbons.follow(f.handle, entity, bone, a, b);
    }

    private void beam(int entity) {
        Beam beam = world().get(entity, Beam.class);
        Trail.Followed f = beam.followed;
        int target = beam.target == null ? World.NONE : beam.target.entity(world());
        boolean active = beam.active && beam.style != null && (beam.target == null || target != World.NONE);
        if (f.handle != 0 && (!active || !beam.style.equals(f.style))) {
            ribbons.remove(f.handle);
            f.handle = 0;
        }
        if (!active) {
            return;
        }
        if (f.handle == 0) {
            f.style = beam.style;
            f.handle = ribbons.beam(beam.style, world(), 0f);
        }
        from.set(beam.offset).mul(world().get(entity, Transform.class).renderMatrix());
        to.set(beam.end).mul(world().get(target == World.NONE ? entity : target, Transform.class).renderMatrix());
        ribbons.hold(f.handle, from, to);
    }
}
