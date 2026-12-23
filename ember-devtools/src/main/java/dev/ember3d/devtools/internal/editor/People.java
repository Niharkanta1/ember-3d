package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.dialogue.DialogueRunner;
import dev.ember3d.kit.dialogue.Talker;
import dev.ember3d.kit.interaction.Interactable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Whom one can talk to in a map: the stories and knots there are, and what is wrong with a {@link Talker} (F3-132). */
final class People {

    /** The component's name in data. */
    static final String COMPONENT = "Talker";

    private final Assets assets;
    private final Map<String, List<String>> knots = new HashMap<>();
    private int generation;

    People(Assets assets) {
        this.assets = assets;
    }

    /** What a field of the component can say; null for a field with free text. */
    List<String> offers(String field, PrefabDocument of) {
        if (field.equals("story")) {
            return stories();
        }
        if (!field.equals("knot")) {
            return null;
        }
        JsonValue story = of.shown(COMPONENT, "story");
        return story == null || !story.isString() ? List.of() : knots(story.asString());
    }

    /** The stories that are loaded, without the same in other languages ({@code ink.village.de}). */
    List<String> stories() {
        List<String> out = new ArrayList<>();
        for (String id : assets.ids()) {
            int dot = id.lastIndexOf('.');
            if (isStory(id) && !(dot > 0 && isStory(id.substring(0, dot)))) {
                out.add(id);
            }
        }
        return out;
    }

    private boolean isStory(String id) {
        return assets.contains(id) && "json".equals(assets.type(id)) && assets.isLoaded(id)
                && assets.get(id, JsonValue.class).has("inkVersion");
    }

    /** The knots and stitches of a story; none when it cannot be read. */
    List<String> knots(String story) {
        if (generation != assets.generation()) {
            generation = assets.generation();
            knots.clear();
        }
        return knots.computeIfAbsent(story, id -> {
            try {
                return isStory(id) ? DialogueRunner.fromAsset(assets, id).knots() : List.of();
            } catch (IllegalArgumentException e) {
                return List.of();
            }
        });
    }

    /** What may be wrong with the talkers of a map that was loaded into this world. The game runs all the same. */
    List<String> check(World world, String id) {
        List<String> out = new ArrayList<>();
        IntArray entities = new IntArray();
        world.entities(entities);
        for (int i = 0; i < entities.size; i++) {
            int entity = entities.get(i);
            Talker talker = world.get(entity, Talker.class);
            if (talker != null) {
                String who = id + ", object \"" + Exits.name(world, entity) + "\": ";
                String story = problem(talker);
                if (story != null) {
                    out.add(who + story);
                }
                if (!world.has(entity, Interactable.class)) {
                    out.add(who + "one can talk to it, but it has no Interactable, so only code can begin");
                }
            }
        }
        return out;
    }

    private String problem(Talker talker) {
        String story = talker.story;
        if (story == null || story.isEmpty()) {
            return "the Talker has no story";
        }
        if (!assets.contains(story)) {
            return "the story \"" + story + "\" does not exist";
        }
        if (!assets.isLoaded(story)) {
            return null;   // of another group: nothing is known of it
        }
        if (!isStory(story)) {
            return "\"" + story + "\" is no compiled Ink story";
        }
        return talker.knot == null || talker.knot.isEmpty() || knots(story).contains(talker.knot) ? null
                : "the story \"" + story + "\" has no knot \"" + talker.knot + "\"";
    }
}
