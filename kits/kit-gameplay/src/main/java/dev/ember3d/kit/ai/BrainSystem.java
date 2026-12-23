package dev.ember3d.kit.ai;

import com.badlogic.gdx.utils.IntMap;
import dev.ember3d.core.Log;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Busy;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Runs every {@link Brain} at the fixed step (F3-030). The states are registered once with {@link #state} and shared
 * by all brains. A brain's state is entered on its first update; a name returned by {@link AiState#update}, a
 * {@link Brain#change} or a new {@link Brain#state} exits the old state and enters the new one, resetting
 * {@link Brain#stateTime}. An unknown name is logged once and the brain does nothing until it changes; an empty name
 * is an idle brain.
 */
@PublicApi
public final class BrainSystem extends EntitySystem {

    private static final Log LOG = Log.get("ai");

    private final Map<String, AiState> states = new HashMap<>();
    /** The state each brain has entered (its name), by entity. */
    private final IntMap<String> entered = new IntMap<>();
    private final Set<String> warned = new HashSet<>();

    public BrainSystem(World world) {
        super(Phase.FIXED, world.family(Brain.class));
    }

    /** Registers (or replaces) the state called {@code name}; returns this for chaining. */
    public BrainSystem state(String name, AiState state) {
        states.put(Objects.requireNonNull(name, "name"), Objects.requireNonNull(state, "state"));
        return this;
    }

    @Override
    protected void process(int entity, float delta) {
        if (world().has(entity, Busy.class)) {
            return;
        }
        Brain b = world().get(entity, Brain.class);
        if (b.requested != null) {
            b.state = b.requested;
            b.requested = null;
        }
        if (b.state == null) {
            b.state = "";
        }
        String was = entered.get(entity);
        if (!b.state.equals(was)) {
            switchTo(entity, b, was, b.state);
        }
        AiState current = states.get(b.state);
        if (current == null) {
            if (!b.state.isEmpty() && warned.add(b.state)) {
                LOG.warn("Unknown AI state \"" + b.state + "\"; known: " + states.keySet());
            }
            return;
        }
        String next = current.update(entity, world(), delta);
        b.stateTime += delta;
        if (b.requested != null) {   // change() called from inside update wins over the returned name
            next = b.requested;
            b.requested = null;
        }
        if (next != null && !next.equals(b.state)) {
            switchTo(entity, b, b.state, next);
        }
    }

    private void switchTo(int entity, Brain b, String from, String to) {
        if (from != null) {
            AiState old = states.get(from);
            if (old != null) {
                old.exit(entity, world());
            }
        }
        b.state = to;
        b.stateTime = 0f;
        entered.put(entity, to);
        AiState fresh = states.get(to);
        if (fresh != null) {
            fresh.enter(entity, world());
        }
    }

    @Override
    protected void end() {
        IntMap.Keys keys = entered.keys();
        while (keys.hasNext) {
            int e = keys.next();
            if (!world().isAlive(e) || !world().has(e, Brain.class)) {
                keys.remove();
            }
        }
    }
}
