package dev.ember3d.demo.wilds;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonValue;
import java.util.ArrayList;
import java.util.List;

/** What is known of the land from everywhere, also where nothing is loaded: {@code wilds.json}, made with the land. */
final class Places {

    /** @param id the thing in its map is named {@code beacon-<id>} */
    record Beacon(String id, Vector3 at) {
    }

    /** @param beacon the one to light there, or null */
    record Step(Vector3 at, String beacon) {
    }

    final Vector3 start;
    final Vector3 car;
    final Vector3 tower;
    final int chests;
    final List<Beacon> beacons = new ArrayList<>();
    /** Round and closed. */
    final List<Vector3> road = new ArrayList<>();
    /** On foot past all beacons. */
    final List<Step> walk = new ArrayList<>();

    Places(JsonValue json) {
        start = place(json.get("start"));
        car = place(json.get("car"));
        tower = place(json.get("tower"));
        chests = json.getInt("chests");
        for (JsonValue v = json.get("beacons").child; v != null; v = v.next) {
            beacons.add(new Beacon(v.getString("id"), place(v.get("at"))));
        }
        for (JsonValue v = json.get("road").child; v != null; v = v.next) {
            road.add(place(v));
        }
        for (JsonValue v = json.get("walk").child; v != null; v = v.next) {
            walk.add(new Step(place(v.get("at")), v.getString("beacon", null)));
        }
    }

    private static Vector3 place(JsonValue v) {
        return new Vector3(v.getFloat(0), v.getFloat(1), v.getFloat(2));
    }

    /** The point of the road next to a place. */
    int nearestOnRoad(Vector3 at) {
        int best = 0;
        for (int i = 1; i < road.size(); i++) {
            best = flat2(road.get(i), at) < flat2(road.get(best), at) ? i : best;
        }
        return best;
    }

    /** Degrees around Y along the road. */
    float yawOfRoad(int point) {
        Vector3 a = road.get(point);
        Vector3 b = road.get((point + 1) % road.size());
        return (float) Math.toDegrees(Math.atan2(b.x - a.x, b.z - a.z));
    }

    static float flat2(Vector3 a, Vector3 b) {
        return (a.x - b.x) * (a.x - b.x) + (a.z - b.z) * (a.z - b.z);
    }
}
