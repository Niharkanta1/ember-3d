package dev.ember3d.kit.character;

import dev.ember3d.core.PublicApi;
import dev.ember3d.data.ComponentRegistry;

/** Registers the character kit's components (F3-028, F3-064) so prefabs can use them. */
@PublicApi
public final class CharacterKit {

    private CharacterKit() {
    }

    /** {@link CharacterMotor}, {@link TwinStickControl}, {@link CharacterController}, {@link CharacterControls}. */
    public static void register(ComponentRegistry registry) {
        registry.register(CharacterMotor.class, CharacterMotor::new)
                .register(TwinStickControl.class, TwinStickControl::new)
                .register(CharacterController.class, CharacterController::new)
                .register(CharacterControls.class, CharacterControls::new);
    }
}
