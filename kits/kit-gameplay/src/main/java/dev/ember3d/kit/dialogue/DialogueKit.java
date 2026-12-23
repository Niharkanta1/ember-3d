package dev.ember3d.kit.dialogue;

import dev.ember3d.core.PublicApi;
import dev.ember3d.data.ComponentRegistry;

/** Registers {@link Talker}, so maps and prefabs can use it (F3-132). */
@PublicApi
public final class DialogueKit {

    private DialogueKit() {
    }

    public static void register(ComponentRegistry registry) {
        registry.register(Talker.class, Talker::new);
    }
}
