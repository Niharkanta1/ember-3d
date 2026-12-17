package dev.ember3d.animation.internal;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.core.Log;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * The state machines of the manifest (type {@code asm}), each read at its first use (F3-069). After a hot reload they
 * are read again; one that has problems then stays as it was.
 */
public final class AsmFiles {

    private static final Log LOG = Log.get("animation");

    private final Assets assets;
    private final Map<String, AsmFile> files = new HashMap<>();
    private final Map<String, JsonValue> sources = new HashMap<>();
    private final Set<String> waiting = new HashSet<>();
    private int generation;

    public AsmFiles(Assets assets) {
        this.assets = Objects.requireNonNull(assets, "assets");
        generation = assets.generation();
    }

    /** The file of this asset ID; null when it cannot be used, which is logged once. */
    public AsmFile get(String id) {
        if (assets.generation() != generation) {
            generation = assets.generation();
            for (String known : new ArrayList<>(files.keySet())) {
                read(known);
            }
        }
        if (!files.containsKey(id)) {
            if (assets.contains(id) && !assets.isLoaded(id)) {
                if (waiting.add(id)) {
                    LOG.warn("AnimationStates: '" + id + "' is not loaded yet; its group must be loaded first");
                }
                return null;
            }
            files.put(id, null);
            read(id);
        }
        return files.get(id);
    }

    private void read(String id) {
        if (!assets.contains(id) || !"asm".equals(assets.type(id))) {
            LOG.error("AnimationStates: the manifest has no state machine (type asm) with the ID '" + id + "'");
            return;
        }
        if (!assets.isLoaded(id)) {
            return;   // unloaded since; what was read stays
        }
        JsonValue json = assets.get(id, JsonValue.class);
        if (json == sources.put(id, json)) {
            return;   // another file was loaded again
        }
        List<String> problems = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        AsmFile file = AsmFile.read(id, json, problems, warnings);
        String name = "The state machine '" + id + "' (" + assets.path(id) + ")";
        if (file == null) {
            LOG.error(name + " has " + problems.size() + (problems.size() == 1 ? " problem" : " problems")
                    + (files.get(id) == null ? " and is not used:\n  " : "; the version before stays:\n  ")
                    + String.join("\n  ", problems));
            return;
        }
        if (!warnings.isEmpty()) {
            LOG.warn(name + ":\n  " + String.join("\n  ", warnings));
        }
        files.put(id, file);
    }
}
