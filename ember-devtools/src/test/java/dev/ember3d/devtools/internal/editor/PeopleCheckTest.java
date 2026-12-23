package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.dialogue.DialogueKit;
import dev.ember3d.kit.interaction.InteractionKit;
import dev.ember3d.scene3d.LevelLoader;
import dev.ember3d.scene3d.LevelNode;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/** What the editor offers and says about those one can talk to (F3-132, criterion 5). */
class PeopleCheckTest {

    /** As inklecate writes: a knot with a choice and a stitch, one more, and a function. */
    private static final String STORY = "{ \"inkVersion\": 21, \"root\": [ [ \"done\", null ], \"done\", { "
            + "\"smith\": [ \"^Hello.\", \"\\n\", \"end\", { \"c-0\": [ \"end\", null ], "
            + "\"shop\": [ \"^Look around.\", \"\\n\", \"end\", null ] } ], "
            + "\"baker\": [ \"^Bread?\", \"\\n\", \"end\", null ], "
            + "\"price\": [ \"ev\", 3, \"/ev\", \"~ret\", null ] } ], \"listDefs\": {} }";

    private final Map<String, JsonValue> json = new TreeMap<>(Map.of(
            "ink.village", MapDocumentTest.json(STORY), "ink.village.de", MapDocumentTest.json(STORY),
            "ink.broken", MapDocumentTest.json("{ \"inkVersion\": 21 }"),
            "prefab.crate", MapDocumentTest.json("{ \"version\": 1, \"components\": {} }")));
    private int generation;
    private final Assets assets = (Assets) Proxy.newProxyInstance(Assets.class.getClassLoader(),
            new Class<?>[] {Assets.class}, (proxy, method, args) -> switch (method.getName()) {
                case "contains" -> json.containsKey((String) args[0]) || args[0].equals("ink.later");
                case "isLoaded" -> json.containsKey((String) args[0]);
                case "type" -> "json";
                case "get" -> json.get((String) args[0]);
                case "ids" -> List.copyOf(json.keySet());
                case "generation" -> generation;
                case "path" -> args[0] + ".json";
                default -> throw new UnsupportedOperationException(method.getName());
            });
    private final PrefabLibrary prefabs;
    private final People people = new People(assets);

    PeopleCheckTest() {
        ComponentRegistry registry = new ComponentRegistry().register(LevelNode.class, LevelNode::new);
        DialogueKit.register(registry);
        InteractionKit.register(registry);
        prefabs = new PrefabLibrary(registry, assets, new QuietEvents());
    }

    private List<String> check(String story, String knot, boolean interactable) {
        json.put("map.square", MapDocumentTest.json("{ \"version\": 1, \"objects\": [ { \"name\": \"tom\", \"set\": { "
                + "\"Talker.story\": \"" + story + "\", \"Talker.knot\": \"" + knot + "\""
                + (interactable ? ", \"Interactable.prompt\": \"Talk\"" : "") + " } } ] }"));
        World world = new World(false);
        new LevelLoader(assets, prefabs).load(world, "map.square");
        return people.check(world, "map.square");
    }

    @Test
    void theStoriesAndKnotsAreOffered() {
        assertThat(people.stories()).as("without the German one").containsExactly("ink.broken", "ink.village");
        assertThat(people.knots("ink.village")).containsExactly("baker", "smith", "smith.shop");
        assertThat(people.knots("ink.broken")).isEmpty();
        assertThat(people.knots("prefab.crate")).isEmpty();
        json.put("ink.village", MapDocumentTest.json(STORY.replace("baker", "miller")));
        generation++;
        assertThat(people.knots("ink.village")).as("read again").contains("miller");
    }

    @Test
    void whoIsRightHasNoWarning() {
        assertThat(check("ink.village", "smith", true)).isEmpty();
        assertThat(check("ink.village", "smith.shop", true)).isEmpty();
        assertThat(check("ink.village", "", true)).isEmpty();
        assertThat(check("ink.later", "x", true)).as("of a group that is not loaded").isEmpty();
    }

    @Test
    void aWrongStoryOrKnotIsNamed() {
        assertThat(check("ink.village", "smiht", true)).singleElement().asString()
                .startsWith("map.square, object \"tom\": ").contains("\"ink.village\" has no knot \"smiht\"");
        assertThat(check("ink.none", "smith", true)).singleElement().asString().contains("does not exist");
        assertThat(check("prefab.crate", "smith", true)).singleElement().asString().contains("no compiled Ink story");
        assertThat(check("", "smith", true)).singleElement().asString().contains("no story");
        assertThat(check("ink.village", "smith", false)).singleElement().asString().contains("no Interactable");
    }
}
