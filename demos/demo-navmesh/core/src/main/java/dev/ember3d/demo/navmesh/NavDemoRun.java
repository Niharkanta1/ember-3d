package dev.ember3d.demo.navmesh;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * A scripted run of one scene that is measured against F3-101's budgets.
 *
 * @param agents in the crowd, for {@link Kind#CROWD}
 * @param minutes how long; 0 for the kind's own length
 * @param exit whether the demo ends with the run
 * @param keep gets the run's lines, to write them down; the demo itself writes no files. Null for the log only
 */
public record NavDemoRun(Kind kind, int agents, float minutes, boolean exit, Consumer<List<String>> keep) {

    /** What a run plays. */
    public enum Kind {
        /** The player walks a round, workers are sent about, doors open and close, a crate is moved. */
        TOWER(1f),
        /** The crowd crosses between its two gates through the doorway. */
        CROWD(2f),
        /** Over the generated ground at 8 m/s with both teams of hunters behind. */
        GROUND(1f);

        final float length;

        Kind(float length) {
            this.length = length;
        }

        /** The name in options and lines, as {@code crowd}. */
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
            throw new IllegalArgumentException("Unknown scene " + id + " (use tower, crowd or ground)");
        }
    }

    public NavDemoRun {
        Objects.requireNonNull(kind, "kind");
        if (!(minutes >= 0f) || minutes > 60f) {
            throw new IllegalArgumentException("minutes must be 0 to 60 (was " + minutes + ")");
        }
        if (agents < 2 || agents > CrowdShow.MOST) {
            throw new IllegalArgumentException("agents must be 2 to " + CrowdShow.MOST + " (was " + agents + ")");
        }
    }

    float seconds() {
        return 60f * (minutes > 0f ? minutes : kind.length);
    }

    /** As in the lines: {@code crowd of 50}. */
    String title() {
        return kind == Kind.CROWD ? kind.id() + " of " + agents : kind.id();
    }
}
