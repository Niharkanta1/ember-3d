package dev.ember3d.demo.wilds;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.animation.AnimationEvent;
import dev.ember3d.animation.AnimationLayer;
import dev.ember3d.core.Phase;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.common.Damaged;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Hitbox;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.kit.common.Team;
import dev.ember3d.physics.RigidBody;

/**
 * Blows, as in demo-rpg3d without shield, bow and dodging: a clip whose events switch a {@link Hitbox} before the
 * fighter. It is before the character's movement.
 */
final class FightSystem extends EntitySystem {

    static final int BLOW_LAYER = 3;
    /** After so long a blow is over, even if its clip never said so. */
    private static final float LONGEST = 2.6f;
    private static final float REELS = 0.35f;
    private static final float SLOWER = 0.3f;

    FightSystem(World world, EventBus events) {
        super(Phase.FIXED, world.family(Fighter.class, Intent.class));
        events.on(AnimationEvent.class, this::passed);
        events.on(Damaged.class, this::hurt);
    }

    @Override
    protected void process(int entity, float delta) {
        Fighter f = world().get(entity, Fighter.class);
        Intent in = world().get(entity, Intent.class);
        f.since += delta;
        if (world().get(entity, Health.class).dead) {
            f.strike = false;
            return;
        }
        switch (f.act) {
            case READY -> {
                if (f.strike) {
                    act(f, Fighter.Act.STRIKES);
                    play(entity, f.blows++ % 2 == 1 && !f.second.isEmpty() ? f.second : f.clip, f.clipSpeed);
                }
            }
            case STRIKES -> {
                in.moveX *= SLOWER;
                in.moveZ *= SLOWER;
                if (f.since > LONGEST) {
                    over(f);
                }
            }
            case RESTS -> {
                if (f.since > f.rest) {
                    act(f, Fighter.Act.READY);
                }
            }
            case REELS -> {
                in.moveX = 0f;
                in.moveZ = 0f;
                if (f.since > REELS) {
                    act(f, Fighter.Act.READY);
                }
            }
        }
        f.strike = false;
        follow(entity, f);
    }

    private static void act(Fighter f, Fighter.Act next) {
        f.act = next;
        f.since = 0f;
    }

    private void play(int entity, String clip, float speed) {
        AnimationLayer layer = world().get(entity, AnimationLayer.class);
        layer.loop = false;
        layer.speed = speed;
        layer.play(clip);
    }

    private void passed(AnimationEvent e) {
        Fighter f = world().isAlive(e.entity()) ? world().get(e.entity(), Fighter.class) : null;
        if (f == null || f.act != Fighter.Act.STRIKES) {
            return;
        }
        if (e.name().equals("swing")) {
            Hitbox box = world().get(box(e.entity(), f), Hitbox.class);
            box.damage = f.damage;
            box.active = true;
            box.restart();
        } else if (e.name().equals("swung")) {
            over(f);
        }
    }

    private void over(Fighter f) {
        act(f, Fighter.Act.RESTS);
        if (f.hitbox != World.NONE && world().isAlive(f.hitbox)) {
            world().get(f.hitbox, Hitbox.class).active = false;
        }
    }

    private int box(int entity, Fighter f) {
        if (f.hitbox == World.NONE || !world().isAlive(f.hitbox)) {
            f.hitbox = world().create();
            world().add(f.hitbox, new Transform());
            RigidBody body = world().add(f.hitbox, new RigidBody());
            body.type = RigidBody.Type.KINEMATIC;
            body.trigger = true;
            body.layer = BLOW_LAYER;
            body.halfExtents.set(f.width, 0.7f, f.reach * 0.75f);
            world().add(f.hitbox, new Hitbox()).active = false;
            world().add(f.hitbox, new Team()).id = world().get(entity, Team.class).id;
        }
        follow(entity, f);
        return f.hitbox;
    }

    private void follow(int entity, Fighter f) {
        if (f.hitbox == World.NONE || !world().isAlive(f.hitbox)) {
            return;
        }
        Vector3 at = world().get(entity, Transform.class).position;
        float yaw = world().get(entity, CharacterController.class).yaw;
        Transform t = world().get(f.hitbox, Transform.class);
        t.position.set(at.x + MathUtils.sinDeg(yaw) * f.reach, at.y + 0.9f, at.z + MathUtils.cosDeg(yaw) * f.reach);
        t.setRotation(yaw, 0f, 0f);
    }

    private void hurt(Damaged d) {
        Fighter f = world().isAlive(d.target()) ? world().get(d.target(), Fighter.class) : null;
        if (f != null && d.healthLeft() > 0) {
            over(f);
            act(f, Fighter.Act.REELS);
            play(d.target(), "Hit_A", 1.6f);
        }
    }

    /** Takes away what somebody struck with, when they are gone. */
    void forget(int entity) {
        Fighter f = world().get(entity, Fighter.class);
        if (f != null && f.hitbox != World.NONE && world().isAlive(f.hitbox)) {
            world().destroy(f.hitbox);
            f.hitbox = World.NONE;
        }
    }
}
