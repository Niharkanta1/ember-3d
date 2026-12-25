package dev.ember3d.editor;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.devtools.internal.editor.CollideSettings;
import dev.ember3d.devtools.internal.editor.OpenList;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What the editor remembers between runs, and its tabs (F3-118). */
class WorkspaceTest {

    @TempDir
    Path dir;

    @Test
    void panelsTextSizeAndWindowComeBack() {
        Workspace first = new Workspace(dir);
        first.panels.of("Log", true).set(false);
        first.scale(500);
        first.width = 1200;
        first.maximised = true;
        first.collide.on = true;
        first.collide.distance(9f);
        first.saveChanges();
        Workspace second = new Workspace(dir);
        assertThat(second.panels.of("Log", true).get()).isFalse();
        assertThat(second.scale).isEqualTo(Workspace.MOST_SCALE);
        assertThat(second.width).isEqualTo(1200);
        assertThat(second.maximised).isTrue();
        assertThat(second.collide.on).isTrue();
        assertThat(second.collide.turnToWall).isFalse();
        assertThat(second.collide.distance[0]).isEqualTo(CollideSettings.MOST);
    }

    @Test
    void everyProjectHasItsOwnFiles() throws IOException {
        Workspace workspace = new Workspace(dir);
        Path a = Path.of("D:/games/a");
        Path b = Path.of("D:/games/b");
        workspace.files(a, new Workspace.OpenIds(List.of("map.x", "prefab.y"), "prefab.y"));
        workspace.files(b, new Workspace.OpenIds(List.of(), null));
        workspace.files(a, new Workspace.OpenIds(List.of("map.x", "map.z"), "map.z"));
        Workspace next = new Workspace(dir);
        assertThat(next.files(a)).isEqualTo(new Workspace.OpenIds(List.of("map.x", "map.z"), "map.z"));
        assertThat(next.files(b).ids()).isEmpty();
        assertThat(next.files(Path.of("D:/games/c"))).isEqualTo(Workspace.OpenIds.NONE);
        Files.writeString(dir.resolve("open-files.json"), "[");
        assertThat(next.files(a)).isEqualTo(Workspace.OpenIds.NONE);
        assertThat(dir.resolve("open-files.json.broken")).exists();
    }

    @Test
    void tabsGoRoundTheirEnds() {
        Tabs tabs = new Tabs();
        assertThat(tabs.next(null, 1)).isNull();
        tabs.of("a");
        assertThat(tabs.next("a", 1)).isNull();
        assertThat(tabs.next(null, 1)).as("none is shown").isEqualTo("a");
        tabs.of("b");
        tabs.of("c");
        assertThat(tabs.of("b")).isSameAs(tabs.find("b"));
        assertThat(tabs.next("c", 1)).isEqualTo("a");
        assertThat(tabs.next("a", -1)).isEqualTo("c");
        tabs.remove("b");
        assertThat(tabs.ids()).containsExactly("a", "c");
    }

    @Test
    void theOpenPanelIsRememberedForEachProject() {
        Path a = Path.of("D:/games/a");
        Workspace workspace = new Workspace(dir);
        assertThat(workspace.openList(a).recent()).isEmpty();
        write("{\"" + a.toString().replace("\\", "\\\\") + "\": {\"recent\": [\"map.x\"], \"toggled\": [\"Maps\"],"
                + " \"byName\": false}}");
        OpenList list = new Workspace(dir).openList(a);
        assertThat(list.recent()).containsExactly("map.x");
        assertThat(list.toggled()).containsExactly("Maps");
        assertThat(list.byName()).isFalse();
        assertThat(new Workspace(dir).openList(Path.of("D:/games/b")).byName()).isTrue();
    }

    private void write(String text) {
        SetAside.write(dir.resolve("open-list.json"), text);
    }
}
