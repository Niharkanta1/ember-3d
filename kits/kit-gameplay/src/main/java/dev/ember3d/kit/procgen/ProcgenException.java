package dev.ember3d.kit.procgen;

import dev.ember3d.core.PublicApi;
import java.util.List;

/** Rules that cannot be used, or a sector that cannot be generated (F3-038); lists every problem. */
@PublicApi
public final class ProcgenException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final List<String> problems;

    public ProcgenException(String summary, List<String> problems) {
        super(summary + ":\n  " + String.join("\n  ", problems));
        this.problems = List.copyOf(problems);
    }

    /** Every problem, one line each. */
    public List<String> problems() {
        return problems;
    }
}
