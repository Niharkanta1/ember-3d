package dev.ember3d.demo.rpg;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.ai.Brains;
import dev.ember3d.kit.ai.Senses;
import dev.ember3d.kit.ai.Walker;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.kit.dialogue.Talk;
import dev.ember3d.kit.interaction.Interactable;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** Plays by a script, for runs that measure and for tests: walks, talks and uses things, step after step. */
class Pilot {

    private static final float NEAR = 1.9f;
    /** Whoever sees the player from so far is fought before anything else. */
    private static final float DANGER = 12f;
    /** Seconds that a line stays, so that one can read it; tests take none. */
    float lineSeconds;
    /** Which step it is at, for messages. */
    String doing = "";
    final World world;
    final Place place;
    private final Deque<Step> steps = new ArrayDeque<>();
    private float waited;

    private record Step(String name, BooleanSupplier done) {
    }

    Pilot(World world, Place place) {
        this.world = world;
        this.place = place;
        if (!world.has(place.player, Walker.class)) {
            world.add(place.player, new Walker());
        }
    }

    boolean done() {
        return steps.isEmpty();
    }

    /** How many steps are left. */
    int left() {
        return steps.size();
    }

    /** Leaves out what has been done, for a game that was loaded. */
    Pilot skip(int done) {
        for (int i = 0; i < done; i++) {
            steps.remove();
        }
        return this;
    }

    /** Each step or frame, when no system runs. */
    void update(float delta) {
        waited += delta;
        if (place.story.talks.current() == null && fights()) {
            return;
        }
        Step now = steps.peek();
        if (now != null) {
            doing = now.name();
            if (now.done().getAsBoolean()) {
                steps.remove();
                waited = 0f;
            }
        }
    }

    // ---- Fighting ------------------------------------------------------------------------------------------------

    /** Fights whoever is after the player and near; false if there is nobody. */
    private boolean fights() {
        int foe = near(DANGER);
        Fighter f = world.get(place.player, Fighter.class);
        if (foe == World.NONE) {
            f.block = false;
            return false;
        }
        Intent in = world.get(place.player, Intent.class);
        Vector3 here = place.at(place.player);
        Vector3 there = place.at(foe);
        Fighter other = world.get(foe, Fighter.class);
        float far = Vector3.dst(here.x, 0f, here.z, there.x, 0f, there.z);
        Health h = world.get(place.player, Health.class);
        if (h.current * 2 < h.max) {
            place.story.eat();
        }
        if (far > f.reach + 0.5f) {
            f.block = false;
            Brains.goTo(world, place.player, there);
            return true;
        }
        Brains.stop(world, place.player);
        in.moveX = 0f;
        in.moveZ = 0f;
        in.faceX = there.x - here.x;
        in.faceZ = there.z - here.z;
        boolean struck = other.act == Fighter.Act.STRIKES;
        f.block = struck && place.story.worn().wears("shield");
        f.dodge = struck && other.steady && !f.block && other.since > 0.35f && other.since < 0.5f;
        f.strike = !f.block;
        return true;
    }

    private int near(float most) {
        int out = World.NONE;
        float best = most;
        for (int i = 0; i < place.foes.alive.size; i++) {
            int each = place.foes.alive.get(i);
            float far = place.at(each).dst(place.at(place.player));
            Senses s = world.get(each, Senses.class);
            if (s.aware && far < best) {
                best = far;
                out = each;
            }
        }
        return out;
    }

    /** Seconds since the current step began, or since a line came. */
    float waited() {
        return waited;
    }

    Pilot then(String name, BooleanSupplier done) {
        steps.add(new Step(name, done));
        return this;
    }

    Pilot once(String name, Runnable what) {
        return then(name, () -> {
            what.run();
            return true;
        });
    }

    Pilot rest(float seconds) {
        return then("rest", () -> waited > seconds);
    }

    /** Walks to where something is, also while it moves. */
    Pilot walk(String name, float near, Supplier<Vector3> to) {
        return then("walk to " + name, () -> goTo(to.get(), near));
    }

    Pilot walk(String tag) {
        return walk(tag, 0.9f, () -> spot(tag));
    }

    Vector3 spot(String tag) {
        Vector3 out = new Vector3();
        if (!place.towards(tag, out)) {
            throw new IllegalStateException("no place " + tag);
        }
        return out;
    }

    /** True once near; the walker stops there. */
    boolean goTo(Vector3 to, float near) {
        Vector3 here = place.at(place.player);
        if (Vector3.dst2(here.x, 0f, here.z, to.x, 0f, to.z) < near * near) {
            Brains.stop(world, place.player);
            return true;
        }
        Brains.goTo(world, place.player, to);
        return false;
    }

    /** Goes to somebody and talks, with these choices; what comes after them is only listened to. */
    Pilot talk(String who, int... choices) {
        int person = place.level.find(who);
        walk(who, person == World.NONE ? NEAR : world.get(person,
                Interactable.class).range - 0.3f, () -> place.at(person));
        once("greet " + who, () -> {
            if (!place.story.use(person)) {
                throw new IllegalStateException(who + " does not talk");
            }
        });
        int[] next = {0};
        return then("talk to " + who, () -> {
            Talk talk = place.story.talks.current();
            if (talk == null) {
                if (next[0] < choices.length) {
                    throw new IllegalStateException(who + " gave no choice " + next[0]);
                }
                return true;
            }
            if (waited < lineSeconds) {
                return false;
            }
            waited = 0f;
            if (talk.choices().isEmpty()) {
                talk.next();
            } else if (next[0] < choices.length) {
                talk.choose(choices[next[0]++]);
            } else {
                talk.choose(talk.choices().size() - 1);   // goodbye
            }
            return false;
        });
    }

    /** Goes to a thing of the map and uses it. */
    Pilot use(String thing) {
        int entity = place.level.find(thing);
        walk(thing, 1.4f, () -> place.at(entity));
        return once("use " + thing, () -> {
            if (!place.story.use(entity)) {
                throw new IllegalStateException(thing + " cannot be used");
            }
        });
    }
}
