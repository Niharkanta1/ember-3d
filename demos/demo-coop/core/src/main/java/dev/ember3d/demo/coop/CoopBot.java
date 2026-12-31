package dev.ember3d.demo.coop;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.collision.RayHit;
import dev.ember3d.core.Phase;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.character.CharacterMotor;
import dev.ember3d.kit.combat.Ammo;
import dev.ember3d.kit.common.Downed;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.navgrid.FlowField;

/**
 * Scripted people (F3-182): each fires at the nearest enemy in sight and keeps away from what comes near, fetches what
 * it needs, and helps up who lies, unless told not to. Writes the figures' {@link Intent}s, as a person's controls do.
 */
final class CoopBot extends EntitySystem {

    private static final float FLEE = 5f;
    private static final float FIRE = 13f;

    private final CoopGame game;
    private final boolean help;
    private final FlowField[] ways = new FlowField[CoopGame.MOST];
    private final Vector3 at = new Vector3();
    private final Vector3 other = new Vector3();
    private final Vector3 place = new Vector3();
    private final RayHit hit = new RayHit();
    private final Vector2 way = new Vector2();
    private final Vector2 move = new Vector2();
    private float time;

    CoopBot(CoopGame game, boolean help) {
        super(Phase.INPUT, game.world.family(Intent.class, Downed.class));
        this.game = game;
        this.help = help;
    }

    @Override
    protected void begin() {
        time += 1f / 60f;
    }

    @Override
    protected void process(int entity, float delta) {
        Downed d = world().get(entity, Downed.class);
        Intent in = world().get(entity, Intent.class);
        if (d.down) {
            return;
        }
        int seat = 0;
        while (seat < CoopGame.MOST && game.heroes[seat] != entity) {
            seat++;
        }
        if (seat == CoopGame.MOST) {
            return;
        }
        world().transforms().getWorldPosition(entity, at);
        shoot(entity, in);
        move.setZero();
        float danger = away();
        int friend = help ? lying(seat) : -1;
        if (friend >= 0 && (danger > 2f || !world().get(game.heroes[friend], Downed.class).isBeingHelped(entity))) {
            world().transforms().getWorldPosition(game.heroes[friend], other);
            if (at.dst2(other) < 1f) {
                move.setZero();   // kneels
            } else {
                follow(seat, other.x, other.z);
            }
        } else if (danger < FLEE) {
            circle();
            in.dodge = danger < 1.6f && !world().get(entity, CharacterMotor.class).dodging;
        } else if (!fetch(seat, entity)) {
            stroll(seat);
        }
        in.moveX = move.x;
        in.moveZ = move.y;
    }

    /** Aims at the nearest enemy that can be seen. */
    private void shoot(int entity, Intent in) {
        float best = FIRE * FIRE;
        int found = World.NONE;
        for (int i = 0; i < game.enemies.size; i++) {
            int e = game.enemies.get(i);
            world().transforms().getWorldPosition(e, other);
            float dx = other.x - at.x;
            float dz = other.z - at.z;
            float d2 = dx * dx + dz * dz;
            if (d2 < best && sees(e, dx, dz, (float) Math.sqrt(d2))) {
                best = d2;
                found = e;
            }
        }
        in.firing = found != World.NONE;
        if (found == World.NONE) {
            in.faceX = 0f;
            in.faceZ = 0f;
            Ammo ammo = world().get(entity, Ammo.class);
            ammo.reload |= ammo.loaded < ammo.magazine / 2 && ammo.canReload();
            return;
        }
        world().transforms().getWorldPosition(found, other);
        float length = (float) Math.sqrt(best) + 1e-4f;
        in.aimX = (other.x - at.x) / length;
        in.aimZ = (other.z - at.z) / length;
        in.faceX = in.aimX;
        in.faceZ = in.aimZ;
    }

    /** Whether nothing but figures stands between; {@code at} is the looker's place. */
    private boolean sees(int target, float dx, float dz, float distance) {
        float x = at.x;
        float z = at.z;
        float left = distance;
        for (int i = 0; i < 6 && left > 0.1f; i++) {
            if (!game.collision.raycast(x, z, dx / distance, dz / distance, left, 1f, ~0, hit)
                    || hit.entity == target) {
                return true;
            }
            if (world().get(hit.entity, Health.class) == null) {
                return false;
            }
            float step = hit.distance + 1.1f;   // past the figure
            x += dx / distance * step;
            z += dz / distance * step;
            left -= step;
        }
        return true;
    }

    /** {@link #move} points away from the enemies near by; the distance of the nearest. */
    private float away() {
        float nearest = Float.MAX_VALUE;
        for (int i = 0; i < game.enemies.size; i++) {
            world().transforms().getWorldPosition(game.enemies.get(i), other);
            float dx = at.x - other.x;
            float dz = at.z - other.z;
            float d = (float) Math.sqrt(dx * dx + dz * dz) + 1e-3f;
            nearest = Math.min(nearest, d);
            if (d < FLEE + 2f) {
                move.add(dx / (d * d), dz / (d * d));
            }
        }
        return nearest;
    }

    /** From straight away to the freest way near it, round the yard rather than into its corners. */
    private void circle() {
        float wanted = move.angleRad();
        float best = -Float.MAX_VALUE;
        float bx = 0f;
        float bz = 0f;
        for (int i = 0; i < 16; i++) {
            float a = i * (float) Math.PI / 8f;
            float x = (float) Math.cos(a);
            float z = (float) Math.sin(a);
            float score = (float) Math.cos(a - wanted);
            for (float step = 0.8f; step < 4f; step += 0.8f) {
                if (!free(at.x + x * step, at.z + z * step)) {
                    score -= 2.5f - 0.5f * step;
                    break;
                }
            }
            float ex = at.x + 3f * x;
            float ez = at.z + 3f * z;
            score -= 0.04f * (ex * ex / 2f + ez * ez) / 10f;
            for (int k = 0; k < game.enemies.size; k++) {
                world().transforms().getWorldPosition(game.enemies.get(k), other);
                float d2 = (other.x - ex) * (other.x - ex) + (other.z - ez) * (other.z - ez);
                score -= d2 < 9f ? (9f - d2) / 9f : 0f;
            }
            if (score > best) {
                best = score;
                bx = x;
                bz = z;
            }
        }
        move.set(bx, bz);
    }

    private boolean free(float x, float z) {
        int cx = game.yard.grid.cellX(x);
        int cz = game.yard.grid.cellZ(z);
        return game.yard.grid.inside(cx, cz) && game.yard.grid.isWalkable(cx, cz);
    }

    /** The seat of the nearest who lies and can be helped, unless a nearer friend goes; -1 for none. */
    private int lying(int seat) {
        int found = -1;
        float best = Float.MAX_VALUE;
        for (int s = 0; s < CoopGame.MOST; s++) {
            if (s == seat || !game.canBeHelped(s)) {
                continue;
            }
            float own = distance(game.heroes[s], at);
            boolean nearest = true;
            world().transforms().getWorldPosition(game.heroes[s], other);
            for (int f = 0; f < CoopGame.MOST; f++) {
                nearest &= f == seat || f == s || !game.stands(f) || distance(game.heroes[f], other) >= own;
            }
            if (nearest && own < best) {
                best = own;
                found = s;
            }
        }
        return found;
    }

    private float distance(int entity, Vector3 to) {
        return world().transforms().getWorldPosition(entity, place).dst2(to);
    }

    private boolean fetch(int seat, int entity) {
        Health h = world().get(entity, Health.class);
        Ammo ammo = world().get(entity, Ammo.class);
        IntArray packs = game.packs;
        int found = -1;
        float best = Float.MAX_VALUE;
        for (int i = 0; i < packs.size; i++) {
            boolean useful = game.packKind(i) == CoopGame.Pack.HEALTH ? h.current <= h.max - 2 : ammo.reserve < 120;
            float d = distance(packs.get(i), at);
            if (useful && d < best) {
                best = d;
                found = i;
            }
        }
        if (found < 0) {
            return false;
        }
        world().transforms().getWorldPosition(packs.get(found), other);
        follow(seat, other.x, other.z);
        return true;
    }

    /** Nothing to do: round the middle, each on a side of their own. */
    private void stroll(int seat) {
        float a = 0.25f * time + seat * (float) Math.PI / 2f;
        float x = 7f * (float) Math.sin(a);
        float z = 5.5f * (float) Math.cos(a);
        game.yard.free(x, z, other);
        if (Math.abs(other.x - at.x) + Math.abs(other.z - at.z) > 1f) {
            follow(seat, other.x, other.z);
        } else {
            move.setZero();
        }
    }

    private void follow(int seat, float x, float z) {
        if (ways[seat] == null) {
            ways[seat] = new FlowField(game.yard.grid);
        }
        if (!ways[seat].isGoal(x, z)) {
            ways[seat].setGoal(x, z);
        }
        ways[seat].update();
        float dx = x - at.x;
        float dz = z - at.z;
        if (dx * dx + dz * dz < 1.5f || !ways[seat].direction(at.x, at.z, way) || way.isZero()) {
            way.set(dx, dz).nor();
        }
        move.set(way);
    }
}
