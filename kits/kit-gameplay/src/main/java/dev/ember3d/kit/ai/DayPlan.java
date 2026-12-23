package dev.ember3d.kit.ai;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.core.PublicApi;
import dev.ember3d.save.WorldFlags;
import java.util.ArrayList;
import java.util.List;

/**
 * What somebody does all day (F3-136), from a {@code *.schedule.json}; a {@link Schedule} names it by its {@code id}:
 * <pre>{@code
 * { "version": 1, "id": "smith", "day": [
 *   { "from": "06:30", "place": "forge", "clip": "Hammer" },
 *   { "from": "09:00", "place": "church", "days": [7] },
 *   { "from": "18:00", "place": "inn-table", "clip": "Sit", "unless": "lantern.stolen", "by": "inn-door" } ] }
 * }</pre>
 * A {@code place} is the tag of a spawn point. {@code if} and {@code unless} name world flags that are true or false.
 * {@code days} are 1 to 7, the days of a week that begins on day 1. Whoever leaves the map for a place in another one
 * goes to the spawn point {@code by} first and comes back there; with {@code by} alone they are
 * indoors, out of sight. The last entry of a day lasts until the first of the next.
 */
@PublicApi
public final class DayPlan {

    static final int DAY = 24 * 60;

    /** @param days a bit for each of the seven, or 0 for all */
    record Entry(int from, String place, String clip, String on, String unless, String by, int days) {

        boolean holds(int day, WorldFlags flags) {
            return (days == 0 || (days & 1 << (day - 1) % 7) != 0)
                    && (on.isEmpty() || flags.getBool(on, false))
                    && (unless.isEmpty() || !flags.getBool(unless, false));
        }
    }

    private final String id;
    final Entry[] entries;

    private DayPlan(String id, List<Entry> entries) {
        this.id = id;
        this.entries = entries.toArray(new Entry[0]);
    }

    /** Whether this looks like such a file at all. */
    public static boolean isDayPlan(JsonValue json) {
        return json != null && json.isObject() && json.has("version") && json.has("day") && json.get("day").isArray();
    }

    /**
     * Reads one.
     *
     * @param source its name for messages
     * @throws IllegalArgumentException naming everything that is wrong in it, a line each
     */
    public static DayPlan parse(JsonValue json, String source) {
        if (!isDayPlan(json)) {
            throw new IllegalArgumentException(source + ": expected { \"version\": 1, \"id\": ..., \"day\": [ ... ] }");
        }
        List<String> wrong = new ArrayList<>();
        if (json.getInt("version", 0) != 1) {
            wrong.add(source + ": version " + json.getInt("version", 0) + " is not known; this engine reads 1");
        }
        String id = json.getString("id", "");
        if (id.isBlank()) {
            wrong.add(source + " needs an id");
        }
        List<Entry> out = new ArrayList<>();
        int number = 0;
        for (JsonValue v = json.get("day").child; v != null; v = v.next) {
            number++;
            String where = source + ", entry " + number;
            if (!v.isObject()) {
                wrong.add(where + " must be an object");
                continue;
            }
            int from = minutes(v.getString("from", ""));
            if (from < 0) {
                wrong.add(where + ": from must be an hour such as 06:30 (was \"" + v.getString("from", "") + "\")");
            } else if (!out.isEmpty() && from < out.get(out.size() - 1).from) {
                wrong.add(where + ": " + v.getString("from") + " is earlier than the entry before; put them in order");
            }
            String place = v.getString("place", "");
            if (place.isBlank() && v.getString("by", "").isBlank()) {
                wrong.add(where + " needs a place, the tag of a spawn point, or by, the door they go in by");
            }
            out.add(new Entry(Math.max(from, 0), place, v.getString("clip", ""), v.getString("if", ""),
                    v.getString("unless", ""), v.getString("by", ""), days(v.get("days"), where, wrong)));
        }
        if (number == 0) {
            wrong.add(source + ": the day is empty");
        }
        if (!wrong.isEmpty()) {
            throw new IllegalArgumentException(String.join("\n", wrong));
        }
        return new DayPlan(id, out);
    }

    private static int days(JsonValue list, String where, List<String> wrong) {
        int days = 0;
        if (list == null) {
            return days;
        }
        boolean right = list.isArray() && list.child != null;
        for (JsonValue d = right ? list.child : null; d != null; d = d.next) {
            int day = d.isLong() ? d.asInt() : 0;
            right &= day >= 1 && day <= 7;
            days |= 1 << day - 1;
        }
        if (!right) {
            wrong.add(where + ": days must be a list of numbers from 1 to 7");
        }
        return days;
    }

    /** Minutes since midnight, or -1. */
    private static int minutes(String hour) {
        if (!hour.matches("\\d{1,2}:\\d{2}")) {
            return -1;
        }
        int colon = hour.indexOf(':');
        int h = Integer.parseInt(hour.substring(0, colon));
        int m = Integer.parseInt(hour.substring(colon + 1));
        return h < 24 && m < 60 ? h * 60 + m : -1;
    }

    /** What a {@link Schedule} calls it by. */
    public String id() {
        return id;
    }

    /** The places it names, in order; some may be there twice. */
    public List<String> places() {
        List<String> out = new ArrayList<>();
        for (Entry each : entries) {
            if (!each.place().isEmpty()) {
                out.add(each.place());
            }
        }
        return out;
    }

    /** The places by which somebody leaves a map. */
    public List<String> ways() {
        List<String> out = new ArrayList<>();
        for (Entry each : entries) {
            if (!each.by().isEmpty()) {
                out.add(each.by());
            }
        }
        return out;
    }

    /** The clips it plays. */
    public List<String> clips() {
        List<String> out = new ArrayList<>();
        for (Entry each : entries) {
            if (!each.clip().isEmpty()) {
                out.add(each.clip());
            }
        }
        return out;
    }

    /**
     * The minute, counted from the midnight before day 1, at which began what is due now; {@link Integer#MIN_VALUE}
     * when nothing was due for a week.
     */
    int since(int day, int minute, WorldFlags flags) {
        for (int back = 0; back <= 7; back++) {
            int then = day - back;
            for (int i = entries.length - 1; i >= 0; i--) {
                // Days before the first are taken as if they had been, for a night that began before the game.
                if ((back > 0 || entries[i].from() <= minute) && entries[i].holds(then + 7, flags)) {
                    return (then - 1) * DAY + entries[i].from();
                }
            }
        }
        return Integer.MIN_VALUE;
    }

    /** The entry that began then, as {@link #since} tells. */
    int entry(int since, WorldFlags flags) {
        int day = Math.floorDiv(since, DAY) + 1;
        int from = Math.floorMod(since, DAY);
        for (int i = entries.length - 1; i >= 0; i--) {
            if (entries[i].from() == from && entries[i].holds(day + 7, flags)) {
                return i;
            }
        }
        return -1;
    }
}
