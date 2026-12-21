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

    private static Walker walker(World world, int entity) {
        Walker w = world.get(entity, Walker.class);
        if (w == null) {
            throw new IllegalStateException("Entity " + entity + " \"" + world.name(entity) + "\" has no Walker");
        }
        return w;
    }

    /** Whether to change over to {@code onSight}. */
    private static boolean sees(World world, int entity, String onSight) {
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
