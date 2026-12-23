package dev.ember3d.kit.ai;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.animation.AnimationLayer;
import dev.ember3d.animation.Animator;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Intent;

/** Goes where {@link Schedules} says and does there what is due; the state of {@link Brains#schedule}. */
final class ScheduleState implements AiState {

    /** It arrives so near to its spot, metres. */
    private static final float ARRIVES = 0.25f;
    /** When it cannot get nearer, this will do, metres. */
    private static final float NEAR = 1f;
    /** A door it cannot get to, in a crowd, is reached from here, metres. */
    private static final float AT_DOOR = 1.5f;
    private static final float FADE = 0.3f;

    private final Schedules schedules;
    private final String onSight;
    private final Vector3 at = new Vector3();

    ScheduleState(Schedules schedules, String onSight) {
        this.schedules = schedules;
        this.onSight = onSight;
    }

    @Override
    public void enter(int entity, World world) {
        Walker walker = Brains.walker(world, entity);
        Schedule s = world.get(entity, Schedule.class);
        if (s != null) {
            s.arrivalBefore = walker.arrivalDistance;
        }
        walker.arrivalDistance = ARRIVES;
    }

    @Override
    public void exit(int entity, World world) {
        Walker walker = Brains.walker(world, entity);
        walker.stop();
        Schedule s = world.get(entity, Schedule.class);
        if (s != null) {
            walker.arrivalDistance = s.arrivalBefore;
            s.there = false;
            silence(entity, world, s);
        }
    }

    @Override
    public String update(int entity, World world, float delta) {
        if (Brains.sees(world, entity, onSight)) {
            return onSight;
        }
        Schedule s = world.get(entity, Schedule.class);
        Walker walker = Brains.walker(world, entity);
        if (s == null || s.due == null || s.here && !s.placed) {
            walker.stop();
            if (s != null) {
                silence(entity, world, s);
            }
            return null;
        }
        world.transforms().getWorldPosition(entity, at);
        if (!s.here) {
            silence(entity, world, s);
            Schedules.Place door = s.door.isEmpty() ? null : schedules.place(s.door);
            if (door == null) {
                s.leaving = true;
            } else {
                walker.goTo(door.middle);
                s.leaving = arrived(walker, door.middle, AT_DOOR);
            }
            return null;
        }
        if (s.there && Schedules.flat(at, s.spot) > NEAR) {   // pushed away
            s.there = false;
        }
        if (!s.there) {
            silence(entity, world, s);
            walker.goTo(s.spot);
            if (arrived(walker, s.spot, NEAR)) {
                s.there = true;
                walker.stop();
            }
            return null;
        }
        Intent in = world.get(entity, Intent.class);
        if (in != null) {
            in.faceX = s.facing.x;
            in.faceZ = s.facing.z;
        }
        if (s.seat >= 0) {
            play(entity, world, s);
        }
        return null;
    }

    private boolean arrived(Walker walker, Vector3 to, float near) {
        return walker.state == Walker.State.ARRIVED && walker.target.equals(to)
                || walker.state == Walker.State.NO_WAY && Schedules.flat(at, to) < near
                        && Math.abs(at.y - to.y) < NEAR;
    }

    private static void play(int entity, World world, Schedule s) {
        String clip = s.due.clip();
        if (clip.isEmpty() || !world.has(entity, Animator.class)) {
            return;
        }
        AnimationLayer layer = world.get(entity, AnimationLayer.class);
        if (layer == null) {
            layer = new AnimationLayer();
            layer.fadeIn = FADE;
            layer.fadeOut = FADE;
            world.add(entity, layer);
        }
        if (!s.plays) {
            s.plays = true;
            s.maskBefore = layer.mask;
        }
        if (!clip.equals(layer.clip) || !layer.loop) {   // also after a conversation has played another one over it
            layer.mask = null;
            layer.clip = clip;
            layer.loop = true;
        }
    }

    private static void silence(int entity, World world, Schedule s) {
        if (!s.plays) {
            return;
        }
        s.plays = false;
        AnimationLayer layer = world.get(entity, AnimationLayer.class);
        if (layer != null) {
            layer.clip = null;
            layer.loop = false;
            layer.mask = s.maskBefore;
        }
    }
}
