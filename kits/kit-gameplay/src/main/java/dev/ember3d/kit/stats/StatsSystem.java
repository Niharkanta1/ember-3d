package dev.ember3d.kit.stats;

import com.badlogic.gdx.utils.Array;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.core.Phase;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;

/**
 * Computes {@link Stats} and writes them into component fields (F3-045), in {@code UPDATE} on scaled time: reads a
 * bound attribute's base from its field the first time (and after {@link Stats#rebase}), counts timed modifiers down,
 * and when something changed recomputes the entity's attributes, writes the bound ones and publishes
 * {@link StatChanged}. Nothing happens for an entity whose stats did not change and that has no timed modifiers.
 */
@PublicApi
public final class StatsSystem extends EntitySystem {

    private final EventBus events;
    private final Array<String> names = new Array<>();
    private final Array<StatBinding> bindings = new Array<>();

    public StatsSystem(World world, EventBus events) {
        super(Phase.UPDATE, world.family(Stats.class));
        this.events = events;
    }

    /** Binds an attribute to a field for every entity with {@link Stats}; a second binding of a name replaces it. */
    public StatsSystem bind(String attribute, StatBinding binding) {
        if (attribute == null || attribute.isBlank() || binding == null) {
            throw new IllegalArgumentException("bind needs an attribute and a binding");
        }
        int i = names.indexOf(attribute, false);
        if (i >= 0) {
            bindings.set(i, binding);
        } else {
            names.add(attribute);
            bindings.add(binding);
        }
        return this;
    }

    /** The binding of an attribute, or null. */
    public StatBinding binding(String attribute) {
        int i = names.indexOf(attribute, false);
        return i < 0 ? null : bindings.get(i);
    }

    @Override
    protected void process(int entity, float delta) {
        Stats stats = world().get(entity, Stats.class);
        World world = world();
        for (int i = 0; i < names.size; i++) {
            Stats.Attribute a = stats.attribute(names.get(i));
            if (a.rebase) {
                float base = bindings.get(i).read(world, entity);
                if (!Float.isNaN(base)) {
                    a.base = base;
                    a.rebase = false;
                    a.write = true;   // the field holds the base now, whatever the value
                    stats.dirty = true;
                }
            }
        }
        if (stats.timed > 0 && delta > 0f) {
            stats.tick(delta);
        }
        if (!stats.dirty) {
            return;
        }
        stats.dirty = false;
        for (int i = 0; i < stats.attributes.size; i++) {
            Stats.Attribute a = stats.attributes.get(i);
            if (Float.isNaN(a.base)) {
                if (a.rebase && names.indexOf(a.name, false) >= 0) {
                    stats.dirty = true;   // bound, but the entity has no such component yet: try again
                }
                continue;   // an unbound attribute without a base has no value
            }
            float old = a.value;
            float value = stats.compute(a);
            if (value == old && !a.write) {
                continue;
            }
            a.write = false;
            a.value = value;
            int b = names.indexOf(a.name, false);
            if (b >= 0) {
                bindings.get(b).write(world, entity, value);
            }
            if (!Float.isNaN(old) && value != old) {
                events.publish(new StatChanged(entity, a.name, old, value));
            }
        }
    }
}
