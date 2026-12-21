package dev.ember3d.nav;

import dev.ember3d.data.LevelWord;
import dev.ember3d.data.MeshRef;
import dev.ember3d.ecs.World;
import java.util.ArrayList;
import java.util.List;

/**
 * The property {@code nav} of level nodes and map objects (F3-099): what they are to a navmesh. Makes no component;
 * {@link NavLevelInput} reads it.
 */
final class NavWord implements LevelWord {

    static final String KEY = "nav";
    static final String WALK = "walk";
    static final String BLOCK = "block";
    static final String IGNORE = "ignore";

    @Override
    public String key() {
        return KEY;
    }

    /** The three words and the areas a level can name, those a game has defined so far included. */
    @Override
    public List<String> values() {
        return words();
    }

    static List<String> words() {
        List<String> out = new ArrayList<>(List.of(WALK, BLOCK, IGNORE));
        List<String> areas = NavAreas.names();
        out.addAll(areas.subList(NavAreas.GROUND, areas.size()));   // "none" is what block is for
        return out;
    }

    @Override
    public String apply(World world, int entity, MeshRef mesh, String value) {
        return null;
    }
}
