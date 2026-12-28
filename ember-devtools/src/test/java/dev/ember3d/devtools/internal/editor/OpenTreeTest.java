package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.devtools.internal.editor.OpenTree.Entry;
import dev.ember3d.devtools.internal.editor.OpenTree.Group;
import dev.ember3d.devtools.internal.editor.OpenTree.Kind;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The groups of the Open panel, and what it remembers (F3-125). */
class OpenTreeTest {

    private static final List<Entry> FILES = List.of(
            prefab("weapon.rifle"), prefab("weapon.lance"), prefab("weapon.pistol"), prefab("lobber"),
            prefab("bolt.enemy"), prefab("bolt.player"),
            new Entry("map.yard", Kind.MAP, "maps/yard.map.json"),
            new Entry("model.tuft", Kind.MODEL, "models/cover/tuft.gltf"),
            new Entry("model.moss", Kind.MODEL, "models/cover/moss.gltf"),
            new Entry("model.hero", Kind.MODEL, "models/hero.glb"));

    private static Entry prefab(String name) {
        return new Entry("prefab." + name, Kind.PREFAB, "prefabs/" + name.replace('.', '-') + ".json");
    }

    /** The groups as lines: a group with its count, and its files. */
    private static List<String> lines(List<Group> groups) {
        List<String> out = new ArrayList<>();
        for (Group g : groups) {
            out.add(g.key() + " " + g.count());
            out.addAll(lines(g.groups()));
            g.files().forEach(f -> out.add(f.label()));
        }
        return out;
    }

    @Test
    void filesAreGroupedByKindFolderAndName() {
        assertThat(lines(OpenTree.of(FILES, true, ""))).containsExactly("Maps 1", "yard", "Prefabs 6",
                "Prefabs:weapon 3", "weapon.lance", "weapon.pistol", "weapon.rifle", "bolt.enemy", "bolt.player",
                "lobber", "Models 3", "Models/cover 2", "moss", "tuft", "hero");
    }

    @Test
    void groupsByNameCanBeTurnedOff() {
        assertThat(lines(OpenTree.of(FILES, false, ""))).contains("weapon.lance", "Prefabs 6")
                .noneMatch(l -> l.startsWith("Prefabs:"));
    }

    @Test
    void theFilterLeavesGroupsWithAMatchAndMovesNothing() {
        assertThat(lines(OpenTree.of(FILES, true, " LANCE"))).containsExactly("Prefabs 1", "Prefabs:weapon 1",
                "weapon.lance");
        assertThat(lines(OpenTree.of(FILES, true, "tuft"))).containsExactly("Models 1", "Models/cover 1", "tuft");
        assertThat(OpenTree.of(FILES, true, "nothing")).isEmpty();
    }

    @Test
    void foldersMayBeDeepOrMissing() {
        List<Entry> files = List.of(new Entry("model.a", Kind.MODEL, "a.glb"),
                new Entry("model.b", Kind.MODEL, "x/y/b.glb"), new Entry("model.c", Kind.MODEL, "x/yz/c.glb"));
        assertThat(lines(OpenTree.of(files, true, ""))).containsExactly("Models 3", "Models/x 2", "Models/x/y 1",
                "b", "Models/x/yz 1", "c", "a");
    }

    @Test
    void aGroupWhereAllNamesBeginAlikeIsNotMadeTwice() {
        List<Entry> files = List.of(prefab("item.a"), prefab("item.b"), prefab("item.c"));
        assertThat(lines(OpenTree.of(files, true, ""))).containsExactly("Prefabs 3", "item.a", "item.b", "item.c");
    }

    /** The budget is 5 ms (F3-125); the limit leaves room for a busy computer. */
    @Test
    @Tag("timing")
    void aThousandFilesAreGroupedQuickly() {
        List<Entry> files = new ArrayList<>();
        for (int i = 0; i < 1000; i++) {
            files.add(new Entry("model.w" + i % 90 + ".m" + i, Kind.MODEL, "models/f" + i % 30 + "/m" + i + ".glb"));
        }
        long best = Long.MAX_VALUE;
        for (int i = 0; i < 50; i++) {
            long start = System.nanoTime();
            assertThat(OpenTree.of(files, true, "m").get(0).count()).isEqualTo(1000);
            best = Math.min(best, System.nanoTime() - start);
        }
        System.out.println("1000 files grouped in " + best / 1000 + " us");
        assertThat(best).isLessThan(20_000_000L);
    }

    @Test
    void theLastFilesComeFirstAndOldOnesGo() {
        int[] changes = {0};
        OpenList list = new OpenList(() -> changes[0]++);
        for (int i = 0; i < OpenList.RECENT + 2; i++) {
            list.used("map." + i);
        }
        list.used("map.5");
        list.used("map.5");
        assertThat(list.recent()).hasSize(OpenList.RECENT).startsWith("map.5", "map.9", "map.8")
                .doesNotContain("map.0", "map.1").doesNotHaveDuplicates();
        assertThat(changes[0]).isEqualTo(OpenList.RECENT + 3);
    }

    @Test
    void groupsStayAsTheUserLeavesThem() {
        OpenList list = new OpenList(() -> { });
        assertThat(list.isOpen("Maps")).isTrue();
        assertThat(list.isOpen("Prefabs:weapon")).isFalse();
        list.setOpen("Maps", false);
        list.setOpen("Prefabs:weapon", true);
        OpenList next = new OpenList(list.recent(), list.toggled(), true, false, () -> { });
        assertThat(next.isOpen("Maps")).isFalse();
        assertThat(next.isOpen("Prefabs:weapon")).isTrue();
        next.setOpen("Maps", true);
        assertThat(next.toggled()).containsExactly("Prefabs:weapon");
    }
}
