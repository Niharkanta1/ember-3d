package dev.ember3d.animation.internal;

import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.ObjectIntMap;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A state machine read from {@code *.asm.json} (F3-069), grown from Ember2D's {@code AsmDefinition}: shared by all
 * characters that use it, never changed. A file with problems is not used.
 */
public final class AsmFile {

    /** What a parameter is. */
    public enum Type {
        FLOAT, BOOL, TRIGGER;

        @Override
        public String toString() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** Always there and set by the system: the state's clip has ended. */
    private static final String FINISHED = "finished";

    /** One clip of a state. */
    public record Clip(float at, String clip, float speed) {
    }

    /** {@code blend}: the place of the parameter, or -1 with one clip; {@code fade}: NaN when the file has none. */
    public record State(String name, int index, List<Clip> clips, int blend, boolean loop, float fade) {
    }

    /** {@code when}: null is always true. */
    public record Transition(int index, State to, Condition when, float fade, float after) {

        /** Whether it may be taken with these values, not looking at {@code after}. */
        public boolean holds(float[] values) {
            return when == null || when.holds(values);
        }

        /** Takes the triggers it has used away. */
        public void use(float[] values) {
            for (int i = 0; when != null && i < when.triggers.length; i++) {
                values[when.triggers[i]] = 0f;
            }
        }

        @Override
        public String toString() {
            return "transitions[" + index + "]" + (when == null ? "" : ": " + when.text);
        }
    }

    public final String id;
    private final ObjectIntMap<String> places = new ObjectIntMap<>();
    private final List<String> names = new ArrayList<>();
    private final List<Type> types = new ArrayList<>();
    private final Map<String, State> states = new LinkedHashMap<>();
    /** For each state the transitions that leave it, in the order of the file. */
    private final List<Transition[]> leaving = new ArrayList<>();
    private int transitions;
    private State initial;

    private AsmFile(String id) {
        this.id = id;
        add(FINISHED, Type.BOOL);
    }

    private void add(String name, Type type) {
        places.put(name, names.size());
        names.add(name);
        types.add(type);
    }

    // ---- what the system asks --------------------------------------------------------------------------------------

    /** The place of a parameter, or -1. {@code finished} has place 0. */
    public int index(String parameter) {
        return places.get(parameter, -1);
    }

    public Type type(int parameter) {
        return types.get(parameter);
    }

    public String parameter(int index) {
        return names.get(index);
    }

    /** The parameters including {@code finished}. */
    public int parameters() {
        return names.size();
    }

    /** Those of the file, for messages. */
    public String parameterNames() {
        return names.size() == 1 ? "none" : String.join(", ", names.subList(1, names.size()));
    }

    public State state(String name) {
        return states.get(name);
    }

    public String stateNames() {
        return String.join(", ", states.keySet());
    }

    public State initial() {
        return initial;
    }

    public Transition[] leaving(State state) {
        return leaving.get(state.index);
    }

    public int transitions() {
        return transitions;
    }

    // ---- reading ---------------------------------------------------------------------------------------------------

    /** Reads a file; null when there are {@code problems}. What works but looks wrong is in {@code warnings}. */
    public static AsmFile read(String id, JsonValue json, List<String> problems, List<String> warnings) {
        AsmFile file = new AsmFile(id);
        if (!json.isObject()) {
            problems.add("must be an object");
            return null;
        }
        keys(json, "", problems, "version", "parameters", "initial", "states", "transitions");
        JsonValue version = json.get("version");
        if (version == null || !version.isNumber() || version.asFloat() != 1f) {
            problems.add("\"version\" must be 1");
        }
        file.readParameters(json.get("parameters"), problems);
        file.readStates(json.get("states"), problems);
        String initial = text(json, "initial", "", problems);
        file.initial = file.states.get(initial);
        if (initial != null && file.initial == null) {
            problems.add("initial: there is no state \"" + initial + "\" (states: " + file.stateNames() + ")");
        }
        file.readTransitions(json.get("transitions"), problems);
        if (!problems.isEmpty()) {
            return null;
        }
        file.warnUnreachable(warnings);
        return file;
    }

    private void readParameters(JsonValue json, List<String> problems) {
        if (json == null) {
            return;
        }
        if (!json.isObject()) {
            problems.add("parameters: must be an object { name: \"float\", \"bool\" or \"trigger\" }");
            return;
        }
        for (JsonValue p = json.child; p != null; p = p.next) {
            Type type = !p.isString() ? null : switch (p.asString()) {
                case "float" -> Type.FLOAT;
                case "bool" -> Type.BOOL;
                case "trigger" -> Type.TRIGGER;
                default -> null;
            };
            if (index(p.name) >= 0) {
                problems.add("parameters." + p.name + (p.name.equals(FINISHED)
                        ? ": \"finished\" is always there; take it out" : ": there are two with this name"));
            } else if (!p.name.matches("[A-Za-z_][A-Za-z0-9_]*")) {
                problems.add("parameters." + p.name + ": a name has letters, digits and _ only");
            } else {
                if (type == null) {
                    problems.add("parameters." + p.name + ": the type must be \"float\", \"bool\" or \"trigger\"");
                }
                add(p.name, type == null ? Type.FLOAT : type);
            }
        }
    }

    private void readStates(JsonValue json, List<String> problems) {
        if (json == null || !json.isObject() || json.size == 0) {
            problems.add("states: must be an object { name: { \"clip\": ... } }");
            return;
        }
        for (JsonValue s = json.child; s != null; s = s.next) {
            String where = "states." + s.name;
            if (states.containsKey(s.name)) {
                problems.add(where + ": there are two states with this name");
                continue;
            }
            List<Clip> clips = new ArrayList<>();
            int blend = -1;
            boolean loop = true;
            float fade = Float.NaN;
            if (!s.isObject()) {
                problems.add(where + ": must be an object { \"clip\": ... }");
            } else if (s.has("blend") || s.has("clips")) {
                keys(s, where, problems, "blend", "clips", "loop", "fade");
                String parameter = text(s, "blend", where + ".", problems);
                blend = parameter == null ? -1 : index(parameter);
                if (parameter != null && (blend < 0 || types.get(blend) != Type.FLOAT)) {
                    problems.add(where + ".blend: \"" + parameter + "\" is not a float parameter (known: "
                            + parameterNames() + ")");
                }
                readClips(s.get("clips"), where + ".clips", clips, problems);
            } else {
                keys(s, where, problems, "clip", "speed", "loop", "fade");
                clips.add(new Clip(0f, text(s, "clip", where + ".", problems),
                        number(s, "speed", 1f, true, where, problems)));
            }
            if (s.isObject()) {
                fade = number(s, "fade", Float.NaN, false, where, problems);
                JsonValue l = s.get("loop");
                if (l != null && !l.isBoolean()) {
                    problems.add(where + ".loop: must be true or false");
                } else {
                    loop = l == null || l.asBoolean();
                }
            }
            states.put(s.name, new State(s.name, states.size(), List.copyOf(clips), blend, loop, fade));
        }
    }

    private static void readClips(JsonValue json, String where, List<Clip> clips, List<String> problems) {
        if (json == null || !json.isArray() || json.size < 2) {
            problems.add(where + ": a blend needs a list of at least two { \"at\": value, \"clip\": name }");
            return;
        }
        int i = 0;
        float last = Float.NEGATIVE_INFINITY;
        for (JsonValue c = json.child; c != null; c = c.next, i++) {
            String here = where + "[" + i + "]";
            if (!c.isObject()) {
                problems.add(here + ": must be { \"at\": value, \"clip\": name }");
                continue;
            }
            keys(c, here, problems, "at", "clip", "speed");
            JsonValue at = c.get("at");
            if (at == null || !at.isNumber()) {
                problems.add(here + ".at: must be a number");
            } else if (!(at.asFloat() > last)) {
                problems.add(here + ".at: must be greater than the one before, " + last);
            } else {
                last = at.asFloat();
            }
            clips.add(new Clip(last, text(c, "clip", here + ".", problems),
                    number(c, "speed", 1f, true, here, problems)));
        }
    }

    private void readTransitions(JsonValue json, List<String> problems) {
        List<List<Transition>> all = new ArrayList<>();
        for (int i = 0; i < states.size(); i++) {
            all.add(new ArrayList<>());
        }
        if (json != null && !json.isArray()) {
            problems.add("transitions: must be a list");
        }
        for (JsonValue t = json == null || !json.isArray() ? null : json.child; t != null; t = t.next) {
            String where = "transitions[" + transitions + "]";
            int index = transitions++;
            if (!t.isObject()) {
                problems.add(where + ": must be { \"from\": state, \"to\": state, \"when\": condition }");
                continue;
            }
            keys(t, where, problems, "from", "to", "when", "fade", "after");
            String name = text(t, "to", where + ".", problems);
            State to = states.get(name);
            if (name != null && to == null) {
                problems.add(where + ".to: there is no state \"" + name + "\" (states: " + stateNames() + ")");
            }
            Condition when = t.has("when") ? condition(t, where, problems) : null;
            float after = number(t, "after", 0f, false, where, problems);
            if (after > 0f && when != null && when.triggers.length > 0) {
                problems.add(where + ".after: \"" + parameter(when.triggers[0])
                        + "\" is a trigger, which is true only for a moment and cannot be waited for");
            }
            Transition transition = new Transition(index, to, when, number(t, "fade", Float.NaN, false, where, problems),
                    after);
            IntArray from = from(t.get("from"), to, where, problems);
            for (int i = 0; i < from.size; i++) {
                all.get(from.get(i)).add(transition);
            }
        }
        for (List<Transition> list : all) {
            leaving.add(list.toArray(Transition[]::new));
        }
    }

    private Condition condition(JsonValue t, String where, List<String> problems) {
        JsonValue when = t.get("when");
        if (!when.isString()) {
            problems.add(where + ".when: must be a text, for example \"!grounded\"");
            return null;
        }
        return Condition.read(when.asString(), this, where + ".when", problems);
    }

    private IntArray from(JsonValue json, State to, String where, List<String> problems) {
        IntArray out = new IntArray();
        if (json != null && json.isString() && json.asString().equals("*")) {
            for (State s : states.values()) {
                if (s != to) {
                    out.add(s.index);
                }
            }
            return out;
        }
        boolean list = json != null && json.isArray() && json.size > 0;
        if (json == null || !list && !json.isString()) {
            problems.add(where + ".from: must be a state, a list of states or \"*\"");
            return out;
        }
        for (JsonValue f = list ? json.child : json; f != null; f = list ? f.next : null) {
            State s = f.isString() ? states.get(f.asString()) : null;
            if (s == null) {
                problems.add(where + ".from: there is no state \"" + f.asString() + "\" (states: " + stateNames() + ")");
            } else if (!out.contains(s.index)) {
                out.add(s.index);
            }
        }
        return out;
    }

    private void warnUnreachable(List<String> warnings) {
        boolean[] reached = new boolean[states.size()];
        IntArray open = new IntArray();
        open.add(initial.index);
        reached[initial.index] = true;
        while (open.size > 0) {
            for (Transition t : leaving.get(open.pop())) {
                if (!reached[t.to.index]) {
                    reached[t.to.index] = true;
                    open.add(t.to.index);
                }
            }
        }
        for (State s : states.values()) {
            if (!reached[s.index]) {
                warnings.add("states." + s.name + ": no transition leads there from \"" + initial.name
                        + "\"; only go() can");
            }
        }
    }

    private static String text(JsonValue json, String key, String where, List<String> problems) {
        JsonValue v = json.get(key);
        if (v == null || !v.isString() || v.asString().isEmpty()) {
            problems.add(where + key + ": must be a name");
            return null;
        }
        return v.asString();
    }

    private static float number(JsonValue json, String key, float missing, boolean negative, String where,
            List<String> problems) {
        JsonValue v = json.get(key);
        if (v == null) {
            return missing;
        }
        if (!v.isNumber() || !negative && v.asFloat() < 0f) {
            problems.add(where + "." + key + ": must be a number" + (negative ? "" : " of at least 0"));
            return missing;
        }
        return v.asFloat();
    }

    private static void keys(JsonValue json, String where, List<String> problems, String... known) {
        List<String> list = List.of(known);
        for (JsonValue v = json.child; v != null; v = v.next) {
            if (!list.contains(v.name)) {
                problems.add((where.isEmpty() ? "" : where + ": ") + "unknown key \"" + v.name + "\" (known: "
                        + String.join(", ", known) + ")");
            }
        }
    }
}
