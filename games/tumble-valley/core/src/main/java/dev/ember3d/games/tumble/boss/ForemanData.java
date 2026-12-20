package dev.ember3d.games.tumble.boss;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.games.tumble.enemy.JsonFields;
import java.util.Set;

/**
 * The Foreman's values from {@code boss/foreman.json} (F3-092), so that tuning needs no code. Positions are in the
 * arena's map, metres from its footprint's -X, -Z corner.
 *
 * <pre>{@code
 * { "prefab": "prefab.foreman", "arenaX": 40, "arenaZ": 15, "rimHeight": 3,
 *   "armour": { "blastsToOpen": 3, "blastRadius": 7, "fromAbove": 3, "behindDegrees": 120 },
 *   "racks": [[22, 29.5, 0, -1]],                              // x, z and the way the barrels roll
 *   "barrel": "prefab.barrel", "scrap": "prefab.scrap", "part": "prefab.foreman-part", "parts": 6,
 *   "barrels": { "barrelEvery": 2.8, "barrelSpeed": 7 },
 *   "stomp": { "speed": 2.4, "stompEvery": 4, "stompReach": 6, "callEvery": 12, "call": 4, "until": 0.3 },
 *   "rage": { "speed": 4.2, "throwEvery": 3.5, "throwSpeed": 15, "stunSeconds": 2, "stunnedMultiplier": 2 } }
 * }</pre>
 */
public final class ForemanData {

    static final String ASSET = "boss.foreman";
    private static final Set<String> KEYS = Set.of("prefab", "arenaX", "arenaZ", "rimHeight", "armour", "racks",
            "barrel", "scrap", "part", "parts", "barrels", "stomp", "rage");

    public final String prefab;
    public final float arenaX;
    public final float arenaZ;
    /** The height of the arena's rim, where the racks stand, metres above its floor. */
    public final float rimHeight;
    /** Explosions near it that open its armour in the first phase, and how near. */
    public final int blastsToOpen;
    public final float blastRadius;
    /** After that, shots count from this high above it, metres, */
    public final float fromAbove;
    /** or from within this many degrees behind it. */
    public final float behindDegrees;
    /** Each rack as x, z, and the way its barrels roll (x, z), in the arena's map. */
    public final float[][] racks;
    public final String barrel;
    public final String scrap;
    public final String part;
    public final int parts;
    public final float barrelEvery;
    public final float barrelSpeed;
    public final float stompSpeed;
    public final float stompEvery;
    public final float stompReach;
    public final float callEvery;
    public final int call;
    /** The rage starts at this share of its health. */
    public final float rageAt;
    public final float rageSpeed;
    public final float throwEvery;
    public final float throwSpeed;
    public final float stunSeconds;
    public final int stunnedMultiplier;

    private ForemanData(JsonFields f) {
        f.known(KEYS);
        prefab = f.text("prefab");
        arenaX = f.number("arenaX", 0f, 200f);
        arenaZ = f.number("arenaZ", 0f, 200f);
        rimHeight = f.number("rimHeight", 0f, 20f);
        JsonFields a = f.object("armour");
        blastsToOpen = a.integer("blastsToOpen", 1, 20);
        blastRadius = a.number("blastRadius", 1f, 30f);
        fromAbove = a.number("fromAbove", 0f, 20f);
        behindDegrees = a.number("behindDegrees", 0f, 360f);
        JsonValue list = f.raw("racks");
        if (list == null || !list.isArray() || list.size == 0) {
            f.problem("\"racks\" must be a list of [x, z, rollX, rollZ]");
            racks = new float[0][];
        } else {
            racks = new float[list.size][];
            int i = 0;
            for (JsonValue r = list.child; r != null; r = r.next, i++) {
                racks[i] = r.isArray() && r.size == 4 ? r.asFloatArray() : new float[4];
                if (!r.isArray() || r.size != 4) {
                    f.problem("rack " + i + " must be [x, z, rollX, rollZ]");
                }
            }
        }
        barrel = f.text("barrel");
        scrap = f.text("scrap");
        part = f.text("part");
        parts = f.integer("parts", 0, 20);
        JsonFields b = f.object("barrels");
        barrelEvery = b.number("barrelEvery", 0.3f, 30f);
        barrelSpeed = b.number("barrelSpeed", 0f, 30f);
        JsonFields s = f.object("stomp");
        stompSpeed = s.number("speed", 0f, 20f);
        stompEvery = s.number("stompEvery", 0.3f, 30f);
        stompReach = s.number("stompReach", 1f, 30f);
        callEvery = s.number("callEvery", 1f, 120f);
        call = s.integer("call", 0, 12);
        rageAt = s.number("until", 0f, 1f);
        JsonFields r = f.object("rage");
        rageSpeed = r.number("speed", 0f, 20f);
        throwEvery = r.number("throwEvery", 0.3f, 30f);
        throwSpeed = r.number("throwSpeed", 1f, 60f);
        stunSeconds = r.number("stunSeconds", 0f, 20f);
        stunnedMultiplier = r.integer("stunnedMultiplier", 0, 10);
        f.check();
    }

    /**
     * Reads the values.
     *
     * @throws IllegalArgumentException with every problem, naming the file and the field
     */
    public static ForemanData read(JsonValue json) {
        return new ForemanData(new JsonFields("boss/foreman.json", json));
    }
}
