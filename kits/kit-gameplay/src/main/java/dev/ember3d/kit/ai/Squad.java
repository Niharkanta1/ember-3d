package dev.ember3d.kit.ai;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntIntMap;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;

/**
 * Some that fight together (F3-130): what one sees the others know soon after, and only a few shoot or change their
 * place at once. The {@link SquadSystem} makes it for the entities with a {@link SquadMember} of its number.
 */
@PublicApi
public final class Squad {

    /** Who asked for a permit so many steps ago wants it no more. */
    private static final int WAITS = 20;

    /** So many shoot at once. */
    public int shooters = 2;
    /** So many change from one place to another at once. */
    public int movers = 1;
    /** What one sees the others know after so many seconds. */
    public float tellSeconds = 0.6f;

    /** The enemy that one of them saw last, or {@link World#NONE}. */
    public int target = World.NONE;
    /** Where that was. */
    public final Vector3 lastSeen = new Vector3();
    /** How long ago, in seconds. */
    public float sinceSeen = Float.MAX_VALUE;

    /** Since one of them threw a grenade. */
    float sinceThrow = Float.MAX_VALUE;

    /** Those alive, in this step. */
    final IntArray members = new IntArray();
    /** For how long the target has been seen without a longer pause. */
    float known;
    float roles;
    private final Permits shoot = new Permits();
    private final Permits move = new Permits();

    Squad() {
    }

    public int size() {
        return members.size;
    }

    public int member(int index) {
        return members.get(index);
    }

    /** Whether a member may shoot now; it keeps the permit until {@link #doneShooting}. Ask in each step. */
    public boolean mayShoot(int member) {
        return shoot.ask(member, shooters);
    }

    public void doneShooting(int member) {
        shoot.back(member);
    }

    /** Whether a member may change its place now; it keeps the permit until {@link #doneMoving}. */
    public boolean mayMove(int member) {
        return move.ask(member, movers);
    }

    public void doneMoving(int member) {
        move.back(member);
    }

    /** Whether one may throw a grenade now, so many seconds after the last one of the squad; it has thrown it then. */
    boolean mayThrow(float every) {
        if (sinceThrow < every) {
            return false;
        }
        sinceThrow = 0f;
        return true;
    }

    /** How many have a permit to shoot. */
    public int shooting() {
        return shoot.have.size;
    }

    void step() {
        shoot.step(members);
        move.step(members);
    }

    /** First come, first served. */
    private static final class Permits {

        final IntArray have = new IntArray();
        private final IntArray waiting = new IntArray();
        private final IntIntMap asked = new IntIntMap();
        private int now;

        boolean ask(int member, int most) {
            if (have.contains(member)) {
                return true;
            }
            asked.put(member, now);
            if (!waiting.contains(member)) {
                waiting.add(member);
            }
            if (waiting.indexOf(member) >= most - have.size) {
                return false;
            }
            waiting.removeValue(member);
            have.add(member);
            return true;
        }

        void back(int member) {
            have.removeValue(member);
            waiting.removeValue(member);
        }

        void step(IntArray members) {
            now++;
            for (int i = have.size - 1; i >= 0; i--) {
                if (!members.contains(have.get(i))) {
                    have.removeIndex(i);
                }
            }
            for (int i = waiting.size - 1; i >= 0; i--) {
                int m = waiting.get(i);
                if (!members.contains(m) || now - asked.get(m, now) > WAITS) {
                    waiting.removeIndex(i);
                }
            }
        }
    }
}
