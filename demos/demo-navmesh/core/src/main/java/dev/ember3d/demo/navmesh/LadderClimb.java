package dev.ember3d.demo.navmesh;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntMap;
import dev.ember3d.core.Phase;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.ai.Walker;
import dev.ember3d.kit.ai.WalkerAtLink;
import dev.ember3d.kit.ai.WayKind;
import dev.ember3d.kit.character.CharacterController;

/**
 * Takes walkers up and down the ladder (F3-101): jumps and drops they do by themselves, at a ladder they wait for the
 * game ({@link WalkerAtLink}). Add it after the system that moves characters, whose step it takes back.
 */
final class LadderClimb extends EntitySystem {

    private static final float SPEED = 2.2f;

    private static final class Climb {
        final Vector3 at = new Vector3();
        final Vector3 end = new Vector3();
        /** Climbs first, then steps off; the other way round on the way down. */
        boolean up;
    }

    private final IntMap<Climb> climbs = new IntMap<>();

    LadderClimb(World world, EventBus events) {
        super(Phase.FIXED, world.family(Walker.class, Transform.class, CharacterController.class));
        events.on(WalkerAtLink.class, e -> {
            if (e.kind() == WayKind.LADDER && world.isAlive(e.entity())) {
                Climb c = new Climb();
                c.at.set(world.get(e.entity(), Transform.class).position);
                c.end.set(e.end());
                c.up = e.end().y > e.start().y;
                climbs.put(e.entity(), c);
            }
        });
    }

    int climbing() {
        return climbs.size;
    }

    @Override
    protected void process(int entity, float delta) {
        Climb c = climbs.size == 0 ? null : climbs.get(entity);
        if (c == null) {
            return;
        }
        float step = SPEED * delta;
        float x = c.end.x - c.at.x;
        float z = c.end.z - c.at.z;
        float away = (float) Math.sqrt(x * x + z * z);
        float rise = c.end.y - c.at.y;
        if (c.up ? Math.abs(rise) > step : away <= step) {
            c.at.y += Math.signum(rise) * Math.min(step, Math.abs(rise));
        } else if (away > step) {
            c.at.add(x / away * step, 0f, z / away * step);
        }
        world().get(entity, Transform.class).position.set(c.at);
        world().get(entity, CharacterController.class).velocity.setZero();
        if (c.at.dst2(c.end) <= 4f * step * step || !world().get(entity, Walker.class).onLink()) {
            climbs.remove(entity);
        }
    }
}
