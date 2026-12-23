package dev.ember3d.kit.ai;

import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;
import java.util.Objects;

/**
 * Ready states for brains that walk with a {@link Walker} (F3-100), the same on a grid and on a navmesh. Those that
 * watch for enemies need {@link Senses}.
 *
 * <pre>{@code
 * brains.state("patrol", Brains.patrol(1f, "hunt", gate, tower, well))
 *       .state("hunt", Brains.hunt("patrol"));
 * }</pre>
 */
@PublicApi
public final class Brains {

    /** Seconds before it tries another point when there is no way to one. */
    private static final float NO_WAY_REST = 0.5f;

    private Brains() {
    }

    /** Sends an entity to a point. */
    public static void goTo(World world, int entity, Vector3 point) {
        walker(world, entity).goTo(point);
    }

    /** Has an entity follow another. */
    public static void follow(World world, int entity, int target) {
        walker(world, entity).follow(target);
    }

    public static void stop(World world, int entity) {
        walker(world, entity).stop();
    }

    static Walker walker(World world, int entity) {
        Walker w = world.get(entity, Walker.class);
        if (w == null) {
            throw new IllegalStateException("Entity " + entity + " \"" + world.name(entity) + "\" has no Walker");
        }
        return w;
    }

    /** Whether to change over to {@code onSight}. */
    static boolean sees(World world, int entity, String onSight) {
        Senses s = onSight == null ? null : world.get(entity, Senses.class);
        return s != null && s.aware;
    }

    /**
     * Walks from point to point, for ever, and goes on with its round when it comes back to this state. A point it has
     * no way to is left out.
     *
     * @param restSeconds how long it stands at each
     * @param onSight the state for when its senses are aware of an enemy; null to go on
     */
    public static AiState patrol(float restSeconds, String onSight, Vector3... points) {
        if (points.length == 0) {
            throw new IllegalArgumentException("A patrol needs a point");
        }
        Vector3[] round = new Vector3[points.length];
        for (int i = 0; i < points.length; i++) {
            round[i] = new Vector3(points[i]);
        }
        return new AiState() {
            @Override
            public void enter(int entity, World world) {
                Walker w = walker(world, entity);
                w.rest = 0f;
                w.goTo(round[w.leg % round.length]);
            }

            @Override
            public String update(int entity, World world, float delta) {
                if (sees(world, entity, onSight)) {
                    return onSight;
                }
                Walker w = walker(world, entity);
                if (rested(w, restSeconds, delta)) {
                    w.leg = (w.leg + 1) % round.length;
                    w.goTo(round[w.leg]);
                }
                return null;
            }

            @Override
            public void exit(int entity, World world) {
                walker(world, entity).stop();
            }
        };
    }

    /**
     * Walks to random points around where it was when it came into this state.
     *
     * @param radius metres
     * @param seed the same seed, the same points
     * @param onSight as in {@link #patrol}
     */
    public static AiState wander(NavBackend backend, float radius, float restSeconds, long seed, String onSight) {
        Objects.requireNonNull(backend, "backend");
        RandomXS128 random = new RandomXS128(seed);
        Vector3 to = new Vector3();
        return new AiState() {
            @Override
            public void enter(int entity, World world) {
                Walker w = walker(world, entity);
                world.transforms().getWorldPosition(entity, w.home);
                w.rest = 0f;
                go(w);
            }

            private void go(Walker w) {
                if (backend.randomWalkable(w.home, radius, w.kind, random, to)) {
                    w.goTo(to);
                } else {
                    w.stop();   // looks again after a rest
                }
            }

            @Override
            public String update(int entity, World world, float delta) {
                if (sees(world, entity, onSight)) {
                    return onSight;
                }
                Walker w = walker(world, entity);
                if (rested(w, restSeconds, delta)) {
                    go(w);
                }
                return null;
            }

            @Override
            public void exit(int entity, World world) {
                walker(world, entity).stop();
            }
        };
    }

    /**
     * Follows the enemy its senses are aware of.
     *
     * @param onLost the state for when they have forgotten it ({@link Senses#memorySeconds})
     */
    public static AiState hunt(String onLost) {
        Objects.requireNonNull(onLost, "onLost");
        return new AiState() {
            @Override
            public String update(int entity, World world, float delta) {
                Senses s = world.get(entity, Senses.class);
                if (s == null || !s.aware || s.target == World.NONE) {
                    return onLost;
                }
                walker(world, entity).follow(s.target);
                return null;
            }

            @Override
            public void exit(int entity, World world) {
                walker(world, entity).stop();
            }
        };
    }

    /**
     * Goes to a place that hides it from the enemy it is aware of (F3-130). Needs a {@link CoverUser}.
     *
     * @param squads may be null
     * @param inCover the state for when it is there, or there is no cover: {@link #peekAndShoot}
     * @param onLost the state for when it has forgotten the enemy
     */
    public static AiState takeCover(CoverPoints cover, SquadSystem squads, String inCover, String onLost) {
        return new CoverStates.Take(Objects.requireNonNull(cover, "cover"), squads, false,
                Objects.requireNonNull(inCover, "inCover"), Objects.requireNonNull(onLost, "onLost"));
    }

    /** As {@link #takeCover}, to a place from which it sees the enemy from another side. */
    public static AiState flank(CoverPoints cover, SquadSystem squads, String inCover, String onLost) {
        return new CoverStates.Take(Objects.requireNonNull(cover, "cover"), squads, true,
                Objects.requireNonNull(inCover, "inCover"), Objects.requireNonNull(onLost, "onLost"));
    }

    /**
     * Hides at its place, comes out to shoot when its squad lets it, and hides again; it goes to another place when it
     * is seen there or has shot often enough (F3-130). It aims and fires through its {@code Intent}.
     *
     * @param flank the state of {@link #flank} for the one of the squad with that role, or null
     */
    public static AiState peekAndShoot(CoverPoints cover, SquadSystem squads, String takeCover, String flank,
            String onLost) {
        return new CoverStates.Shoot(Objects.requireNonNull(cover, "cover"), squads,
                Objects.requireNonNull(takeCover, "takeCover"), flank, Objects.requireNonNull(onLost, "onLost"));
    }

    /**
     * Goes to where the enemy was seen last and looks around there (F3-130).
     *
     * @param seconds how long it stands and looks, without its ways
     * @param seed the same seed, the same points
     */
    public static AiState search(NavBackend nav, SquadSystem squads, float seconds, long seed, String onSight,
            String onGiveUp) {
        return new CoverStates.Search(Objects.requireNonNull(nav, "nav"), squads, seconds, seed,
                Objects.requireNonNull(onSight, "onSight"), Objects.requireNonNull(onGiveUp, "onGiveUp"));
    }

    /**
     * Lives its day (F3-136): walks to where its {@link Schedule} says, looks as the spawn point does and plays the
     * clip, on an {@code AnimationLayer} over the whole body. Changing to another state, or a conversation, interrupts
     * it; afterwards it goes on with what is due then.
     *
     * @param onSight as in {@link #patrol}
     */
    public static AiState schedule(Schedules schedules, String onSight) {
        return new ScheduleState(Objects.requireNonNull(schedules, "schedules"), onSight);
    }

    /** Whether it has stood long enough to go on. */
    private static boolean rested(Walker w, float restSeconds, float delta) {
        if (w.state == Walker.State.WALKING) {
            w.rest = 0f;
            return false;
        }
        w.rest += delta;
        if (w.rest < (w.state == Walker.State.ARRIVED ? restSeconds : NO_WAY_REST)) {
            return false;
        }
        w.rest = 0f;
        return true;
    }
}
