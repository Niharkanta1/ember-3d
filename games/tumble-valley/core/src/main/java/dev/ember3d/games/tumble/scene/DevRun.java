package dev.ember3d.games.tumble.scene;

import dev.ember3d.render.GraphicsLevel;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * A scripted dev run of the valley (F3-091's walk, F3-094's phone budgets): what the run does, the graphics level it
 * runs at (null for the player's setting, which it does not change), whether the game quits when it ends, and for how
 * long the fights go on (0: once through their areas). The run measures the frames, the physics, the making of areas,
 * memory and saving against the budgets and logs them under {@code budget}, and hands the lines to {@code keep} (a
 * launcher's file, since the game itself does not write files; null for none). Dev and profile builds only.
 */
public record DevRun(Kind kind, GraphicsLevel level, boolean exit, float minutes, Consumer<List<String>> keep) {

    /** The four runs of F3-094. */
    public enum Kind {
        /** From the safe place to the arena along the paths, jumping the passages; no area fights. */
        WALK,
        /** Three areas' fights at the enemy limit, with every weapon, blasts, broken props and ragdolls. */
        FIGHTS,
        /** The Foreman: its armour opened with its own rack barrels, then shot from a lift. */
        BOSS,
        /** Standing behind a tree in the forest area with the most trees, the see-through window open. */
        STILL;

        /** The name used in options and logs, as {@code fights}. */
        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        /** @throws IllegalArgumentException for an unknown name */
        public static Kind of(String id) {
            for (Kind k : values()) {
                if (k.id().equalsIgnoreCase(id)) {
                    return k;
                }
            }
            throw new IllegalArgumentException("Unknown run " + id + " (use walk, fights, boss or still)");
        }
    }

    public DevRun {
        Objects.requireNonNull(kind, "kind");
        if (!(minutes >= 0f) || minutes > 120f) {
            throw new IllegalArgumentException("minutes must be 0 to 120 (was " + minutes + ")");
        }
    }

    /** A run whose lines are only logged. */
    public DevRun(Kind kind, GraphicsLevel level, boolean exit, float minutes) {
        this(kind, level, exit, minutes, null);
    }

    /** The walk at the player's graphics level. */
    public static DevRun walk(boolean exit) {
        return new DevRun(Kind.WALK, null, exit, 0f);
    }

    /** A graphics level by name ({@code low}, {@code medium}, {@code high}), or null for none. */
    public static GraphicsLevel level(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        for (GraphicsLevel l : GraphicsLevel.values()) {
            if (l.name().equalsIgnoreCase(name)) {
                return l;
            }
        }
        throw new IllegalArgumentException("Unknown graphics level " + name + " (use low, medium or high)");
    }
}
