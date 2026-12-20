package dev.ember3d.games.tumble.enemy;

import com.badlogic.gdx.utils.JsonValue;
import java.util.Set;

/**
 * The values of one kind of enemy from {@code enemies/<id>.json} (F3-092): its prefab, what it costs of an area's
 * budget, how hard a landing hurts it, and the parts of its attack. A kind has only its own parts; the others are
 * null.
 *
 * @param swarmMin  how many come together at the least (Scuttlers come in swarms)
 * @param drops     the loot table of what it drops (F3-093)
 */
public record EnemyKind(String id, String prefab, int cost, int swarmMin, int swarmMax, Landing landing, Bite bite,
        Lob lob, Charge charge, Stun stun, Armour armour, String drops) {

    /** A landing faster than {@code safeSpeed} (m/s, downwards) costs health by the metre a second over it. */
    public record Landing(float safeSpeed, float damagePerSpeed) {
        /** The health a landing of {@code speed} costs; 0 for a safe one. */
        public int damage(float speed) {
            return speed <= safeSpeed ? 0 : (int) Math.ceil((speed - safeSpeed) * damagePerSpeed);
        }
    }

    /** Hurts what it touches every {@code every} seconds, {@code reach} metres beyond the two capsules. */
    public record Bite(int damage, float every, float reach, float knockback) {
    }

    /**
     * Throws {@code bomb} every {@code every} seconds at a target within {@code range}, landing after {@code flight}
     * seconds; looks for ground {@code prefersHeight} metres above the player within {@code searchRadius} of it, again
     * every {@code repick} seconds.
     */
    public record Lob(String bomb, float every, float range, float flight, float prefersHeight, float searchRadius,
            float repick) {
    }

    /**
     * Runs at the player from within {@code range} at {@code speed} for at most {@code seconds}, then stands for
     * {@code rest}; a hit costs {@code damage} and throws {@code knockback} metres; props in its way get
     * {@code shove} newton-seconds towards where it runs.
     */
    public record Charge(float range, float speed, float seconds, float rest, int damage, float knockback,
            float shove) {
    }

    /**
     * Stunned for {@code seconds} by an explosion within {@code blastRadius} or a prop of at least {@code propMass} kg
     * hitting it faster than {@code propSpeed} m/s.
     */
    public record Stun(float seconds, float blastRadius, float propSpeed, float propMass) {
    }

    /**
     * Shots from within {@code frontDegrees} of where it faces do nothing; stunned, hits cost {@code stunnedMultiplier}
     * times.
     */
    public record Armour(float frontDegrees, int stunnedMultiplier) {
    }

    private static final Set<String> KEYS = Set.of("prefab", "cost", "swarm", "landing", "bite", "lob", "charge",
            "stun", "armour", "drops");

    /** Reads a kind; throws with every problem of the file. */
    static EnemyKind read(String id, JsonValue json, String source) {
        JsonFields f = new JsonFields(source, json).known(KEYS);
        String prefab = f.text("prefab");
        int cost = f.integer("cost", 1, 20);
        int swarmMin = 1;
        int swarmMax = 1;
        if (f.has("swarm")) {
            float[] s = f.numbers("swarm", 2);
            swarmMin = (int) s[0];
            swarmMax = (int) s[1];
            if (swarmMin < 1 || swarmMax < swarmMin || swarmMax > 12) {
                f.problem("\"swarm\" must be [least, most] with 1 <= least <= most <= 12");
            }
        }
        JsonFields l = f.object("landing");
        Landing landing = new Landing(l.number("safeSpeed", 1f, 40f), l.number("damagePerSpeed", 0f, 20f));
        Bite bite = null;
        if (f.has("bite")) {
            JsonFields b = f.object("bite");
            bite = new Bite(b.integer("damage", 0, 100), b.number("every", 0.05f, 10f), b.number("reach", 0f, 3f),
                    b.number("knockback", 0f, 10f));
        }
        Lob lob = null;
        if (f.has("lob")) {
            JsonFields b = f.object("lob");
            lob = new Lob(b.text("bomb"), b.number("every", 0.2f, 20f), b.number("range", 2f, 40f),
                    b.number("flight", 0.3f, 5f), b.number("prefersHeight", 0f, 10f),
                    b.number("searchRadius", 2f, 30f), b.number("repick", 0.5f, 30f));
        }
        Charge charge = null;
        Stun stun = null;
        Armour armour = null;
        if (f.has("charge")) {
            JsonFields b = f.object("charge");
            charge = new Charge(b.number("range", 1f, 30f), b.number("speed", 1f, 30f), b.number("seconds", 0.2f, 10f),
                    b.number("rest", 0f, 10f), b.integer("damage", 0, 100), b.number("knockback", 0f, 20f),
                    b.number("shove", 0f, 5000f));
        }
        if (f.has("stun")) {
            JsonFields b = f.object("stun");
            stun = new Stun(b.number("seconds", 0.1f, 20f), b.number("blastRadius", 0f, 30f),
                    b.number("propSpeed", 0f, 50f), b.number("propMass", 0f, 10000f));
        }
        if (f.has("armour")) {
            JsonFields b = f.object("armour");
            armour = new Armour(b.number("frontDegrees", 0f, 360f), b.integer("stunnedMultiplier", 0, 10));
        }
        String drops = f.has("drops") ? f.text("drops") : "";
        f.check();
        return new EnemyKind(id, prefab, cost, swarmMin, swarmMax, landing, bite, lob, charge, stun, armour, drops);
    }
}
