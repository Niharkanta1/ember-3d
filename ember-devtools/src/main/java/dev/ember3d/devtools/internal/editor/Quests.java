package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.quests.QuestBook;
import java.util.ArrayList;
import java.util.List;

/** What is wrong in the project's quest files (F3-134): in themselves, with the texts, and with places in maps. */
final class Quests {

    private static final String STRINGS = "strings.";

    private final Assets assets;
    private final Exits exits;

    Quests(Assets assets, Exits exits) {
        this.assets = assets;
        this.exits = exits;
    }

    /**
     * What may be wrong in all quest files that are loaded, whatever map is open.
     *
     * @param world the open map, which may have places that are not saved yet
     */
    List<String> check(World world, String map) {
        List<String> out = new ArrayList<>();
        for (String id : assets.ids()) {
            if (!isJson(id) || !QuestBook.isQuests(assets.get(id, JsonValue.class))) {
                continue;
            }
            try {
                out.addAll(QuestBook.parse(assets.get(id, JsonValue.class), id)
                        .problems(this::text, place -> place(place, world, map)));
            } catch (IllegalArgumentException e) {
                out.addAll(List.of(e.getMessage().split("\n")));
            }
        }
        return out;
    }

    private boolean isJson(String id) {
        return assets.contains(id) && "json".equals(assets.type(id)) && assets.isLoaded(id);
    }

    /** Whether some language has the text; also when it cannot be known. */
    private boolean text(String key) {
        boolean any = false;
        for (String id : assets.ids()) {
            if (id.startsWith(STRINGS)) {
                if (!isJson(id)) {
                    return true;   // of another group: nothing is known of it
                }
                any = true;
                JsonValue table = assets.get(id, JsonValue.class).get("strings");
                if (table != null && table.has(key)) {
                    return true;
                }
            }
        }
        return !any;   // a game without string tables shows what is written
    }

    /** Whether some map has a spawn point of this tag; also when it cannot be known. */
    private boolean place(String tag, World world, String map) {
        if (has(exits.arrivals(world, map), tag)) {
            return true;
        }
        for (String id : assets.ids()) {
            if ("json".equals(assets.type(id)) && !assets.isLoaded(id) && assets.path(id).endsWith(".map.json")) {
                return true;   // of another group: nothing is known of it
            }
        }
        for (String id : exits.maps()) {
            if (!id.equals(map) && has(exits.arrivals(id), tag)) {
                return true;
            }
        }
        return false;
    }

    private static boolean has(List<Exits.Arrival> places, String tag) {
        return places.stream().anyMatch(a -> a.tag().equals(tag));
    }
}
