package dev.ember3d.animation.internal;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.internal.ClipSet;
import dev.ember3d.core.Log;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Finds and reads the clip files ({@code *.clips.json}, manifest type {@code clips}) of the models in use (F3-068).
 * A file must be loaded when the first character of its model appears. Read again after a hot reload.
 */
final class ClipFiles {

    private static final Log LOG = Log.get("animation");

    private final Assets assets;
    private final Map<ClipSet, ClipFile> read = new IdentityHashMap<>();
    private final Map<ClipSet, float[]> whole = new IdentityHashMap<>();
    /** Files whose model is not in the manifest, reported once until they are loaded again. */
    private final Set<String> reported = new HashSet<>();
    private int generation;

    ClipFiles(Assets assets) {
        this.assets = assets;
        generation = assets == null ? 0 : assets.generation();
    }

    /** Changes when files were loaded again; what {@link #of} gave before is old then. */
    int generation() {
        if (assets != null && assets.generation() != generation) {
            generation = assets.generation();
            read.clear();
            whole.clear();
            reported.clear();
        }
        return generation;
    }

    /** The clip file of a model, read now if need be; an empty one when it has none. */
    ClipFile of(ClipSet set, String model) {
        generation();
        ClipFile file = read.get(set);
        if (file == null) {
            file = assets == null || model == null ? new ClipFile(set) : load(set, model);
            read.put(set, file);
        }
        return file;
    }

    /** A mask of every bone. */
    float[] wholeBody(ClipSet set) {
        float[] mask = whole.get(set);
        if (mask == null) {
            mask = new float[set.nodes];
            Arrays.fill(mask, 1f);
            whole.put(set, mask);
        }
        return mask;
    }

    private ClipFile load(ClipSet set, String model) {
        ClipFile found = null;
        String foundIn = null;
        for (String id : assets.ids()) {
            if (!"clips".equals(assets.type(id)) || !assets.isLoaded(id)) {
                continue;
            }
            JsonValue json = assets.get(id, JsonValue.class);
            JsonValue of = json.get("model");
            String name = of != null && of.isString() ? of.asString() : null;
            List<String> problems = new ArrayList<>();
            if (name == null || !assets.contains(name) || !"model".equals(assets.type(name))) {
                if (reported.add(id)) {
                    problems.add(name == null ? "\"model\" must be the ID of a model"
                            : "model: the manifest has no model '" + name + "'");
                }
            } else if (name.equals(model)) {
                if (found != null) {
                    problems.add("'" + foundIn + "' is for the model '" + model + "' too; that one is used");
                } else {
                    found = ClipFile.read(json, set, problems);
                    foundIn = id;
                }
            }
            if (!problems.isEmpty()) {
                LOG.error("The clip file '" + id + "' (" + assets.path(id) + ") has " + problems.size()
                        + (problems.size() == 1 ? " problem" : " problems") + "; what is wrong is left out:\n  "
                        + String.join("\n  ", problems));
            }
        }
        return found == null ? new ClipFile(set) : found;
    }
}
