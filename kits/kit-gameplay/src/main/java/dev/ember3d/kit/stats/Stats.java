package dev.ember3d.kit.stats;

import com.badlogic.gdx.utils.Array;
import dev.ember3d.core.Log;
import dev.ember3d.core.PublicApi;
import dev.ember3d.save.SaveData;
import java.util.Collection;
import java.util.List;

/**
 * An entity's attributes and the modifiers on them (F3-045). Each attribute has a base (from its
 * {@link StatBinding}'s field, or {@link #setBase}) and a value: {@code (base + Σ ADD) × (1 + Σ MULTIPLY)}, or the latest
 * {@code OVERRIDE}. Values are recomputed by {@link StatsSystem} when something changed; {@link #value} reads the last
 * computed one. Adding a modifier of a source that is already there stacks it.
 */
@PublicApi
public final class Stats {

    private static final Log LOG = Log.get("stats");

    /** One attribute's base and value. */
    static final class Attribute {
        final String name;
        float base = Float.NaN;
        float value = Float.NaN;
        /** Read the base from the binding on the next update. */
        boolean rebase = true;
        /** Write the value even if it did not change: the field was re-based. */
        boolean write;

        Attribute(String name) {
            this.name = name;
        }
    }

    /** A modifier and the seconds it has left. */
    static final class Entry {
        final Modifier modifier;
        float left;

        Entry(Modifier modifier, float left) {
            this.modifier = modifier;
            this.left = left;
        }
    }

    final Array<Attribute> attributes = new Array<>(false, 8);
    final Array<Entry> entries = new Array<>(true, 16);
    /** Values need recomputing. */
    boolean dirty = true;
    int timed;

    /** Adds a modifier; the value changes on the next update. */
    public void add(Modifier modifier) {
        if (modifier == null) {
            throw new IllegalArgumentException("modifier is null");
        }
        entries.add(new Entry(modifier, modifier.seconds()));
        attribute(modifier.attribute());
        timed += modifier.isTimed() ? 1 : 0;
        dirty = true;
    }

    /** Removes every modifier of {@code source}; returns how many. */
    public int remove(String source) {
        int n = 0;
        for (int i = entries.size - 1; i >= 0; i--) {
            Entry e = entries.get(i);
            if (e.modifier.source().equals(source)) {
                entries.removeIndex(i);
                timed -= e.modifier.isTimed() ? 1 : 0;
                n++;
            }
        }
        dirty |= n > 0;
        return n;
    }

    /** The modifiers of {@code source}: an upgrade with one modifier bought twice counts 2. */
    public int count(String source) {
        int n = 0;
        for (int i = 0; i < entries.size; i++) {
            n += entries.get(i).modifier.source().equals(source) ? 1 : 0;
        }
        return n;
    }

    /** Removes every modifier. */
    public void clearModifiers() {
        entries.clear();
        timed = 0;
        dirty = true;
    }

    /** The attribute's last computed value; NaN until it has a base. */
    public float value(String attribute) {
        Attribute a = find(attribute);
        return a == null ? Float.NaN : a.value;
    }

    /** The attribute's base; NaN until read from its binding or set. */
    public float base(String attribute) {
        Attribute a = find(attribute);
        return a == null ? Float.NaN : a.base;
    }

    /** Sets the base (attributes without a binding, or a game's own rule); recomputed on the next update. */
    public void setBase(String attribute, float base) {
        Attribute a = attribute(attribute);
        a.base = base;
        a.rebase = false;
        dirty = true;
    }

    /** Whether the attribute is known (bound, based or modified). */
    public boolean has(String attribute) {
        return find(attribute) != null;
    }

    /**
     * Reads the base again from the attribute's binding on the next update: after the game replaced the field's
     * underlying value (a new weapon's fire rate).
     */
    public void rebase(String attribute) {
        attribute(attribute).rebase = true;
        dirty = true;
    }

    /**
     * What the attribute would be without the modifiers of some sources and with others, for the arrows in a shop
     * (F3-135); changes nothing.
     *
     * @param without the sources that would go
     * @return NaN for an attribute without a base
     */
    public float preview(String attribute, Collection<String> without, List<Modifier> with) {
        Attribute a = find(attribute);
        if (a == null) {
            return Float.NaN;
        }
        Stats other = new Stats();
        for (int i = 0; i < entries.size; i++) {
            if (!without.contains(entries.get(i).modifier.source())) {
                other.entries.add(entries.get(i));
            }
        }
        for (Modifier each : with) {
            other.entries.add(new Entry(each, 0f));
        }
        return other.compute(a);
    }

    public int modifierCount() {
        return entries.size;
    }

    public Modifier modifier(int index) {
        return entries.get(index).modifier;
    }

    /** Seconds the {@code index}th modifier has left; 0 for a permanent one. */
    public float secondsLeft(int index) {
        return entries.get(index).left;
    }

    /** Writes the modifiers (with the time they have left) as a {@code "modifiers"} list into {@code into}. */
    public void save(SaveData into) {
        List<SaveData> list = into.list("modifiers");
        list.clear();
        for (int i = 0; i < entries.size; i++) {
            Entry e = entries.get(i);
            SaveData m = new SaveData();
            m.set("a", e.modifier.attribute());
            m.set("k", e.modifier.kind().name());
            m.set("v", e.modifier.value());
            m.set("s", e.modifier.source());
            if (e.modifier.isTimed()) {
                m.set("t", e.left);
            }
            list.add(m);
        }
    }

    /** Replaces the modifiers with those {@link #save} wrote; entries that do not read are skipped and logged. */
    public void load(SaveData from) {
        clearModifiers();
        if (!from.has("modifiers")) {
            return;
        }
        for (SaveData m : from.list("modifiers")) {
            try {
                float left = m.getFloat("t", 0f);
                Modifier modifier = new Modifier(m.getString("a", ""), ModifierKind.valueOf(m.getString("k", "")),
                        m.getFloat("v", 0f), m.getString("s", ""), left);
                add(modifier);
            } catch (IllegalArgumentException e) {
                LOG.warn("Skipped a saved modifier: " + e.getMessage());
            }
        }
    }

    // ---- for the system ----

    Attribute find(String name) {
        for (int i = 0; i < attributes.size; i++) {
            Attribute a = attributes.get(i);
            if (a.name.equals(name)) {
                return a;
            }
        }
        return null;
    }

    Attribute attribute(String name) {
        Attribute a = find(name);
        if (a == null) {
            a = new Attribute(name);
            attributes.add(a);
        }
        return a;
    }

    /** Counts timed modifiers down; returns whether any ran out. */
    boolean tick(float delta) {
        boolean expired = false;
        for (int i = entries.size - 1; i >= 0; i--) {
            Entry e = entries.get(i);
            if (e.modifier.isTimed()) {
                e.left -= delta;
                if (e.left <= 0f) {
                    entries.removeIndex(i);
                    timed--;
                    expired = true;
                }
            }
        }
        dirty |= expired;
        return expired;
    }

    /** The value of {@code a} from its base and the modifiers. */
    float compute(Attribute a) {
        float add = 0f;
        float multiply = 0f;
        boolean overridden = false;
        float override = 0f;
        for (int i = 0; i < entries.size; i++) {
            Modifier m = entries.get(i).modifier;
            if (!m.attribute().equals(a.name)) {
                continue;
            }
            switch (m.kind()) {
                case ADD -> add += m.value();
                case MULTIPLY -> multiply += m.value();
                case OVERRIDE -> {
                    overridden = true;
                    override = m.value();
                }
            }
        }
        if (overridden) {
            return override;
        }
        return (a.base + add) * (1f + multiply);
    }
}
