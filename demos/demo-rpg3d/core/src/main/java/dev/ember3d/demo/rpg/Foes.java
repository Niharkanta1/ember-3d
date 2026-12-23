package dev.ember3d.demo.rpg;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.animation.AnimationLayer;
import dev.ember3d.animation.AnimationStates;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.ai.AiState;
import dev.ember3d.kit.ai.Brain;
import dev.ember3d.kit.ai.Brains;
import dev.ember3d.kit.ai.Senses;
import dev.ember3d.kit.ai.Walker;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.common.Damaged;
import dev.ember3d.kit.common.Died;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Hurtbox;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.kit.common.Lifetime;
import dev.ember3d.physics.CapsuleBody;
import java.util.function.IntConsumer;

/** The bones of the crypt: they stand until they see or feel somebody, come near, and strike by turns. */
final class Foes {

    private static final float LIES = 6f;
    private static final float ARCHER_NEAR = 4.5f;
    private static final float ARCHER_FAR = 11f;
    private static final int STRIKE_AT_ONCE = 2;

    /** Told of each that falls. */
    IntConsumer fell = entity -> { };
    final IntArray alive = new IntArray();
    private final World world;
    private final FightSystem fights;
    private final Vector3 away = new Vector3();

    Foes(World world, EventBus events, FightSystem fights) {
        this.world = world;
        this.fights = fights;
        events.on(Damaged.class, this::felt);
        events.on(Died.class, d -> {
            if (alive.removeValue(d.entity())) {
                fell.accept(d.entity());
                fall(d.entity());
            }
        });
    }

    void add(int foe) {
        alive.add(foe);
    }

    /** Whoever is hit knows from where, wherever it looks. */
    private void felt(Damaged d) {
        Senses s = alive.contains(d.target()) ? world.get(d.target(), Senses.class) : null;
        if (s != null && !s.aware && d.source() != World.NONE && world.isAlive(d.source())) {
            Vector3 from = world.get(d.source(), Transform.class).position;
            s.lastX = from.x;
            s.lastZ = from.z;
            s.sinceSeen = 0f;
            Intent in = world.get(d.target(), Intent.class);
            in.faceX = from.x - world.get(d.target(), Transform.class).position.x;
            in.faceZ = from.z - world.get(d.target(), Transform.class).position.z;
        }
    }

    private void fall(int foe) {
        fights.forget(foe);
        for (Class<?> part : new Class<?>[] {Brain.class, Walker.class, Senses.class, Intent.class, Fighter.class,
            CharacterController.class, Hurtbox.class, CapsuleBody.class}) {   // the dead stand in nobody's way
            world.remove(foe, part);
        }
        AnimationLayer layer = world.get(foe, AnimationLayer.class);
        layer.loop = false;
        layer.clip = null;
        AnimationStates states = world.get(foe, AnimationStates.class);
        states.set("dead", true);
        world.add(foe, new Lifetime()).seconds = LIES;
    }

    /** Stands, and looks to where it hears or felt something. */
    AiState guard() {
        return (entity, w, delta) -> {
            Senses s = w.get(entity, Senses.class);
            if (s.aware) {
                return "fight";
            }
            if (s.hears) {
                Vector3 here = w.get(entity, Transform.class).position;
                Intent in = w.get(entity, Intent.class);
                in.faceX = s.heardX - here.x;
                in.faceZ = s.heardZ - here.z;
            }
            return null;
        };
    }

    AiState fight() {
        return new AiState() {
            @Override
            public String update(int entity, World w, float delta) {
                Senses s = w.get(entity, Senses.class);
                if (!s.aware || s.target == World.NONE || !w.isAlive(s.target)
                        || w.get(s.target, Health.class).dead) {
                    return "guard";
                }
                Fighter f = w.get(entity, Fighter.class);
                Vector3 here = w.get(entity, Transform.class).position;
                Vector3 there = w.get(s.target, Transform.class).position;
                float far = Vector3.dst(here.x, 0f, here.z, there.x, 0f, there.z);
                float comes = f.shoots ? s.seeing ? ARCHER_FAR : 1f : f.reach + 0.55f;
                if (far > comes) {
                    Brains.follow(w, entity, s.target);
                    return null;
                }
                if (f.shoots && far < ARCHER_NEAR && !f.busy()) {
                    away.set(here).sub(there).setLength(4f).add(here);
                    Brains.goTo(w, entity, away);
                    if (w.get(entity, CharacterController.class).velocity.len2() > 1f || f.since < 0.5f) {
                        return null;
                    }   // in a corner it shoots
                }
                Brains.stop(w, entity);
                Intent in = w.get(entity, Intent.class);
                in.moveX = 0f;
                in.moveZ = 0f;
                in.faceX = there.x - here.x;
                in.faceZ = there.z - here.z;
                in.aimX = in.faceX;
                in.aimZ = in.faceZ;
                f.strike = f.shoots || f.steady || striking() < STRIKE_AT_ONCE;
                return null;
            }

            @Override
            public void exit(int entity, World w) {
                Brains.stop(w, entity);
            }
        };
    }

    private int striking() {
        int out = 0;
        for (int i = 0; i < alive.size; i++) {
            Fighter f = world.get(alive.get(i), Fighter.class);
            out += f != null && !f.shoots && f.act == Fighter.Act.STRIKES ? 1 : 0;
        }
        return out;
    }
}
