package dev.ember3d.scene3d;

import dev.ember3d.core.PublicApi;
import java.util.List;

/** A level had invalid nodes (F3-021): every problem, each naming its node. */
@PublicApi
public final class LevelException extends RuntimeException {

    private final List<String> problems;

    public LevelException(String summary, List<String> problems) {
        super(summary + ":\n  " + String.join("\n  ", problems));
        this.problems = List.copyOf(problems);
    }

    /** The problems, one per invalid node property. */
    public List<String> problems() {
        return problems;
    }
}
