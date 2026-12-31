package dev.ember3d.nav;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.core.PublicApi;

/**
 * Which jumps and drops {@link NavMeshBuilder} looks for by itself (F3-179), as {@link NavMeshSettings#links}. From each
 * open edge of the mesh it looks outward for ground lower down or across a gap, and links it if the agent's body fits
 * through and no short walk leads there. Links of the level win over found ones.
 *
 * <p>Whoever walks the mesh must be able to do what is allowed here. A jump begins and ends an agent's radius and a
 * cell or two from the two rims, so its {@code Jump} has to reach about 1.4 m further than {@link #maxJump} at the usual
 * settings.
 *
 * <pre>{@code
 * settings.links = new NavLinkRules();
 * settings.links.maxDrop = 4f;
 * }</pre>
 */
@PublicApi
public final class NavLinkRules {

    /** The user ID of every found link; do not give it to your own. */
    public static final int FOUND = Integer.MIN_VALUE;

    /** The deepest drop, metres; what is too deep to jump back up is a drop, and goes one way. */
    public float maxDrop = 3f;
    /** The widest gap that is jumped over, metres from rim to rim. */
    public float maxJump = 2.5f;
    /** How much higher the far side of a jump may be, metres. */
    public float maxRise = 0.8f;

    /** Reads rules from a JSON object with some of these fields, or from {@code true} for the usual ones. */
    static NavLinkRules read(JsonValue json) {
        NavLinkRules r = new NavLinkRules();
        if (json.isBoolean()) {
            return json.asBoolean() ? r : null;
        }
        if (!json.isObject()) {
            throw new IllegalArgumentException("Navmesh setting \"links\" must be true, false or an object");
        }
        for (JsonValue v = json.child; v != null; v = v.next) {
            if (!v.isNumber()) {
                throw new IllegalArgumentException("Navmesh setting \"links." + v.name + "\" must be a number");
            }
            switch (v.name) {
                case "maxDrop" -> r.maxDrop = v.asFloat();
                case "maxJump" -> r.maxJump = v.asFloat();
                case "maxRise" -> r.maxRise = v.asFloat();
                default -> throw new IllegalArgumentException("Unknown navmesh setting \"links." + v.name
                        + "\"; they are the fields of NavLinkRules");
            }
        }
        return r;
    }

    NavLinkRules copy() {
        NavLinkRules c = new NavLinkRules();
        c.maxDrop = maxDrop;
        c.maxJump = maxJump;
        c.maxRise = maxRise;
        return c;
    }
}
