package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The lines of the hierarchy and its filter (F3-104). */
class HierarchyFilterTest {

    private final MapDocument.State camp = new MapDocument("map.camp", MapDocumentTest.json(ReparentEditTest.CAMP))
            .state();
    private final MapTree tree = new MapTree(camp);
    private final Hierarchy hierarchy = new Hierarchy(
            prefab -> prefab.equals("prefab.tent") ? List.of("RigidBody") : List.of());

    /** Lines as "  name", two spaces for each object above; "-" before one that is only shown for others. */
    private List<String> lines(Set<Integer> opened, String filter) {
        return hierarchy.rows(tree, opened, filter).stream()
                .map(r -> "  ".repeat(r.depth()) + (r.match() ? "" : "-") + r.item().name()).toList();
    }

    @Test
    void childrenShowBelowOpenedObjects() {
        int camp = ReparentEditTest.item(this.camp, "camp").number();
        int tent = ReparentEditTest.item(this.camp, "tent").number();
        assertThat(lines(Set.of(), " ")).containsExactly("camp", "tree");
        assertThat(lines(Set.of(tent), "")).containsExactly("camp", "tree");
        assertThat(lines(Set.of(camp), "")).containsExactly("camp", "  tent", "tree");
        assertThat(lines(Set.of(camp, tent), "")).containsExactly("camp", "  tent", "    pot", "tree");
    }

    @Test
    void aFilterFindsNamesKindsAssetsAndComponents() {
        assertThat(lines(Set.of(), "POT")).containsExactly("-camp", "  -tent", "    pot");
        assertThat(lines(Set.of(), "model")).containsExactly("tree");
        assertThat(lines(Set.of(), "prefab.tent")).containsExactly("-camp", "  tent");
        assertThat(lines(Set.of(), "rigid")).as("of the prefab").containsExactly("-camp", "  tent");
        assertThat(lines(Set.of(), "component:pot")).as("of the map").containsExactly("-camp", "  -tent", "    pot");
        assertThat(lines(Set.of(), "kind:prefab name:t")).containsExactly("-camp", "  tent", "    pot");
        assertThat(lines(Set.of(), "kind:group")).containsExactly("camp");
        assertThat(lines(Set.of(), "prefab:tree")).isEmpty();
    }

    @Test
    @Tag("timing")
    void aLargeMapIsWorkedOutFast() {
        MapDocument map = new MapDocument("map.big", MapDocument.empty(null));
        List<MapDocument.Item> items = new ArrayList<>();
        for (int i = 0; i < 5000; i++) {
            items.add(map.make("o" + i, MapDocumentTest.json(i < 200 ? "{ \"position\": [1, 0, 0] }"
                    : "{ \"parent\": \"o" + i % 200 + "\", \"prefab\": \"prefab.crate\", \"position\": [1, 0, 0] }")));
        }
        MapDocument.State state = map.state().withAll(items);
        double best = Double.MAX_VALUE;
        for (int round = 0; round < 20; round++) {
            long start = System.nanoTime();
            MapTree large = new MapTree(state);
            state.items().forEach(large::matrix);
            assertThat(hierarchy.rows(large, Set.of(), "o4999")).hasSize(2);
            best = Math.min(best, (System.nanoTime() - start) / 1e6);
        }
        System.out.printf("5000 objects: tree, places and lines in %.1f ms%n", best);
        assertThat(best).isLessThan(50);
    }
}
