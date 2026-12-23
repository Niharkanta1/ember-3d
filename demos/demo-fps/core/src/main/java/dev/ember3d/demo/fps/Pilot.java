package dev.ember3d.demo.fps;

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

/**
 * A script that plays the level (F3-131), by the kit's own means for enemies: it walks to the switch, the gate and the
 * goal, and fights from cover on the way, or stands in the open and shoots.
 */
final class Pilot {

    private static final float WOUNDED = 0.45f;
    /** Degrees that shots go aside of one who stands in the open: nobody aims as well as a script. */
    private static final float FROM_THE_HIP = 4f;

    private final DepotPlay play;
    private final World world;
    private final Vector3 to = new Vector3();
    private final boolean fromCover;
    private int objective = -1;

    /** Before the level is loaded, or after; {@link #begin} when it is. */
    Pilot(DepotPlay play, boolean fromCover) {
        this.play = play;
        this.fromCover = fromCover;
        world = play.world;
        play.brains().state("pilot-go", go());
        play.brains().state("pilot-cover", Brains.takeCover(play.cover, null, "pilot-shoot", "pilot-go"));
        play.brains().state("pilot-shoot", Brains.peekAndShoot(play.cover, null, "pilot-cover", null, "pilot-go"));
        play.brains().state("pilot-stand", stand());
    }

    void begin() {
        int e = play.player;
        world.add(e, new Intent());
        world.add(e, new Walker());
        Senses s = world.add(e, new Senses());
        s.range = 34f;
        s.fieldOfView = 200f;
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
    void update() {
        if (play.lost || play.won || !fromCover) {
            return;
        }
        Health h = world.get(play.player, Health.class);
        CoverUser u = world.get(play.player, CoverUser.class);
        boolean wounded = h.current < h.max * WOUNDED;
        boolean empty = play.guns[play.gun].ammo.reloadLeft > 0f;
        u.hideSeconds = wounded ? 7f : empty ? 2f : 0.7f;
        if (play.guns[play.gun].ammo.loaded < 12 && !u.peeking) {
            play.guns[play.gun].ammo.reload = true;
        }
    }

    /** 0 the switch, 1 the gate, 2 the goal. */
    private int next() {
        if (play.locks.openers.size > 0 && play.locks.waits(0)) {
            to.set(play.at(play.locks.openers.get(0)));
            return 0;
        }
        if (play.locks.gates.size > 0 && play.locks.opens(0)) {
            to.set(play.at(play.locks.gates.get(0))).add(0f, 0f, -1.3f);
            return 1;
        }
        to.set(play.goal);
        return 2;
    }

    private AiState go() {
        return new AiState() {
            @Override
            public void enter(int entity, World w) {
                objective = -1;
            }

            @Override
            public String update(int entity, World w, float delta) {
                if (w.get(entity, Senses.class).aware) {
                    return "pilot-cover";
                }
                int now = next();
                if (now != objective) {
                    objective = now;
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
