package dev.ember3d.games.shooter;

import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.event.Subscription;
import dev.ember3d.kit.common.Spawner;
import dev.ember3d.kit.procgen.RoomLoaded;
import dev.ember3d.kit.procgen.Rooms;
import dev.ember3d.kit.procgen.SectorLayout;
import java.util.ArrayList;
import java.util.List;

/**
 * Which enemies a room's fight spawns (F3-053): when a room loads, each of its fight spawners gets an enemy from the
 * table's row for the room's depth, rolled from the room's own seed, so the room is the same every time it loads. The
 * room next to the boss room gets a second wave. The Warden's room is the Warden's.
 */
final class EnemyMix {

    /** Waves in the room next to the boss room. */
    static final int LAST_WAVES = 2;
    /** The least time between an enemy of the first wave and its successor, which also waits for its fall. */
    static final float WAVE_SECONDS = 3f;

    private record Choice(String prefab, int weight) {
    }

    private record Row(int from, int total, List<Choice> choices) {
    }

    private final List<Row> rows;

    private EnemyMix(List<Row> rows) {
        this.rows = rows;
    }

    static EnemyMix parse(JsonValue json, String source) {
        JsonValue list = json == null ? null : json.get("depths");
        if (list == null || !list.isArray() || list.size == 0) {
            throw new IllegalArgumentException(source + ": expected {\"depths\": [...]} with at least one row");
        }
        List<Row> rows = new ArrayList<>();
        for (JsonValue v = list.child; v != null; v = v.next) {
            int from = v.getInt("from");
            if (!rows.isEmpty() && from <= rows.get(rows.size() - 1).from()) {
                throw new IllegalArgumentException(source + ": rows must go from shallow to deep (from " + from + ")");
            }
            List<Choice> choices = new ArrayList<>();
            int total = 0;
            JsonValue enemies = v.get("enemies");
            for (JsonValue e = enemies == null ? null : enemies.child; e != null; e = e.next) {
                if (e.asInt() <= 0) {
                    throw new IllegalArgumentException(source + ": " + e.name + " needs a weight above 0");
                }
                choices.add(new Choice(e.name, e.asInt()));
                total += e.asInt();
            }
            if (choices.isEmpty()) {
                throw new IllegalArgumentException(source + ": the row from " + from + " has no enemies");
            }
            rows.add(new Row(from, total, choices));
        }
        return new EnemyMix(rows);
    }

    /** An enemy's prefab for a room at {@code depth}. */
    String pick(int depth, RandomXS128 random) {
        Row row = rows.get(0);
        for (Row r : rows) {
            row = r.from() <= depth ? r : row;
        }
        int roll = random.nextInt(row.total());
        for (Choice c : row.choices()) {
            roll -= c.weight();
            if (roll < 0) {
                return c.prefab();
            }
        }
        throw new AssertionError("the weights add up to the total");
    }

    /** Sets every room's spawners as it loads, until the subscription is cancelled. */
    Subscription listen(World world, EventBus events) {
        return events.on(RoomLoaded.class, e -> {
            SectorLayout l = e.layout();
            SectorLayout.Room room = l.room(e.room());
            if (l.sectorX() == 0 && l.sectorZ() == 0 && room.role().equals("boss")) {
                return;
            }
            RandomXS128 random = new RandomXS128(ShooterLoot.propSeed(l.hash(), e.room(), -2));   // no prop's seed
            boolean last = nextToBoss(l, e.room());
            for (int i = 0; i < e.entities().size; i++) {
                int entity = e.entities().get(i);
                Spawner s = world.isAlive(entity) ? world.get(entity, Spawner.class) : null;
                if (s == null || !Rooms.FIGHT.equals(s.waitFor)) {
                    continue;
                }
                s.prefab = pick(room.depth(), random);
                if (last) {
                    s.total *= LAST_WAVES;
                    s.interval = WAVE_SECONDS;
                }
            }
        });
    }

    static boolean nextToBoss(SectorLayout layout, int room) {
        for (SectorLayout.Connection c : layout.connections()) {
            int other = c.roomA() == room ? c.roomB() : c.roomB() == room ? c.roomA() : -1;
            if (other >= 0 && layout.room(other).role().equals("boss")) {
                return true;
            }
        }
        return false;
    }
}
