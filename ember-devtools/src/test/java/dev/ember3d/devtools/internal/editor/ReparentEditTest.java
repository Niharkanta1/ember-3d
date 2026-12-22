package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.ecs.Transform;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** Groups and parents in the open map (F3-104). */
class ReparentEditTest {

    static final String CAMP = """
            {
              "version": 3,
              "objects": [
                { "name": "camp", "position": [10, 0, 4], "rotation": [30, 0, 0] },
                { "name": "tent", "parent": "camp", "prefab": "prefab.tent", "position": [2, 0, 0] },
                { "name": "pot", "parent": "tent", "prefab": "pot", "position": [0, 0, 1], "set": { "Pot.on": true } },
                { "name": "tree", "model": "model.tree", "position": [-3, 0, 0] }
              ]
            }
            """;

    private final MapDocument map = new MapDocument("map.camp", MapDocumentTest.json(CAMP));
    private final EditHistory history = new EditHistory(200);

    static MapDocument.Item item(MapDocument.State state, String name) {
        return state.items().stream().filter(i -> i.name().equals(name)).findFirst().orElseThrow();
    }

    private int number(String name) {
        return item(map.state(), name).number();
    }

    private MapTree tree() {
        return new MapTree(map.state());
    }

    private static Vector3 at(MapDocument.State state, String name) {
        return new MapTree(state).matrix(item(state, name)).getTranslation(new Vector3());
    }

    private static void sameplaces(MapDocument.State a, MapDocument.State b) {
        MapTree before = new MapTree(a);
        MapTree after = new MapTree(b);
        for (MapDocument.Item item : a.items()) {
            Transform p = before.pose(item, new Transform());
            Transform q = after.pose(after.item(item.number()), new Transform());
            assertThat(q.position.dst(p.position)).as(item.name()).isLessThan(0.0011f);
            assertThat(Math.abs(q.rotation.dot(p.rotation))).as(item.name()).isGreaterThan(0.99999f);
            assertThat(q.scale.epsilonEquals(p.scale, 0.002f)).as(item.name()).isTrue();
        }
    }

    @Test
    void theFileKeepsParentsAndItsVersionIsTheOldestThatCan() {
        assertThat(MapFiles.text(map.json())).isEqualTo(CAMP);
        map.show(tree().freed(List.of(number("tent"), number("pot"))));
        assertThat(MapFiles.text(map.json())).contains("\"version\": 1").doesNotContain("parent");
        map.show(map.state().withPlace(MapDocumentTest.json("{ \"ground\": \"flatten\" }")));
        assertThat(MapFiles.text(map.json())).contains("\"version\": 2");
    }

    @Test
    void movingAGroupChangesOneLine() {
        MapDocument.State before = map.state();
        Vector3 pot = at(before, "pot");
        Transform t = tree().pose(item(before, "camp"), new Transform());
        Pose from = Pose.of(t);
        t.position.add(1f, 0f, 2f);
        history.run(map.edit(before, tree().transformed(List.of(number("camp")), from, t), "Move camp"));
        String[] was = CAMP.split("\n");
        String[] now = MapFiles.text(map.json()).split("\n");
        int changed = 0;
        for (int i = 0; i < was.length; i++) {
            changed += was[i].equals(now[i]) ? 0 : 1;
        }
        assertThat(changed).isEqualTo(1);
        assertThat(at(map.state(), "pot").dst(pot.add(1f, 0f, 2f))).isLessThan(0.001f);
        history.undo();
        assertThat(MapFiles.text(map.json())).isEqualTo(CAMP);
    }

    @Test
    void aSelectedChildGoesWithItsSelectedParentOnceAndAChildAloneMovesInTheMapsAxes() {
        MapDocument.State before = map.state();
        Transform t = tree().pose(item(before, "tent"), new Transform());
        Pose from = Pose.of(t);
        t.position.add(0f, 0f, 1f);
        MapDocument.State both = tree().transformed(List.of(number("camp"), number("tent")), from, t);
        assertThat(both.item(number("tent"))).isSameAs(item(before, "tent"));
        assertThat(at(both, "tent").dst(at(before, "tent"))).isBetween(0.999f, 1.001f);

        MapDocument.State alone = tree().transformed(List.of(number("tent")), from, t);
        assertThat(at(alone, "tent").sub(at(before, "tent")).epsilonEquals(0f, 0f, 1f, 0.0011f)).isTrue();
        assertThat(item(alone, "tent").json().has("rotation")).as("its turn keeps its text").isFalse();
        assertThat(item(alone, "camp")).isSameAs(item(before, "camp"));

        t.position.set(from.x(), from.y(), from.z());
        t.rotation.mulLeft(new Quaternion(Vector3.Y, 90f));
        MapDocument.State turned = tree().transformed(List.of(number("tent")), from, t);
        assertThat(item(turned, "tent").numbers("rotation")).containsExactly(90f, 0f, 0f);
        assertThat(item(turned, "tent").numbers("position")).containsExactly(2f, 0f, 0f);
    }

    @Test
    void settingAndClearingAParentMovesNothing() {
        Random random = new Random(4);
        MapDocument.State state = new MapDocument.State(null, null, List.of());
        for (int i = 0; i < 40; i++) {
            float size = 0.5f + random.nextFloat();
            state = state.with(map.make("o" + i, new JsonValue(JsonValue.ValueType.object))
                    .withNumbers("position", random.nextFloat() * 60 - 30, random.nextFloat() * 5,
                            random.nextFloat() * 60 - 30)
                    .withNumbers("rotation", random.nextInt(360), random.nextInt(60), random.nextInt(60))
                    .withNumbers("scale", size, size, size));
        }
        for (int i = 0; i < 60; i++) {
            int child = state.items().get(random.nextInt(40)).number();
            int parent = i % 4 == 3 ? -1 : state.items().get(random.nextInt(40)).number();
            MapDocument.State after = new MapTree(state).reparented(List.of(child), parent);
            if (after != state && new MapTree(state).children(child).isEmpty()) {
                sameplaces(state, after);
                state = after;
            }
        }
        assertThat(new MapTree(state).roots().size()).isLessThan(35);
        sameplaces(state, new MapTree(state).freed(state.items().stream().map(MapDocument.Item::number).toList()));
    }

    @Test
    void nothingBecomesItsOwnParent() {
        assertThat(tree().reparented(List.of(number("camp")), number("pot"))).isSameAs(map.state());
        assertThat(tree().reparented(List.of(number("camp")), number("camp"))).isSameAs(map.state());
        assertThat(tree().dropped(List.of(number("camp")), number("tent"), MapTree.Drop.AFTER)).isSameAs(map.state());
        MapDocument circle = new MapDocument("map.x", MapDocumentTest.json("{ \"version\": 3, \"objects\": ["
                + "{ \"name\": \"a\", \"parent\": \"b\" }, { \"name\": \"b\", \"parent\": \"a\" },"
                + "{ \"name\": \"c\", \"parent\": \"gone\" } ] }"));
        MapTree tree = new MapTree(circle.state());
        assertThat(tree.roots()).extracting(MapDocument.Item::name).hasSize(2).contains("c");
        assertThat(tree.matrix(circle.state().items().get(1)).val).isEqualTo(new Matrix4().val);
        assertThat(MapFiles.text(circle.json())).as("kept for the loader to report").contains("\"parent\": \"gone\"");
        assertThat(tree.freed(circle.state().items().stream().map(MapDocument.Item::number).toList()).items())
                .allMatch(i -> i.parent().isEmpty());
    }

    @Test
    void aGroupIsMadeInTheMiddleAndInTheSharedParent() {
        MapDocument.State before = map.state();
        MapDocument.Item group = map.make("group-1", new JsonValue(JsonValue.ValueType.object));
        MapDocument.State after = tree().grouped(List.of(number("tree"), number("tent"), number("pot")), group);
        assertThat(after.items()).extracting(MapDocument.Item::name)
                .containsExactly("camp", "group-1", "tent", "pot", "tree");
        assertThat(item(after, "tent").parent()).isEqualTo("group-1");
        assertThat(item(after, "tree").parent()).isEqualTo("group-1");
        assertThat(item(after, "pot").parent()).as("came along").isEqualTo("tent");
        assertThat(item(after, "group-1").parent()).isEmpty();
        assertThat(at(after, "group-1").dst(at(before, "tent").add(at(before, "tree")).scl(0.5f))).isLessThan(0.001f);
        sameplaces(before, after);

        MapDocument.State inside = tree().grouped(List.of(number("tent")), group);
        assertThat(item(inside, "group-1").parent()).isEqualTo("camp");
        sameplaces(before, inside);
    }

    @Test
    void renamingAParentRenamesItForItsChildren() {
        MapDocument.State after = tree().renamed(number("camp"), "base-camp");
        assertThat(item(after, "tent").parent()).isEqualTo("base-camp");
        sameplaces(map.state(), after);
    }

    @Test
    void droppingChangesTheOrderAndTheParent() {
        MapDocument.State first = tree().dropped(List.of(number("tree")), number("camp"), MapTree.Drop.BEFORE);
        assertThat(first.items()).extracting(MapDocument.Item::name).containsExactly("tree", "camp", "tent", "pot");
        assertThat(item(first, "tree")).isSameAs(item(map.state(), "tree"));

        MapDocument.State beside = tree().dropped(List.of(number("tree")), number("tent"), MapTree.Drop.AFTER);
        assertThat(beside.items()).extracting(MapDocument.Item::name).containsExactly("camp", "tent", "tree", "pot");
        assertThat(item(beside, "tree").parent()).isEqualTo("camp");
        sameplaces(map.state(), beside);

        MapDocument.State into = tree().dropped(List.of(number("tree")), number("pot"), MapTree.Drop.INTO);
        assertThat(item(into, "tree").parent()).isEqualTo("pot");
        MapDocument.State out = tree().dropped(List.of(number("pot")), -1, MapTree.Drop.AFTER);
        assertThat(item(out, "pot").parent()).isEmpty();
        assertThat(out.items().get(3).name()).isEqualTo("pot");
        assertThat(tree().dropped(List.of(number("tent")), number("tent"), MapTree.Drop.AFTER)).isSameAs(map.state());
    }

    @Test
    void aSocketInAGroupStaysOnTheRoomsEdge() {
        MapDocument room = new MapDocument("map.den", MapDocumentTest.json("""
                { "version": 3, "objects": [
                  { "name": "room", "properties": { "room": "normal", "width": 1, "depth": 1 } },
                  { "name": "door", "position": [1, 0, 0], "rotation": [90, 0, 0] },
                  { "name": "exit", "parent": "door", "position": [0, 0, 4], "properties": { "socket": "door" } } ] }
                """));
        MapDocument.State before = room.state();
        MapDocument.State moved = before.with(item(before, "door").withNumbers("position", 2f, 0f, 1f));
        MapDocument.State snapped = MapRoom.snapped(before, moved, null, 10f);
        assertThat(at(snapped, "exit").epsilonEquals(5f, 0f, 0f, 0.002f)).as("%s", at(snapped, "exit")).isTrue();
        assertThat(item(snapped, "exit").parent()).isEqualTo("door");
        assertThat(MapRoom.snapped(before, before, null, 10f)).as("nothing changed").isEqualTo(before);
    }
}
