package dev.ember3d.kit.procgen;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;
import dev.ember3d.scene3d.LevelLoader;

/** Makes the objects of a hand-made place for the {@link GroundBuilder} (F3-090). */
@PublicApi
public interface PlaceSpawner {

    /** Makes the objects of map {@code place}, every one moved by {@code placement}, and adds their entities to out. */
    void spawn(World world, String place, Matrix4 placement, IntArray out);

    /** The level loader's way: the map loads as a level (F3-057), moved and turned. */
    static PlaceSpawner of(LevelLoader loader) {
        return (world, place, placement, out) -> out.addAll(loader.load(world, place, placement).entities());
    }
}
