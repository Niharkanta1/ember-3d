package dev.ember3d.kit.procgen;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;
import dev.ember3d.scene3d.LevelLoader;
import dev.ember3d.scene3d.LevelLoading;

/** Makes the objects of a hand-made place for the {@link GroundBuilder} (F3-090). */
@PublicApi
public interface PlaceSpawner {

    /** A place whose objects are being made over several steps (F3-094). */
    @FunctionalInterface
    interface Making {

        /**
         * Makes the next objects until {@code deadline} (a {@link System#nanoTime()}), at least one, and adds their
         * entities to {@code out}; returns whether that was the last of them.
         */
        boolean step(long deadline, IntArray out);
    }

    /** Makes the objects of map {@code place}, every one moved by {@code placement}, and adds their entities to out. */
    void spawn(World world, String place, Matrix4 placement, IntArray out);

    /**
     * Begins to make the objects of {@code place} in steps, which the builder spreads over frames. By default there is
     * one step, {@link #spawn}. {@code placement} may change afterwards.
     */
    default Making begin(World world, String place, Matrix4 placement) {
        Matrix4 at = new Matrix4(placement);
        return (deadline, out) -> {
            spawn(world, place, at, out);
            return true;
        };
    }

    /**
     * The level loader's way: the map loads as a level (F3-057), moved and turned, and in steps as
     * {@link LevelLoading} tells.
     */
    static PlaceSpawner of(LevelLoader loader) {
        return new PlaceSpawner() {
            @Override
            public void spawn(World world, String place, Matrix4 placement, IntArray out) {
                out.addAll(loader.load(world, place, placement).entities());
            }

            @Override
            public Making begin(World world, String place, Matrix4 placement) {
                return loader.begin(world, place, placement)::step;
            }
        };
    }
}
