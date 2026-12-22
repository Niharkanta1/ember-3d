package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Every class of edits, applied, reverted and applied again (F3-103). A new class without examples here fails
 * {@link #everyClassHasExamples}.
 */
class EditRoundTripTest {

    /** An edit that is not applied yet, and what it changes as text. */
    private record Example(Edit edit, Supplier<String> text) {
    }

    private static List<Example> examples() {
        List<Example> out = new ArrayList<>();
        for (int i = 0; i < 9; i++) {
            MapDocument map = new MapDocument("map.yard", MapDocumentTest.json(MapDocumentTest.YARD));
            MapDocument.State s = map.state();
            MapDocument.State other = switch (i) {
                case 0 -> s.withBase(null);
                case 1 -> s.withEnvironment("env.dusk");
                case 2 -> s.withPlace(MapDocumentTest.json("{ \"kind\": \"camp\" }"));
                case 3 -> s.with(map.make("rack", MapDocumentTest.json("{ \"model\": \"model.rack\" }")));
                case 4 -> s.without(Set.of(s.items().get(0).number(), s.items().get(2).number()));
                case 5 -> s.with(s.items().get(1).withNumbers("position", 1f, 2f, 3.5f));
                case 6 -> new MapDocument.State(s.base(), s.environment(),
                        List.of(s.items().get(2), s.items().get(0), s.items().get(3)), null);   // another order
                case 7 -> new MapTree(s).grouped(List.of(s.items().get(0).number(), s.items().get(3).number()),
                        map.make("group-1", MapDocumentTest.json("{}")));
                default -> s.without(Set.of(s.items().get(3).number()))
                        .with(s.items().get(0).withNumbers("scale", 2f, 2f, 2f)).withBase("room.other");
            };
            out.add(new Example(map.edit(s, other, "Change"), () -> map.text().get()));
        }
        for (String after : new String[] {"{}", "{ \"A\": { \"x\": 2 }, \"B\": {} }",
            "{ \"B\": { \"y\": [1, 2.5] }, \"A\": { \"x\": 1 } }", "{ \"C\": {}, \"A\": { \"x\": 1 }, \"B\": {} }"}) {
            PrefabDocument prefab = new PrefabDocument("prefab.x", prefab("{ \"A\": { \"x\": 1 }, \"B\": {} }"), null);
            out.add(new Example(prefab.edit(prefab(after), "Change"), () -> prefab.text().get()));
        }
        MaterialDocument material = new MaterialDocument("material.x", MaterialDocument.empty());
        out.add(new Example(material.edit(material.content(), MaterialDocument.withParam(material.content(), "glow",
                new JsonValue(2.5)), "Change"), () -> material.text().get()));
        EnvironmentDocument light = new EnvironmentDocument("env.x", EnvironmentDocument.empty());
        out.add(new Example(light.edit(light.content(), EnvironmentDocument.with(light.content(), "fog", "end",
                new JsonValue(30L)), "Change"), () -> light.text().get()));
        TileMapDocument tiles = new TileMapDocument("tilemap.x", TileMapDocument.empty("tileset.x"));
        out.add(new Example(tiles.edit(tiles.content(), tiles.content().paint().set(
                new TileState.Place(TileState.CELLS, 1, 2, 0), "floor").done(), "Paint"), () -> tiles.text().get()));
        TileSetDocument set = new TileSetDocument("tileset.x", TileSetDocument.empty());
        out.add(new Example(set.edit(set.content(), TileSetDocument.withNewGroup(set.content(), "wall", "wall"),
                "Change"), () -> set.text().get()));
        DungeonDocument dungeon = new DungeonDocument("dungeon.x", DungeonDocument.empty("tileset.x"));
        out.add(new Example(dungeon.edit(dungeon.content(), DungeonDocument.with(dungeon.content(),
                new JsonValue("key.x"), "roles", 1, "lock"), "Change"), () -> dungeon.text().get()));
        EffectDocument effect = new EffectDocument("effect.x", false, EffectDocument.empty(false));
        out.add(new Example(effect.edit(effect.content(), EffectDocument.add(effect.content()), "Add an emitter"),
                () -> effect.text().get()));
        ShaderGraphDocument graph = new ShaderGraphDocument("shader.x", GraphRig.TYPES, ShaderGraph.empty(false));
        out.add(new Example(graph.edit(graph.content(), graph.content().lit("toon"), "Change the light"),
                () -> graph.text().get()));
        TerrainDocument ground = new TerrainDocument("terrain.x", TerrainDocument.empty("x", 0f),
                TerrainDocument.ground(64, 1f, -10f, 10f, 0f, 0f), "terrain/x.terrain");
        HeightField field = new HeightField(ground.content());
        new HeightBrush(5f, 0f, false).raise(field, 30f, 30f, 3f);
        out.add(new Example(ground.edit(ground.content(), field.done(), "Raise"), () -> ground.whole().get()));
        World world = new World(true);
        EditDocument level = new EditDocument(world, "level.x");
        int entity = world.create();
        Transform t = new Transform();
        world.add(entity, t);
        int object = level.add(entity);
        Pose before = Pose.of(t);
        Transform moved = new Transform();
        moved.position.set(0.1f, 2f, -3f);
        moved.rotation.setEulerAngles(30f, 10f, 5f);
        out.add(new Example(new TransformEdit(level, object, before, Pose.of(moved)),
                () -> Pose.of(level.transform(object)).toString()));
        MapDocument applied = new MapDocument("map.yard", MapDocumentTest.json(MapDocumentTest.YARD));
        MapDocument.State s = applied.state();
        Path none = Path.of("build", "no-such-folder", "prefab.json");   // its files: MakePrefabEditTest
        out.add(new Example(new FileEdit(applied.edit(s, s.withBase(null), "Apply"), none, "old", "new"),
                () -> applied.text().get()));
        return out;
    }

    private static JsonValue prefab(String components) {
        return new JsonReader().parse("{ \"version\": 1, \"components\": " + components + " }");
    }

    @Test
    void applyRevertAndApplyGiveTheSameFile() {
        for (Example each : examples()) {
            String start = each.text.get();
            each.edit.apply();
            String changed = each.text.get();
            assertThat(changed).isNotEqualTo(start);
            assertThat(each.edit.changesNothing()).isFalse();
            each.edit.revert();
            assertThat(each.text.get()).isEqualTo(start);
            each.edit.apply();
            assertThat(each.text.get()).isEqualTo(changed);
            assertThat(each.edit.bytes()).isPositive();
        }
    }

    @Test
    void everyClassHasExamples() throws Exception {
        Path classes = Path.of(Edit.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        Set<Class<?>> known = examples().stream().map(e -> e.edit.getClass()).collect(Collectors.toSet());
        List<String> without = new ArrayList<>();
        try (Stream<Path> all = Files.walk(classes)) {
            for (Path file : all.filter(f -> f.toString().endsWith(".class")).toList()) {
                String name = classes.relativize(file).toString().replaceAll("\\.class$", "")
                        .replaceAll("[/\\\\]", ".");
                if (name.contains(".internal.editor.")) {
                    Class<?> type = Class.forName(name, false, getClass().getClassLoader());
                    if (Edit.class.isAssignableFrom(type) && !type.isInterface() && !known.contains(type)) {
                        without.add(name);
                    }
                }
            }
        }
        assertThat(without).isEmpty();
        assertThat(known).hasSizeGreaterThanOrEqualTo(3);
    }

    @Test
    void anEditHoldsOnlyWhatChanged() {
        MapDocument map = new MapDocument("map.big", MapDocument.empty(null));
        for (int i = 0; i < 2000; i++) {
            map.show(map.state().with(map.make("crate-" + i,
                    MapDocumentTest.json("{ \"prefab\": \"prefab.crate\" }"))));
        }
        MapDocument.State s = map.state();
        Edit edit = map.edit(s, s.with(s.items().get(1000).withNumbers("position", 1f, 0f, 0f)), "Move");
        assertThat(edit.bytes()).isLessThan(2000);
        assertThat(map.edit(s, s.with(s.items().get(5).with("prefab", new JsonValue(
                "prefab.crate"))), "Same").changesNothing()).isTrue();
    }
}
