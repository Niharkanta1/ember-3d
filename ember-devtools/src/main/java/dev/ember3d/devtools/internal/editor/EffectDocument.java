package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.particles.ParticleEffect;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;

/**
 * An open {@code .effect.json} or {@code .trail.json} (F3-122): emitters with their values, or the values of a trail.
 */
final class EffectDocument extends Document<JsonValue> {

    static final String EFFECTS = "effects/";
    static final String EFFECT = ".effect.json";
    static final String TRAILS = "trails/";
    static final String TRAIL = ".trail.json";

    /** Keys whose object may be written as one value, and which of its keys that is. */
    private static final Map<String, String> SHORT = Map.of("shape", "type", "turbulence", "strength", "swirl", "speed",
            "pull", "strength", "collide", "with", "decal", "texture");
    private static final List<String> EVENTS = List.of("onBirth", "onHit", "onDeath");

    private final boolean trail;
    private JsonValue json;

    EffectDocument(String id, boolean trail, JsonValue json) {
        super(id);
        this.trail = trail;
        this.json = read(Objects.requireNonNull(json, "json"));
    }

    static JsonValue parse(String text) {
        return new JsonReader().parse(text);
    }

    static JsonValue empty(boolean trail) {
        return parse(trail ? "{ \"version\": 1, \"seconds\": 0.5, \"width\": [0.2, 0], \"color\": \"#ffd080\" }"
                : "{ \"version\": 2, \"emitters\": [ " + EMITTER.replace("NAME", "particles") + " ] }");
    }

    /** What a new emitter begins with. */
    private static final String EMITTER = "{ \"name\": \"NAME\", \"loop\": true, \"rate\": 20, \"lifetime\": 1, "
            + "\"speed\": 1, \"size\": 0.2 }";

    boolean isTrail() {
        return trail;
    }

    /** Whether it has emitters; effects of the first version are one kind of particle. */
    boolean isWhole() {
        return isWhole(json);
    }

    static boolean isWhole(JsonValue root) {
        return root.get("emitters") != null && root.get("emitters").isArray();
    }

    @Override
    JsonValue content() {
        return json;
    }

    @Override
    void put(JsonValue json) {
        this.json = json;
    }

    @Override
    JsonValue read(JsonValue json) {
        if (!json.isObject()) {
            throw new IllegalArgumentException("it is not " + (trail ? "a trail" : "an effect"));
        }
        return json;
    }

    @Override
    String type() {
        return trail ? "trail" : "effect";
    }

    @Override
    Supplier<String> text() {
        JsonValue now = json;
        return () -> text(now);
    }

    static String text(JsonValue json) {
        StringBuilder out = new StringBuilder("{");
        String line = "";
        for (JsonValue v = json.child; v != null; v = v.next) {
            if (v.name.equals("emitters") && v.isArray()) {
                out.append(line).append(line.isEmpty() ? "" : ",").append("\n  \"emitters\": [");
                for (JsonValue e = v.child; e != null; e = e.next) {
                    out.append("\n    ").append(PrefabFiles.wrapped(e, 4, 4)).append(e.next == null ? "" : ",");
                }
                out.append("\n  ]");
                line = "";
                if (v.next != null) {
                    out.append(",\n ");
                }
                continue;
            }
            String each = "\"" + v.name + "\": " + PrefabFiles.wrapped(v, 2, 4 + v.name.length());
            if (!line.isEmpty() && line.length() - line.lastIndexOf('\n') + each.length() > 110) {
                out.append(line).append(",\n ");
                line = "";
            }
            line += (line.isEmpty() ? " " : ", ") + each;
        }
        return out.append(line).append(" }\n").toString();
    }

    @Override
    Edit edit(JsonValue before, JsonValue after, String label) {
        return new Change(this, PrefabDocument.copy(before), PrefabDocument.copy(after), label);
    }

    // ---- Values by their path, such as "shape.radius" ----

    /** What is written, or null; a short form is seen as its object. */
    static JsonValue value(JsonValue of, String path) {
        int dot = path.indexOf('.');
        String key = dot < 0 ? path : path.substring(0, dot);
        JsonValue v = of == null || !of.isObject() ? null : MapDocument.value(of, key);
        if (dot < 0 || v == null) {
            return v;
        }
        String rest = path.substring(dot + 1);
        return v.isObject() ? value(v, rest) : rest.equals(SHORT.get(key)) ? v : null;
    }

    /** A copy with the value, or without it for null. */
    static JsonValue with(JsonValue of, String path, JsonValue value) {
        int dot = path.indexOf('.');
        if (dot < 0) {
            return PrefabPanel.with(of, path, value);
        }
        String key = path.substring(0, dot);
        JsonValue v = MapDocument.value(of, key);
        if (v == null) {
            if (value == null) {
                return of;
            }
            v = new JsonValue(JsonValue.ValueType.object);
        } else if (!v.isObject()) {
            JsonValue whole = new JsonValue(JsonValue.ValueType.object);
            v = SHORT.containsKey(key) ? PrefabPanel.with(whole, SHORT.get(key), v) : whole;
        }
        return PrefabPanel.with(of, key, with(v, path.substring(dot + 1), value));
    }

    // ---- Emitters; each change returns new content ----

    static List<JsonValue> emitters(JsonValue root) {
        List<JsonValue> out = new ArrayList<>();
        for (JsonValue e = isWhole(root) ? root.get("emitters").child : null; e != null; e = e.next) {
            out.add(e);
        }
        return out;
    }

    static String name(JsonValue emitter, int number) {
        JsonValue name = emitter.isObject() ? emitter.get("name") : null;
        return name != null && name.isString() ? name.asString() : "emitter " + (number + 1);
    }

    private static JsonValue with(JsonValue root, List<JsonValue> emitters) {
        JsonValue out = new JsonValue(JsonValue.ValueType.array);
        emitters.forEach(e -> {
            JsonValue copy = PrefabDocument.copy(e);
            copy.name = null;
            out.addChild(copy);
        });
        return PrefabPanel.with(root, "emitters", out);
    }

    static JsonValue withEmitter(JsonValue root, int which, JsonValue emitter) {
        List<JsonValue> all = emitters(root);
        if (which < 0 || which >= all.size()) {
            return root;
        }
        all.set(which, emitter);
        return with(root, all);
    }

    static JsonValue add(JsonValue root) {
        List<JsonValue> all = emitters(root);
        all.add(parse(EMITTER.replace("NAME", free(all, "particles"))));
        return with(root, all);
    }

    static JsonValue copy(JsonValue root, int which) {
        List<JsonValue> all = emitters(root);
        JsonValue its = all.get(which);
        all.add(which + 1, PrefabPanel.with(its, "name", new JsonValue(free(all, name(its, which)))));
        return with(root, all);
    }

    /** Without one; events that started it do not start anything any more. */
    static JsonValue remove(JsonValue root, int which) {
        List<JsonValue> all = emitters(root);
        String name = name(all.remove(which), which);
        for (int i = 0; i < all.size(); i++) {
            all.set(i, starting(all.get(i), name, null));
        }
        return with(root, all);
    }

    static JsonValue move(JsonValue root, int from, int to) {
        List<JsonValue> all = emitters(root);
        all.add(Math.max(0, Math.min(all.size() - 1, to)), all.remove(from));
        return with(root, all);
    }

    /** Another name, also where events start it. */
    static JsonValue rename(JsonValue root, int which, String name) {
        List<JsonValue> all = emitters(root);
        String before = name(all.get(which), which);
        all.set(which, PrefabPanel.with(all.get(which), "name", new JsonValue(name)));
        for (int i = 0; i < all.size(); i++) {
            all.set(i, starting(all.get(i), before, name));
        }
        return with(root, all);
    }

    private static JsonValue starting(JsonValue emitter, String before, String after) {
        JsonValue out = emitter;
        for (String event : EVENTS) {
            JsonValue start = value(emitter, event + ".start");
            if (start != null && start.isString() && start.asString().equals(before)) {
                out = with(out, event + ".start", after == null ? null : new JsonValue(after));
                if (value(out, event).child == null) {
                    out = with(out, event, null);
                }
            }
        }
        return out;
    }

    /** Whether an event of another emitter starts it, and nothing else. */
    static boolean isStarted(JsonValue root, String name) {
        for (JsonValue e : emitters(root)) {
            for (String event : EVENTS) {
                JsonValue start = value(e, event + ".start");
                if (start != null && start.isString() && start.asString().equals(name)) {
                    return true;
                }
            }
        }
        return false;
    }

    static String free(List<JsonValue> all, String like) {
        Set<String> taken = new java.util.HashSet<>();
        for (int i = 0; i < all.size(); i++) {
            taken.add(name(all.get(i), i));
        }
        String stem = like.replaceAll("-\\d+$", "");
        String out = like;
        for (int i = 2; taken.contains(out); i++) {
            out = stem + "-" + i;
        }
        return out;
    }

    /** What is played while some emitters are not to be seen: they go on, so that what they start still comes. */
    static JsonValue without(JsonValue root, Set<String> hidden) {
        if (hidden.isEmpty() || !isWhole(root)) {
            return root;
        }
        List<JsonValue> all = emitters(root);
        for (int i = 0; i < all.size(); i++) {
            JsonValue e = all.get(i);
            if (!hidden.contains(name(e, i))) {
                continue;
            }
            e = PrefabPanel.with(e, "draw", new JsonValue("none"));
            e = PrefabPanel.with(PrefabPanel.with(e, "light", null), "trail", null);
            for (String event : EVENTS) {
                e = value(e, event) == null ? e : with(with(e, event + ".sound", null), event + ".decal", null);
            }
            all.set(i, e);
        }
        return with(root, all);
    }

    // ---- The first version ----

    /** An effect of one kind of particle as one with an emitter that looks the same. */
    static JsonValue whole(JsonValue old) {
        ParticleEffect usual = new ParticleEffect();
        JsonValue e = parse("{ \"name\": \"particles\" }");
        e = with(e, "bursts", parse("[[0, " + old.getInt("count", usual.count) + "]]"));
        e = with(e, "shape", parse("{ \"type\": \"point\", \"spread\": " + old.getFloat("spread", usual.spread)
                + " }"));
        e = with(e, "lifetime", old.has("lifetime") ? old.get("lifetime")
                : numbers(usual.minLifetime, usual.maxLifetime));
        e = with(e, "speed", old.has("speed") ? old.get("speed") : numbers(usual.minSpeed, usual.maxSpeed));
        for (String key : List.of("gravity", "drag", "wander", "floor", "spin", "texture")) {
            e = old.has(key) && !old.get(key).isNull() ? with(e, key, old.get(key)) : e;
        }
        e = old.has("windShare") ? with(e, "wind", old.get("windShare")) : e;
        if (old.getBoolean("randomRotation", usual.randomRotation)) {
            e = with(e, "turn", numbers(0f, 360f));
        }
        JsonValue size = old.get("size");
        float from = size == null ? usual.startSize : size.getFloat(0);
        float to = size == null ? usual.endSize : size.getFloat(1);
        float most = Math.max(1e-4f, Math.max(from, to));
        e = with(e, "size", parse("{ \"value\": " + most + ", \"curve\": [[0, " + from / most + "], [1, " + to / most
                + "]] }"));
        JsonValue colors = old.get("colors");
        String first = colors == null ? "#" + usual.startColor : colors.getString(0);
        String last = colors == null ? "#" + usual.endColor : colors.getString(colors.size - 1);
        e = with(e, "color", parse("{ \"gradient\": [[0, \"" + first + "\"], [1, \"" + last + "\"]] }"));
        float fadeIn = old.getFloat("fadeIn", 0f);
        if (fadeIn > 0f && fadeIn < 1f) {
            e = with(e, "alpha", parse("{ \"curve\": [[0, 0], [" + fadeIn + ", 1], [1, 1]] }"));
        }
        e = old.getBoolean("additive", usual.additive) ? e : with(e, "blend", new JsonValue("alpha"));
        if (old.getFloat("stretch", 0f) > 0f) {
            e = with(with(e, "draw", new JsonValue("stretched")), "stretch", old.get("stretch"));
        }
        return with(parse("{ \"version\": 2 }"), List.of(e));
    }

    static JsonValue numbers(float... of) {
        JsonValue out = new JsonValue(JsonValue.ValueType.array);
        for (float each : of) {
            out.addChild(number(each));
        }
        return out;
    }

    /** With no more digits than the number needs. */
    static JsonValue number(float value) {
        return new JsonValue(Double.parseDouble(Float.toString(Math.round(value * 10_000f) / 10_000f)));
    }

    private record Change(EffectDocument document, JsonValue before, JsonValue after, String label) implements Edit {

        @Override
        public void apply() {
            document.show(after);
        }

        @Override
        public void revert() {
            document.show(before);
        }

        @Override
        public long bytes() {
            return 200 + PrefabFiles.bytes(before) + PrefabFiles.bytes(after);
        }

        @Override
        public boolean changesNothing() {
            return PrefabDocument.same(before, after);
        }
    }
}
