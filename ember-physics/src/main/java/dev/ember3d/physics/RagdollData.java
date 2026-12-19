package dev.ember3d.physics;

import com.badlogic.gdx.utils.JsonValue;
import java.util.ArrayList;
import java.util.List;

/**
 * The parts of a ragdoll for one skeleton (F3-089), from {@code ragdolls/<id>.ragdoll.json}. Sizes are in the model's
 * own units along each bone, so the entity's and the bones' scale apply; a capsule lies along its bone's +Y, from the
 * bone's origin. Parts come after their parent.
 *
 * <pre>{@code
 * { "skeleton": "kaykit", "parts": [
 *   { "bone": "hips", "radius": 0.17, "length": 0.19, "mass": 0.16 },
 *   { "bone": "spine", "parent": "hips", "radius": 0.19, "length": 0.37, "mass": 0.12, "swing": 20, "twist": [-15, 15] } ],
 *   "apart": [["hips", "chest"]] }
 * }</pre>
 */
final class RagdollData {

    /** One capsule on one bone. */
    static final class Part {
        String bone;
        /** The index of the parent part, or -1 for the root. */
        int parent = -1;
        float radius;
        float length;
        /** Along the bone, where the capsule starts. */
        float offset;
        /** Its share of the ragdoll's mass. */
        float mass;
        /** Degrees each way from the bone; twist from min to max. */
        float swing = 30f;
        float twistMin = -10f;
        float twistMax = 10f;
        /** Small and quick: checked along its path so it does not go through the ground. */
        boolean fast;
    }

    final String id;
    final Part[] parts;
    /** Pairs of part indices that pass through each other besides parent and child. */
    final int[] apart;

    private RagdollData(String id, Part[] parts, int[] apart) {
        this.id = id;
        this.parts = parts;
        this.apart = apart;
    }

    /**
     * @param where the file, for the messages
     * @throws IllegalArgumentException naming the file, for an unknown key, a missing or wrong value, or a parent that
     *     is not an earlier part
     */
    static RagdollData parse(String id, JsonValue json, String where) {
        JsonValue list = json.get("parts");
        if (list == null || !list.isArray() || list.size == 0) {
            throw new IllegalArgumentException(where + ": \"parts\" must be a list of at least one part");
        }
        List<Part> parts = new ArrayList<>();
        for (JsonValue p = list.child; p != null; p = p.next) {
            parts.add(part(p, parts, where));
        }
        int[] apart = new int[0];
        JsonValue pairs = json.get("apart");
        if (pairs != null) {
            apart = new int[pairs.size * 2];
            int i = 0;
            for (JsonValue pair = pairs.child; pair != null; pair = pair.next) {
                if (!pair.isArray() || pair.size != 2) {
                    throw new IllegalArgumentException(where + ": each of \"apart\" must be two bone names");
                }
                apart[i++] = index(parts, pair.getString(0), where);
                apart[i++] = index(parts, pair.getString(1), where);
            }
        }
        for (JsonValue v = json.child; v != null; v = v.next) {
            if (!v.name.equals("parts") && !v.name.equals("apart") && !v.name.equals("skeleton")) {
                throw new IllegalArgumentException(where + ": unknown key \"" + v.name + "\"");
            }
        }
        return new RagdollData(id, parts.toArray(new Part[0]), apart);
    }

    private static Part part(JsonValue p, List<Part> earlier, String where) {
        Part part = new Part();
        part.bone = p.getString("bone", null);
        if (part.bone == null || part.bone.isEmpty()) {
            throw new IllegalArgumentException(where + ": part " + (earlier.size() + 1) + " names no bone");
        }
        String at = where + ", part \"" + part.bone + "\"";
        for (JsonValue v = p.child; v != null; v = v.next) {
            switch (v.name) {
                case "bone" -> { }
                case "parent" -> part.parent = index(earlier, v.asString(), at);
                case "radius" -> part.radius = number(v, at);
                case "length" -> part.length = number(v, at);
                case "offset" -> part.offset = number(v, at);
                case "mass" -> part.mass = number(v, at);
                case "fast" -> part.fast = v.asBoolean();
                case "swing" -> part.swing = v.isArray() ? Math.max(v.getFloat(0), v.getFloat(v.size - 1))
                        : number(v, at);
                case "twist" -> {
                    if (!v.isArray() || v.size != 2) {
                        throw new IllegalArgumentException(at + ": twist must be [min, max] in degrees");
                    }
                    part.twistMin = v.getFloat(0);
                    part.twistMax = v.getFloat(1);
                }
                default -> throw new IllegalArgumentException(at + ": unknown key \"" + v.name + "\"");
            }
        }
        if (!(part.radius > 0f) || !(part.length > 0f) || !(part.mass > 0f)) {
            throw new IllegalArgumentException(at + ": radius, length and mass must be more than 0");
        }
        if (earlier.isEmpty() != (part.parent < 0)) {
            throw new IllegalArgumentException(at + (earlier.isEmpty() ? ": the first part is the root and has no parent"
                    : ": every part but the first needs a parent"));
        }
        if (part.twistMin > 0f || part.twistMax < 0f || part.twistMin < -180f || part.twistMax > 180f
                || !(part.swing >= 0f && part.swing <= 180f)) {
            throw new IllegalArgumentException(at + ": twist must run from -180..0 to 0..180 and swing 0 to 180");
        }
        for (Part other : earlier) {
            if (other.bone.equals(part.bone)) {
                throw new IllegalArgumentException(at + ": the bone has a part already");
            }
        }
        return part;
    }

    private static int index(List<Part> parts, String bone, String where) {
        for (int i = 0; i < parts.size(); i++) {
            if (parts.get(i).bone.equals(bone)) {
                return i;
            }
        }
        throw new IllegalArgumentException(where + ": \"" + bone + "\" is not an earlier part");
    }

    private static float number(JsonValue v, String where) {
        if (!v.isNumber()) {
            throw new IllegalArgumentException(where + ": " + v.name + " must be a number");
        }
        return v.asFloat();
    }
}
