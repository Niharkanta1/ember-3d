package dev.ember3d.kit.strategy;

import com.badlogic.gdx.math.Vector2;
import dev.ember3d.core.PublicApi;

/** How a group stands when it arrives (F3-146). The name, in capitals, is a word of an order's detail. */
@PublicApi
public enum Formation {
    /** Two ranks, wide. */
    LINE,
    /** About as wide as deep. */
    BLOCK,
    /** One in front, each rank wider. */
    WEDGE,
    /** As a block with twice the room. */
    LOOSE;

    /** How many stand in a rank, 0 being the front one, of a group of {@code count}. */
    int width(int rank, int count) {
        return switch (this) {
            case LINE -> Math.max(5, (count + 1) / 2);
            case WEDGE -> 1 + rank * 2;
            default -> (int) Math.ceil(Math.sqrt(count) * 1.2);
        };
    }

    float spacing() {
        return this == LOOSE ? 2f : 1f;
    }

    /** The place of one in a rank: x to the right, y ahead, in steps; the ranks are centred by the caller. */
    Vector2 place(int rank, int index, int inRank, Vector2 out) {
        float shift = this == LOOSE && (rank & 1) == 1 ? 0.5f : 0f;
        return out.set((index - (inRank - 1) / 2f + shift) * spacing(), -rank * spacing());
    }

    /** The formation named in an order's detail, or {@code other}. */
    static Formation in(String detail, Formation other) {
        for (Formation f : values()) {
            if (detail.contains(f.name())) {
                return f;
            }
        }
        return other;
    }
}
