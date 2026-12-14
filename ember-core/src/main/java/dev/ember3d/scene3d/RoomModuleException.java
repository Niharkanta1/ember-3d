package dev.ember3d.scene3d;

import dev.ember3d.core.PublicApi;
import java.util.List;

/** A room module is not valid (F3-035): every problem, each naming the asset and, where it has one, the node. */
@PublicApi
public final class RoomModuleException extends RuntimeException {

    private final List<String> problems;

    public RoomModuleException(String summary, List<String> problems) {
        super(summary + ":\n  " + String.join("\n  ", problems));
        this.problems = List.copyOf(problems);
    }

    public List<String> problems() {
        return problems;
    }
}
