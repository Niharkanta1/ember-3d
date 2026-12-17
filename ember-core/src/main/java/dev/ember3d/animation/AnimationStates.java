package dev.ember3d.animation;

import com.badlogic.gdx.utils.ObjectFloatMap;
import dev.ember3d.animation.internal.AsmFile;
import dev.ember3d.core.Log;
import dev.ember3d.core.PublicApi;
import java.util.ArrayList;
import java.util.List;

/**
 * Chooses the entity's clips by a file (F3-069), a component: states, what they play, and when one changes to another
 * ({@code *.asm.json}). The game sets the file's parameters; {@link AnimationStatesSystem} does the rest and writes the
 * {@link Animator}. From data: {@code "AnimationStates": { "states": "asm.hero" }}.
 *
 * <pre>{@code
 * AnimationStates states = world.get(door, AnimationStates.class);
 * states.set("open", true);
 * }</pre>
 *
 * <p>Parameters may be set every frame and from the start; what the file does not declare is logged once and ignored.
 */
@PublicApi
public final class AnimationStates {

    private static final Log LOG = Log.get("animation");

    /** The asset ID of the file, manifest type {@code asm}. */
    public String states;

    AsmFile file;
    AsmFile.State state;
    float time;
    /** By the place of the parameter in the file. */
    float[] values = {};
    /** For how long each transition's condition has held. */
    float[] held = {};
    String goTo;
    float goFade;
    String lastFrom;
    AsmFile.Transition lastBy;
    private ObjectFloatMap<String> early;
    private ObjectFloatMap<String> earlyTriggers;
    private List<String> reported;

    /** No file yet; for the component registry and prefabs. */
    public AnimationStates() {
    }

    public AnimationStates(String states) {
        this.states = states;
    }

    /** Sets a parameter of type {@code float}. */
    public void set(String parameter, float value) {
        if (file == null) {
            early().put(parameter, value);
        } else {
            put(parameter, AsmFile.Type.FLOAT, value);
        }
    }

    /** Sets a parameter of type {@code bool}. */
    public void set(String parameter, boolean value) {
        if (file == null) {
            early().put(parameter, value ? 1f : 0f);
        } else {
            put(parameter, AsmFile.Type.BOOL, value ? 1f : 0f);
        }
    }

    /** Sets a trigger: true until a transition uses it, and at the longest for the next evaluation. */
    public void trigger(String parameter) {
        if (file == null) {
            if (earlyTriggers == null) {
                earlyTriggers = new ObjectFloatMap<>();
            }
            earlyTriggers.put(parameter, 1f);
        } else {
            put(parameter, AsmFile.Type.TRIGGER, 1f);
        }
    }

    /** A parameter's value, 1 or 0 for one that is true or false. 0 for one that the file does not declare. */
    public float get(String parameter) {
        if (file == null) {
            return early == null ? 0f : early.get(parameter, 0f);
        }
        int place = file.index(parameter);
        return place < 0 ? 0f : values[place];
    }

    /** Whether the file declares this parameter; false before the first evaluation. */
    public boolean has(String parameter) {
        return file != null && file.index(parameter) >= 0;
    }

    /** The state it is in; null before the first evaluation. */
    public String state() {
        return state == null ? null : state.name();
    }

    /** Seconds since it came into the state. */
    public float timeInState() {
        return time;
    }

    /**
     * Goes to a state at the next evaluation, whatever the transitions say, also when it is in it: respawn, cut
     * scenes. {@code fade} in seconds.
     */
    public void go(String state, float fade) {
        goTo = state;
        goFade = fade;
    }

    // ---- for tools -------------------------------------------------------------------------------------------------

    /** The file's parameters with their types, as {@code "speed: float"}; empty before the first evaluation. */
    public List<String> parameters() {
        List<String> out = new ArrayList<>();
        for (int i = 1; file != null && i < file.parameters(); i++) {
            out.add(file.parameter(i) + ": " + file.type(i));
        }
        return out;
    }

    /** The last change and what caused it, as {@code "move -> fall by transitions[3]: !grounded"}; null before it. */
    public String lastChange() {
        if (state == null) {
            return null;
        }
        return lastFrom == null ? "started in " + state.name()
                : lastFrom + " -> " + state.name() + " by " + (lastBy == null ? "go()" : lastBy);
    }

    // ---- the system's part -----------------------------------------------------------------------------------------

    /** Takes a file, the first one or another version, and keeps what still fits. */
    void bind(AsmFile to) {
        AsmFile before = file;
        float[] old = values;
        file = to;
        values = new float[to.parameters()];
        held = new float[to.transitions()];
        reported = null;
        for (int i = 1; before != null && i < before.parameters(); i++) {
            int place = to.index(before.parameter(i));
            if (place >= 0 && to.type(place) == before.type(i)) {
                values[place] = old[i];
            }
        }
        if (early != null) {
            for (ObjectFloatMap.Entry<String> e : early) {
                int place = to.index(e.key);
                put(e.key, place >= 0 && to.type(place) == AsmFile.Type.BOOL ? AsmFile.Type.BOOL : AsmFile.Type.FLOAT,
                        e.value);
            }
        }
        if (earlyTriggers != null) {
            for (ObjectFloatMap.Entry<String> e : earlyTriggers) {
                put(e.key, AsmFile.Type.TRIGGER, 1f);
            }
        }
        early = null;
        earlyTriggers = null;
        state = state == null ? null : to.state(state.name());
    }

    private ObjectFloatMap<String> early() {
        if (early == null) {
            early = new ObjectFloatMap<>();
        }
        return early;
    }

    private void put(String parameter, AsmFile.Type type, float value) {
        int place = file.index(parameter);
        if (place > 0 && file.type(place) == type) {
            values[place] = value;
            return;
        }
        if (reported == null) {
            reported = new ArrayList<>();
        }
        String key = type + parameter;
        if (!reported.contains(key)) {
            reported.add(key);
            LOG.warn("The state machine '" + file.id + "' has no " + type + " parameter '" + parameter + "'"
                    + (place > 0 ? "; it is a " + file.type(place) : "") + " (parameters: " + parameters() + ")");
        }
    }
}
