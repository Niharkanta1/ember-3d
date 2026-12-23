package dev.ember3d.demo.sim;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.strategy.Building;
import dev.ember3d.kit.strategy.BuildingType;
import dev.ember3d.kit.strategy.ResourceNode;

/** Decides for the player in runs and tests: what to build next and where. It uses nothing a player could not. */
final class Steward {

    private static final int SITES = 2;
    private static final int FAR = 34;

    private final Valley valley;
    private final IntArray some = new IntArray();
    private float next;

    Steward(Valley valley) {
        this.valley = valley;
    }

    /** Each step or frame; it thinks twice an hour. */
    void update() {
        float now = valley.clock.day() * 24f + valley.clock.hour();
        if (now >= next) {
            next = now + 0.5f;
            decide();
        }
    }

    private void decide() {
        int n = valley.everybody().size;
        if (sites() >= SITES + n / 15) {
            return;
        }
        String want = want(n);
        if (want != null) {
            BuildingType type = valley.types.building(want);
            if (valley.stock.has(type.price())) {
                build(type);
            }
        }
    }

    /** What is lacking most. */
    private String want(int n) {
        if (all("woodcutter") < 1) {
            return "woodcutter";
        }
        if (all("quarry") < 1) {
            return "quarry";
        }
        if (all("field") < MathUtils.ceil(n / 4f)) {
            return "field";
        }
        if (all("kitchen") < MathUtils.ceil(n / 14f)) {
            return "kitchen";
        }
        if (all("store") < 1 + n / 10) {
            return "store";
        }
        if (all("house") * Valley.BEDS < Math.min(Valley.MOST_PEOPLE, n + 4) && food(n)) {
            return "house";
        }
        if (n >= 12 && all("workshop") < 1) {
            return "workshop";
        }
        if (n >= 14 && all("inn") < 1) {
            return "inn";
        }
        if (all("woodcutter") < 1 + n / 14) {
            return "woodcutter";
        }
        return all("lantern") < 1 + n / 10 ? "lantern" : null;
    }

    /** Whether there is enough for more people, until something grows again. */
    private boolean food(int n) {
        int there = valley.stock.get("meals") + valley.stock.get("grain");
        return switch (valley.season()) {
            case SPRING, SUMMER -> there >= n * 2;
            case AUTUMN -> there >= n * 5;
            case WINTER -> there >= n * 2 * (Valley.DAYS + 2 - valley.dayOfSeason());
        };
    }

    int all(String type) {
        some.clear();
        valley.buildings.of(Valley.ME, some);
        int n = 0;
        for (int i = 0; i < some.size; i++) {
            n += valley.world.get(some.get(i), Building.class).type.equals(type) ? 1 : 0;
        }
        return n;
    }

    private int sites() {
        some.clear();
        valley.buildings.of(Valley.ME, some);
        int n = 0;
        for (int i = 0; i < some.size; i++) {
            n += valley.buildings.finished(some.get(i)) ? 0 : 1;
        }
        return n;
    }

    // ---- Where -----------------------------------------------------------------------------------------------------

    int build(BuildingType type) {
        long cell = place(type);
        return cell < 0 ? World.NONE
                : valley.buildings.tryPlace(type, (int) (cell >> 32), (int) cell, 0, Valley.ME);
    }

    /** The best place's cells as x and z in one number; -1 for none. */
    long place(BuildingType type) {
        Vector3 home = valley.start(1);
        Vector3 near = switch (type.name()) {
            case "woodcutter" -> wood(home);
            case "quarry" -> nearest("stone", home);
            default -> home;
        };
        int hx = valley.grid.cellX(home.x);
        int hz = valley.grid.cellZ(home.z);
        long best = -1;
        float least = Float.MAX_VALUE;
        for (int x = hx - FAR; x <= hx + FAR; x++) {
            for (int z = hz - FAR; z <= hz + FAR; z++) {
                float cx = valley.grid.centerX(x) + (type.width(0) - 1) / 2f;
                float cz = valley.grid.centerZ(z) + (type.depth(0) - 1) / 2f;
                float d = (cx - near.x) * (cx - near.x) + (cz - near.z) * (cz - near.z)
                        + 0.3f * ((cx - home.x) * (cx - home.x) + (cz - home.z) * (cz - home.z));
                if (d < least && Math.max(Math.abs(cx - home.x), Math.abs(cz - home.z)) > 3f && lanes(type, x, z)
                        && valley.buildings.check(type, x, z, 0, Valley.ME).ok()) {
                    least = d;
                    best = (long) x << 32 | z;
                }
            }
        }
        return best;
    }

    /** Whether one can walk round it. */
    private boolean lanes(BuildingType type, int x, int z) {
        for (int i = -1; i <= type.width(0); i++) {
            for (int k = -1; k <= type.depth(0); k++) {
                if (!valley.grid.isWalkable(x + i, z + k)) {
                    return false;
                }
            }
        }
        return true;
    }

    /** Where most trees are that no hut has marked, and near. */
    private Vector3 wood(Vector3 home) {
        IntArray all = valley.nodes();
        Vector3 best = home;
        float most = -Float.MAX_VALUE;
        for (int i = 0; i < all.size; i++) {
            Vector3 p = valley.world.get(all.get(i), Transform.class).position;
            float round = -p.dst(home) * 0.7f;
            for (int k = 0; k < all.size; k++) {
                int o = all.get(k);
                round += valley.world.get(o, ResourceNode.class).kind.equals("wood") && !valley.board.isMarked(o)
                        && valley.world.get(o, Transform.class).position.dst2(p) < 81f ? 1f : 0f;
            }
            if (round > most) {
                most = round;
                best = p;
            }
        }
        return best;
    }

    private Vector3 nearest(String kind, Vector3 home) {
        IntArray all = valley.nodes();
        Vector3 best = home;
        float least = Float.MAX_VALUE;
        for (int i = 0; i < all.size; i++) {
            ResourceNode n = valley.world.get(all.get(i), ResourceNode.class);
            Vector3 p = valley.world.get(all.get(i), Transform.class).position;
            if (n.kind.equals(kind) && !valley.board.isMarked(all.get(i)) && p.dst2(home) < least) {
                least = p.dst2(home);
                best = p;
            }
        }
        return best;
    }
}
