package dev.ember3d.demo.shooter;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.ai.AiState;
import dev.ember3d.kit.ai.Brain;
import dev.ember3d.kit.ai.Brains;
import dev.ember3d.kit.ai.CoverUser;
import dev.ember3d.kit.ai.Senses;
import dev.ember3d.kit.ai.Walker;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Intent;
import java.util.function.Supplier;

/**
 * A script that plays the level (F3-131), by the kit's own means for enemies: it walks to the switch, the gate and the
 * goal, and fights from cover on the way, or stands in the open and shoots.
 */
public final class Pilot {

    /** Degrees that shots go aside of one who stands in the open: nobody aims as well as a script. */
    private static final float FROM_THE_HIP = 4f;

    /** Seconds behind the same cover after which it goes on without an end of the fight, and for how long. */
    private static final float STALEMATE = 25f;
    private static final float PUSHES = 5f;

    /** Hurt below this share of its health it stays hidden for longer. */
    public float careful = 0.45f;
    /** How wide it sees, degrees: a player looks round, and hears who comes. */
    public float sees = 200f;
    private final LevelPlay play;
    private final World world;
    private final Vector3 to = new Vector3();
    private final boolean fromCover;
    private final Supplier<Vector3> way;
    private final Vector3 objective = new Vector3();
    private final Vector3 stood = new Vector3();
    private float waited;
    private float pushing;

    /** Before the level is loaded, or after; {@link #begin} when it is. */
    public Pilot(LevelPlay play, boolean fromCover) {
        this(play, fromCover, null);
    }

    /** @param way where to go now, for a level with an order of its own; null: switch, gate, goal */
    public Pilot(LevelPlay play, boolean fromCover, Supplier<Vector3> way) {
        this.way = way;
        this.play = play;
        this.fromCover = fromCover;
        world = play.world;
        play.brains().state("pilot-go", go());
        play.brains().state("pilot-cover", Brains.takeCover(play.cover, null, "pilot-shoot", "pilot-go"));
        play.brains().state("pilot-shoot", Brains.peekAndShoot(play.cover, null, "pilot-cover", null, "pilot-go"));
        play.brains().state("pilot-stand", stand());
    }

    public void begin() {
        int e = play.player;
        world.add(e, new Intent());
        world.add(e, new Walker());
        Senses s = world.add(e, new Senses());
        s.range = 34f;
        s.fieldOfView = sees;
        s.eyeHeight = 1.5f;
        s.interval = 0.1f;
        s.memorySeconds = 4f;
        s.hearing = 0f;
        CoverUser u = world.add(e, new CoverUser());
        u.peekSeconds = 1.8f;
        u.peeks = 2;
        u.aimHeight = 1.3f;
        play.guns[play.gun].weapon.muzzleHeight = 1.5f;
        play.guns[play.gun].weapon.muzzleDistance = 0.2f;
        if (!fromCover) {
            play.guns[play.gun].weapon.spread = FROM_THE_HIP;
        }
        world.add(e, new Brain()).state = fromCover ? "pilot-go" : "pilot-stand";
    }

    /** Each frame. */
    public void update(float delta) {
        if (play.lost || play.won || !fromCover) {
            return;
        }
        Health h = world.get(play.player, Health.class);
        CoverUser u = world.get(play.player, CoverUser.class);
        boolean wounded = h.current < h.max * careful;
        boolean empty = play.guns[play.gun].ammo.reloadLeft > 0f;
        u.hideSeconds = wounded ? 7f : empty ? 2f : 0.7f;
        if (play.guns[play.gun].ammo.loaded < 12 && !u.peeking) {
            play.guns[play.gun].ammo.reload = true;
        }
        pushOn(wounded, delta);
    }

    /** Two who never hit each other from their covers would stay there for good. */
    private void pushOn(boolean wounded, float delta) {
        Vector3 here = play.at(play.player);
        if (here.dst2(stood) > 9f) {
            stood.set(here);
            waited = 0f;
        }
        waited += delta;
        pushing -= delta;
        if (waited > STALEMATE && !wounded && pushing <= 0f) {
            waited = 0f;
            pushing = PUSHES;
            world.get(play.player, Brain.class).change("pilot-go");
        }
    }

    /** To the switch, the gate or the goal. */
    private Vector3 next() {
        if (way != null) {
            return to.set(way.get());
        }
        if (play.locks.openers.size > 0 && play.locks.waits(0)) {
            return to.set(play.at(play.locks.openers.get(0)));
        }
        if (play.locks.gates.size > 0 && play.locks.opens(0)) {
            return to.set(play.at(play.locks.gates.get(0))).add(0f, 0f, -1.3f);
        }
        return to.set(play.goal);
    }

    private AiState go() {
        return new AiState() {
            @Override
            public void enter(int entity, World w) {
                objective.set(0f, -1000f, 0f);
            }

            @Override
            public String update(int entity, World w, float delta) {
                if (w.get(entity, Senses.class).aware && pushing <= 0f) {
                    return "pilot-cover";
                }
                Vector3 now = next();
                if (now.dst2(objective) > 0.01f) {
                    objective.set(now);
                    w.get(entity, Walker.class).goTo(to);
                }
                return null;
            }

            @Override
            public void exit(int entity, World w) {
                w.get(entity, Walker.class).stop();
            }
        };
    }

    /** Shoots at whom it sees, and does not move. */
    private AiState stand() {
        return (entity, w, delta) -> {
            Senses s = w.get(entity, Senses.class);
            Intent in = w.get(entity, Intent.class);
            in.firing = s.seeing && w.isAlive(s.target);
            if (in.firing) {
                Vector3 here = w.get(entity, Transform.class).position;
                Vector3 there = w.get(s.target, Transform.class).position;
                in.aimX = there.x - here.x;
                in.aimZ = there.z - here.z;
                in.aimY = there.y + 0.6f - here.y - 1.5f;
                in.faceX = in.aimX;
                in.faceZ = in.aimZ;
            }
            return null;
        };
    }
}
