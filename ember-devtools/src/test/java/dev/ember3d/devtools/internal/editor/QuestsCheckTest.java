package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.World;
import dev.ember3d.scene3d.LevelLoader;
import dev.ember3d.scene3d.LevelNode;
import dev.ember3d.scene3d.SpawnPoint;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/** What the editor says about quest files (F3-134, criterion 6). */
class QuestsCheckTest {

    private static final String QUESTS = """
            { "version": 1, "quests": [ { "id": "lantern", "title": "quest.lantern", "stages": [
                { "id": "find", "text": "quest.find", "objectives": [
                  { "id": "there", "count": "zone:crypt", "place": "crypt-door" } ] },
                { "id": "home", "objectives": [ { "id": "back", "count": "zone:mill", "place": "mill" } ] },
                { "id": "end", "end": "done" } ] } ] }
            """;

    private final Map<String, JsonValue> json = new TreeMap<>(Map.of(
            "quests.village", MapDocumentTest.json(QUESTS),
            "strings.en", MapDocumentTest.json(
                    "{ \"version\": 1, \"strings\": { \"quest.lantern\": \"A\", \"quest.find\": \"B\" } }"),
            "map.crypt", MapDocumentTest.json("{ \"version\": 1, \"objects\": [ { \"name\": \"door\", "
                    + "\"spawn\": \"crypt-door\" } ] }"),
            "map.mill", MapDocumentTest.json("{ \"version\": 1, \"objects\": [ { \"name\": \"in\", "
                    + "\"spawn\": \"mill\" } ] }")));
    private Set<String> later = Set.of();
    private final Assets assets = (Assets) Proxy.newProxyInstance(Assets.class.getClassLoader(),
            new Class<?>[] {Assets.class}, (proxy, method, args) -> switch (method.getName()) {
                case "contains" -> json.containsKey((String) args[0]);
                case "isLoaded" -> json.containsKey((String) args[0]) && !later.contains((String) args[0]);
                case "type" -> "json";
                case "get" -> json.get((String) args[0]);
                case "ids" -> List.copyOf(json.keySet());
                case "generation" -> 0;
                case "path" -> args[0].toString().replace("map.", "maps/") + ".map.json";
                default -> throw new UnsupportedOperationException(method.getName());
            });

    private List<String> check() {
        ComponentRegistry registry = new ComponentRegistry().register(LevelNode.class, LevelNode::new);
        if (!registry.types().contains(SpawnPoint.class)) {
            registry.register(SpawnPoint.class, SpawnPoint::new);
        }
        PrefabLibrary prefabs = new PrefabLibrary(registry, assets, new QuietEvents());
        World world = new World(false);
        new LevelLoader(assets, prefabs).load(world, "map.mill");
        return new Quests(assets, new Exits(assets, prefabs)).check(world, "map.mill");
    }

    private void change(String from, String to) {
        json.put("quests.village", MapDocumentTest.json(QUESTS.replace(from, to)));
    }

    @Test
    void whatIsRightHasNoWarning() {
        assertThat(check()).isEmpty();
    }

    @Test
    void sixMistakesAreNamed() {
        change("\"count\": \"zone:mill\"", "\"cuont\": \"zone:mill\"");
        assertThat(check()).singleElement().asString().startsWith("quests.village: quest \"lantern\", stage \"home\"")
                .contains("needs one of count, have and flag");
        change("\"text\": \"quest.find\"", "\"choice\": [\"hme\"]");
        assertThat(check()).singleElement().asString().contains("stage \"find\"", "\"hme\", which does not exist");
        change("\"id\": \"home\"", "\"id\": \"find\"");
        assertThat(check()).singleElement().asString().contains("\"find\" is taken");
        change("\"objectives\": [ { \"id\": \"back\", \"count\": \"zone:mill\", \"place\": \"mill\" } ]",
                "\"end\": \"done\"");
        assertThat(check()).singleElement().asString().contains("stage \"end\": nobody reaches it");
        change("quest.find", "quest.fnid");
        assertThat(check()).singleElement().asString().contains("there is no text \"quest.fnid\"");
        change("crypt-door", "crpyt-door");
        assertThat(check()).singleElement().asString().contains("objective \"there\"",
                "no map has a spawn point \"crpyt-door\"");
    }

    @Test
    void whatIsNotLoadedIsNotJudged() {
        later = Set.of("map.crypt");
        assertThat(check()).isEmpty();
        change("quest.find", "quest.fnid");
        later = Set.of("strings.en");
        assertThat(check()).isEmpty();
    }
}
