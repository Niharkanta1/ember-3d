package dev.ember3d.demo.levels;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.nav.NavFilter;
import dev.ember3d.nav.NavMeshPath;
import dev.ember3d.nav.NavQuery;

/**
 * Plays a level to its end for the tests and the phone's measurement (F3-117): goes to every key and switch it has a
 * way to, to the gates these open, then to the goal, on the navmesh, with the player's own steps.
 */
final class ScriptedWalker {

    private static final float LOOK_AGAIN = 0.4f;
    /** Seconds of a step to the side. */
    private static final float ASIDE = 0.15f;

    private final LevelPlay play;
    private final NavQuery query;
    private final NavFilter filter = new NavFilter();
    private final NavMeshPath path = new NavMeshPath();
    private final Vector3 target = new Vector3();
    private final Vector3 corner = new Vector3();
    private final Vector3 before = new Vector3();
    private float wait;
    private float aside;
    private int next;

    ScriptedWalker(LevelPlay play) {
        this.play = play;
        query = new NavQuery(play.mesh);
    }

    /** Before the frame's systems. */
    void update(float delta) {
        Vector3 here = play.at(play.player);
        wait -= delta;
        if (wait <= 0f) {
            wait = LOOK_AGAIN;
            aside = here.dst2(before) < 0.01f && !path.partial() ? ASIDE : 0f;   // it hangs at a post, say
            before.set(here);
            choose();
            query.findPath(here, target, filter, path);
            next = 0;
        }
        CharacterController body = play.world.get(play.player, CharacterController.class);
        body.moveX = 0f;
        body.moveZ = 0f;
        for (; next < path.size(); next++) {
            path.corner(next, corner);
            float dx = corner.x - here.x;
            float dz = corner.z - here.z;
            float away = (float) Math.sqrt(dx * dx + dz * dz);
            if (away > 0.2f) {
                aside -= delta;
                body.moveX = (aside > 0f ? -dz : dx) / away;
                body.moveZ = (aside > 0f ? dx : dz) / away;
                return;
            }
        }
    }

    private void choose() {
        Vector3 here = play.at(play.player);
        for (int i = 0; i < play.locks.openers.size; i++) {
            if (play.locks.waits(i) && play.locks.openers.get(i) != World.NONE) {
                target.set(play.world.get(play.locks.openers.get(i), Transform.class).position);
                query.findPath(here, target, filter, path);
                if (path.size() > 0 && !path.partial()) {
                    return;
                }
            }
        }
        for (int i = 0; i < play.locks.gates.size; i++) {   // it opens when the player is near
            if (play.locks.opens(i)) {
                target.set(play.at(play.locks.gates.get(i)));
                query.findPath(here, target, filter, path);
                if (path.size() > 0 && path.corner(path.size() - 1, corner).dst2(target) < Locks.REACH * Locks.REACH) {
                    return;
                }
            }
        }
        target.set(play.goal);
    }
}
