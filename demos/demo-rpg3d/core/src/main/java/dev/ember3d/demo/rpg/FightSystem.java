package dev.ember3d.demo.rpg;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.animation.AnimationEvent;
import dev.ember3d.animation.AnimationLayer;
import dev.ember3d.core.Phase;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.ai.Brain;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.combat.ProjectileSystem;
import dev.ember3d.kit.combat.Weapon;
import dev.ember3d.kit.common.Busy;
import dev.ember3d.kit.common.Damaged;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Hitbox;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.kit.common.Team;
import dev.ember3d.physics.RigidBody;
import java.util.function.IntPredicate;

/**
 * Blows, shots, dodging and the shield (F3-137). A blow is a clip whose events switch a {@link Hitbox} before the
 * fighter; a dodge moves them and nothing hurts them meanwhile. It is before the character's movement.
 */
final class FightSystem extends EntitySystem {

    /** After so long a blow is over, even if its clip never said so. */
    private static final float LONGEST = 2.6f;
    private static final float REELS = 0.35f;
    private static final float DODGE_SECONDS = 0.4f;
    private static final float DODGE_SPEED = 8.5f;
    private static final float SLOWER = 0.3f;
    private static final float BEHIND_SHIELD = 0.5f;
    private static final float STRIKES_FROM = 3f;
    private static final String BODY = "upper";

    private final ProjectileSystem projectiles;
    private final Family fighters;
    /** Whether somebody has an arrow, and takes it. */
    IntPredicate hasArrow = entity -> true;
    IntPredicate takesArrow = entity -> true;
    /** What the player wears takes so much off each blow. */
    int armour;

    FightSystem(World world, EventBus events, ProjectileSystem projectiles) {
        super(Phase.FIXED, world.family(Fighter.class, Intent.class));
        this.projectiles = projectiles;
        fighters = world.family(Fighter.class, Brain.class);
        events.on(AnimationEvent.class, this::passed);
        events.on(Damaged.class, this::hurt);
    }

    @Override
    protected void process(int entity, float delta) {
        Fighter f = world().get(entity, Fighter.class);
        Intent in = world().get(entity, Intent.class);
        f.since += delta;
        if (world().has(entity, Busy.class) || world().get(entity, Health.class).dead) {
            f.strike = false;
            f.dodge = false;
            return;
        }
        switch (f.act) {
            case READY -> ready(entity, f, in);
            case STRIKES -> {
                if (f.since > LONGEST) {
                    over(f);
                }
            }
            case RESTS -> {
                if (f.since > f.rest) {
                    act(f, Fighter.Act.READY);
                }
                if (f.dodge) {
                    dodge(entity, f, in);
                }
            }
            case DODGES -> {
                CharacterController c = world().get(entity, CharacterController.class);
                c.takeMotion(f.dodgeX * DODGE_SPEED * delta, 0f, f.dodgeZ * DODGE_SPEED * delta, 0f);
                if (f.since > DODGE_SECONDS) {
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
        if (f.act == Fighter.Act.STRIKES) {
            in.moveX *= SLOWER;
            in.moveZ *= SLOWER;
        }
        shield(entity, f, in);
        f.strike = false;
        f.dodge = false;
        follow(entity, f);
    }

    private static void act(Fighter f, Fighter.Act next) {
        f.act = next;
        f.since = 0f;
    }

    private void ready(int entity, Fighter f, Intent in) {
        if (f.dodge) {
            dodge(entity, f, in);
        } else if (f.strike && (!f.shoots || hasArrow.test(entity))) {
            act(f, Fighter.Act.STRIKES);
            AnimationLayer layer = layer(entity);
            layer.mask = BODY;
            layer.loop = false;
            layer.speed = f.clipSpeed;
            layer.play(f.blows++ % 2 == 1 && !f.second.isEmpty() ? f.second : f.clip);
        }
    }

    private AnimationLayer layer(int entity) {
        AnimationLayer layer = world().get(entity, AnimationLayer.class);
        if (layer == null) {
            throw new IllegalStateException(world().name(entity) + " fights and has no AnimationLayer");
        }
        return layer;
    }

    private void dodge(int entity, Fighter f, Intent in) {
        float x = in.moveX;
        float z = in.moveZ;
        float yaw = world().get(entity, CharacterController.class).yaw;
        if (x * x + z * z < 0.05f) {   // back, away from what one looks at
            x = -MathUtils.sinDeg(yaw);
            z = -MathUtils.cosDeg(yaw);
        }
        float length = (float) Math.sqrt(x * x + z * z);
        f.dodgeX = x / length;
        f.dodgeZ = z / length;
        act(f, Fighter.Act.DODGES);
        float ahead = f.dodgeX * MathUtils.sinDeg(yaw) + f.dodgeZ * MathUtils.cosDeg(yaw);
        AnimationLayer layer = layer(entity);
        layer.mask = null;
        layer.loop = false;
        layer.speed = 1f;
        layer.play(ahead < -0.4f ? "Dodge_Backward" : "Dodge_Forward");
        Health h = world().get(entity, Health.class);
        h.invulnerableLeft = Math.max(h.invulnerableLeft, DODGE_SECONDS);
    }

    /** Behind the shield nothing from the front hurts. */
    private void shield(int entity, Fighter f, Intent in) {
        boolean up = f.block && !f.busy();
        if (up) {
            in.moveX *= BEHIND_SHIELD;
            in.moveZ *= BEHIND_SHIELD;
        }
        world().get(entity, Health.class).damageMultiplier = up && covered(entity) ? 0 : 1;
        if (up != f.blocks) {
            f.blocks = up;
            AnimationLayer layer = layer(entity);
            if (up || f.act != Fighter.Act.STRIKES && f.act != Fighter.Act.DODGES) {
                layer.mask = BODY;
                layer.speed = 1f;
                layer.loop = up;
                layer.clip = up ? "Blocking" : null;
            }
        }
    }

    /** Whether the shield is between: somebody is before it, and nobody strikes from behind. */
    private boolean covered(int entity) {
        Vector3 at = world().get(entity, Transform.class).position;
        float yaw = world().get(entity, CharacterController.class).yaw;
        IntArray all = fighters.entities();
        for (int i = 0; i < all.size; i++) {
            Vector3 it = world().get(all.get(i), Transform.class).position;
            float x = it.x - at.x;
            float z = it.z - at.z;
            float far = (float) Math.sqrt(x * x + z * z);
            boolean before = x * MathUtils.sinDeg(yaw) + z * MathUtils.cosDeg(yaw) > 0.25f * far;
            if (!before && world().get(all.get(i), Fighter.class).act == Fighter.Act.STRIKES && far < STRIKES_FROM) {
                return false;
            }
        }
        return true;
    }

    // ---- Blows ---------------------------------------------------------------------------------------------------

    private void passed(AnimationEvent e) {
        Fighter f = world().isAlive(e.entity()) ? world().get(e.entity(), Fighter.class) : null;
        if (f == null || f.act != Fighter.Act.STRIKES) {
            return;
        }
        switch (e.name()) {
            case "swing" -> {
                Hitbox box = world().get(box(e.entity(), f), Hitbox.class);
                box.damage = against(e.entity(), f);
                box.active = true;
                box.restart();
            }
            case "swung" -> over(f);
            case "release" -> {
                if (f.shoots) {
                    release(e.entity(), f);
                }
                over(f);
            }
            default -> { }
        }
    }

    /** An arrow, with a little arc, to where they aim or look. */
    private void release(int entity, Fighter f) {
        Weapon w = world().get(entity, Weapon.class);
        if (w == null || !takesArrow.test(entity)) {
            return;
        }
        Intent in = world().get(entity, Intent.class);
        float yaw = world().get(entity, CharacterController.class).yaw;
        float x = in.aimX == 0f && in.aimZ == 0f ? MathUtils.sinDeg(yaw) : in.aimX;
        float z = in.aimX == 0f && in.aimZ == 0f ? MathUtils.cosDeg(yaw) : in.aimZ;
        float length = (float) Math.sqrt(x * x + z * z);
        w.damage = against(entity, f);
        Vector3 at = world().get(entity, Transform.class).position;
        int arrow = projectiles.fire(w, entity, at.x + x / length * w.muzzleDistance, at.y + w.muzzleHeight,
                at.z + z / length * w.muzzleDistance, x / length, in.aimY, z / length);
        world().get(arrow, Transform.class).setRotation(MathUtils.atan2(x, z) * MathUtils.radiansToDegrees, 0f, 0f)
                .skipInterpolation();
    }

    /** The damage of a blow: the player's armour takes some of it away, never all. */
    private int against(int entity, Fighter f) {
        return world().has(entity, Brain.class) ? Math.max(1, f.damage - armour) : f.damage;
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
            body.layer = Place.BLOW_LAYER;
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
        if (f != null && !f.steady && f.act != Fighter.Act.DODGES && d.healthLeft() > 0) {
            over(f);
            act(f, Fighter.Act.REELS);
            AnimationLayer layer = layer(d.target());
            layer.mask = BODY;
            layer.loop = false;
            layer.speed = 1.6f;
            layer.play("Hit_A");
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
