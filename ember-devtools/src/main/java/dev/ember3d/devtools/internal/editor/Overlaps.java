package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Which objects of a map stand in each other (F3-169): notes, as much of it is meant to be so. */
final class Overlaps {

    /** So deep, in metres, is worth a word. */
    static final float DEEP = 0.01f;

    /** @param b the other object, or -1 for the base @param shape of the first, in the world */
    record Pair(int a, int b, String text, SolidShape shape) {

        List<Integer> numbers() {
            return b < 0 ? List.of(a) : List.of(b, a);
        }
    }

    private Overlaps() {
    }

    /** Terrain does not count: trees and rocks are sunk into it on purpose. */
    static List<Pair> of(MapEditor map, Contacts contacts) {
        MapTree tree = map.tree();
        Map<Integer, SolidShape> shapes = new HashMap<>();
        Map<Integer, Set<Integer>> in = new HashMap<>();
        Set<Integer> ground = new HashSet<>();
        for (MapDocument.Item item : map.document().state().items()) {
            int entity = map.entity(item.number());
            if (item.kind().equals(MapDocument.TILES)) {
                ground.add(item.number());
            } else if (entity >= 0 && !item.kind().equals(MapDocument.TERRAIN) && !map.isHidden(item.number())) {
                SolidShape shape = map.ownShape(item.number());
                if (!shape.isEmpty()) {
                    Set<Integer> others = new HashSet<>();
                    IntSet.IntSetIterator each = contacts.overlapped(shape, Vector3.Zero, DEEP).iterator();
                    while (each.hasNext) {
                        others.add(map.number(each.next()));
                    }
                    shapes.put(item.number(), shape);
                    in.put(item.number(), others);
                }
            }
        }
        List<Pair> out = new ArrayList<>();
        for (MapDocument.Item item : map.document().state().items()) {
            int a = item.number();
            for (int b : in.getOrDefault(a, Set.of())) {
                MapDocument.Item other = tree.item(b);
                boolean stands = other == null || ground.contains(b);
                // Both ways: a box round something round reaches further than the thing itself.
                if (b == a || other != null && other.kind().equals(MapDocument.TERRAIN)
                        || !stands && (a > b || !in.getOrDefault(b, Set.of()).contains(a) || isBelow(tree, a, b)
                        || isBelow(tree, b, a))) {
                    continue;
                }
                boolean larger = !stands && shapes.get(a).largest() > shapes.get(b).largest();
                int small = larger ? b : a;   // a crate stands in a wall, not a wall in a crate
                String where = other == null ? "the base" : larger ? item.name() : other.name();
                out.add(new Pair(small, other == null ? -1 : larger ? a : b,
                        tree.item(small).name() + " in " + where, shapes.get(small)));
            }
        }
        return out;
    }

    private static boolean isBelow(MapTree tree, int number, int above) {
        for (MapDocument.Item item = tree.parent(number); item != null; item = tree.parent(item.number())) {
            if (item.number() == above) {
                return true;
            }
        }
        return false;
    }
}
