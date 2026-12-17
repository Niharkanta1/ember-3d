package dev.ember3d.animation.internal;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.internal.ClipSet;
import dev.ember3d.assets.internal.ClipSet.Clip;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What a model's {@code *.clips.json} says about its clips and bones (F3-068): events, which clips have root motion,
 * masks. Read once per model and shared by its characters. A model without a file has an empty one.
 */
final class ClipFile {

    private static final int VERSION = 1;

    /** What is said about one clip. */
    static final class Info {
        boolean rootMotion;
        /** Shares of the clip's length, rising. */
        float[] at = {};
        String[] names = {};
    }

    final ClipSet set;
    /** By the clip's index. */
    private final Info[] clips;
    private final Map<String, float[]> masks = new HashMap<>();
    private final List<String> maskNames = new ArrayList<>();
    private final Map<String, RootBone> roots = new HashMap<>();
    private String root;

    ClipFile(ClipSet set) {
        this.set = set;
        clips = new Info[set.clipCount()];
    }

    /** The clip's entry, or null. */
    Info info(Clip clip) {
        return clips[clip.index];
    }

    /** A mask of the file or a bone with all below it: 1 or 0 per node; null when there is neither. */
    float[] mask(String name) {
        float[] mask = masks.get(name);
        if (mask == null) {
            int node = set.node(name);
            if (node < 0) {
                return null;
            }
            mask = new float[set.nodes];
            add(mask, node);
            masks.put(name, mask);
        }
        return mask;
    }

    List<String> maskNames() {
        return maskNames;
    }

    /** The bone whose movement is the model's; null when there is none of that name, or no skin. */
    RootBone root(String name) {
        String wanted = name != null ? name : root;
        RootBone bone = roots.get(wanted);
        if (bone == null) {
            int node = wanted == null ? set.topJoint : set.node(wanted);
            if (node < 0) {
                return null;
            }
            bone = new RootBone(set, node);
            roots.put(wanted, bone);
        }
        return bone;
    }

    private void add(float[] mask, int node) {
        mask[node] = 1f;
        for (int i = node + 1; i < mask.length; i++) {   // parents come first
            if (set.parent[i] >= 0 && mask[set.parent[i]] > 0f) {
                mask[i] = 1f;
            }
        }
    }

    // ---- reading ---------------------------------------------------------------------------------------------------

    /** Reads the file for its model; what is wrong is added to {@code problems} and left out. */
    static ClipFile read(JsonValue json, ClipSet set, List<String> problems) {
        ClipFile file = new ClipFile(set);
        keys(json, "", List.of("version", "model", "root", "masks", "clips"), problems);
        if (json.getInt("version", 0) != VERSION) {
            problems.add("\"version\" must be " + VERSION);
        }
        if (json.has("root")) {
            String root = json.get("root").isString() ? json.getString("root") : null;
            if (root == null || set.node(root) < 0) {
                problems.add("root: the model has no bone '" + root + "'");
            } else {
                file.root = root;
            }
        }
        for (JsonValue m = child(json, "masks", problems); m != null; m = m.next) {
            file.readMask(m, problems);
        }
        for (JsonValue c = child(json, "clips", problems); c != null; c = c.next) {
            file.readClip(c, problems);
        }
        return file;
    }

    private static JsonValue child(JsonValue json, String name, List<String> problems) {
        JsonValue v = json.get(name);
        if (v != null && !v.isObject()) {
            problems.add(name + ": must be an object { name: ... }");
            return null;
        }
        return v == null ? null : v.child;
    }

    private void readMask(JsonValue m, List<String> problems) {
        String where = "masks." + m.name;
        if (maskNames.contains(m.name)) {
            problems.add(where + ": there are two masks with this name");
            return;
        }
        maskNames.add(m.name);
        if (!m.isObject()) {
            problems.add(where + ": must be an object { \"from\": [bones] }");
            return;
        }
        keys(m, where, List.of("from"), problems);
        JsonValue from = m.get("from");
        if (from == null || !from.isArray() || from.size == 0) {
            problems.add(where + ": \"from\" must be a list of bones");
            return;
        }
        float[] mask = new float[set.nodes];
        for (JsonValue b = from.child; b != null; b = b.next) {
            int node = b.isString() ? set.node(b.asString()) : -1;
            if (node < 0) {
                problems.add(where + ": the model has no bone '" + b.asString() + "'");
            } else {
                add(mask, node);
            }
        }
        masks.put(m.name, mask);
    }

    private void readClip(JsonValue c, List<String> problems) {
        String where = "clips." + c.name;
        Clip clip = set.clip(c.name);
        if (clip == null) {
            problems.add(where + ": the model has no clip with this name");
            return;
        }
        if (!c.isObject()) {
            problems.add(where + ": must be an object");
            return;
        }
        keys(c, where, List.of("rootMotion", "events"), problems);
        if (clips[clip.index] != null) {
            problems.add(where + ": there are two entries for this clip");
            return;
        }
        Info info = new Info();
        JsonValue motion = c.get("rootMotion");
        if (motion != null && !motion.isBoolean()) {
            problems.add(where + ": \"rootMotion\" must be true or false");
        } else {
            info.rootMotion = motion != null && motion.asBoolean();
        }
        JsonValue events = c.get("events");
        if (events != null && !events.isArray()) {
            problems.add(where + ": \"events\" must be a list of { \"at\": seconds, \"name\": \"...\" }");
        } else if (events != null) {
            readEvents(events, clip, where, info, problems);
        }
        clips[clip.index] = info;
    }

    private static void readEvents(JsonValue events, Clip clip, String where, Info info, List<String> problems) {
        List<Object[]> marks = new ArrayList<>();
        int i = 0;
        for (JsonValue e = events.child; e != null; e = e.next, i++) {
            String here = where + ".events[" + i + "]";
            JsonValue at = e.isObject() ? e.get("at") : null;
            JsonValue name = e.isObject() ? e.get("name") : null;
            if (at == null || !at.isNumber() || name == null || !name.isString()) {
                problems.add(here + ": must be { \"at\": seconds, \"name\": \"...\" }");
                continue;
            }
            keys(e, here, List.of("at", "name"), problems);
            float seconds = at.asFloat();
            if (!(seconds >= 0f && seconds <= clip.duration)) {
                problems.add(here + ": " + seconds + " s is outside the clip, which is " + clip.duration + " s long");
                continue;
            }
            marks.add(new Object[] {clip.duration > 0f ? seconds / clip.duration : 0f, name.asString()});
        }
        marks.sort((a, b) -> Float.compare((Float) a[0], (Float) b[0]));
        info.at = new float[marks.size()];
        info.names = new String[marks.size()];
        for (int k = 0; k < info.at.length; k++) {
            info.at[k] = (Float) marks.get(k)[0];
            info.names[k] = (String) marks.get(k)[1];
        }
    }

    private static void keys(JsonValue json, String where, List<String> known, List<String> problems) {
        for (JsonValue v = json.child; v != null; v = v.next) {
            if (!known.contains(v.name)) {
                problems.add((where.isEmpty() ? "" : where + ": ") + "unknown key \"" + v.name + "\" (known: "
                        + String.join(", ", known) + ")");
            }
        }
    }
}
