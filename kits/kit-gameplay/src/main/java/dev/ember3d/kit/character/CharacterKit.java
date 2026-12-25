package dev.ember3d.kit.character;

import dev.ember3d.core.PublicApi;
import dev.ember3d.data.ComponentRegistry;

/** Registers the character kit's components (F3-028, F3-064, F3-065, F3-069, F3-084) so prefabs can use them. */
@PublicApi
public final class CharacterKit {

    private CharacterKit() {
    }

    /**
     * {@link CharacterMotor}, {@link TwinStickControl}, {@link CharacterController}, {@link CharacterControls},
     * {@link Jump}, {@link WallMoves}, {@link LedgeGrab}, {@link CharacterAnimation}, {@link AimBody},
     * {@link FootIk}, {@link FallOut}, {@link Pit}.
     */
    public static void register(ComponentRegistry registry) {
        registry.register(CharacterMotor.class, CharacterMotor::new)
                .register(TwinStickControl.class, TwinStickControl::new)
                .register(CharacterController.class, CharacterController::new)
                .register(CharacterControls.class, CharacterControls::new)
                .register(Jump.class, Jump::new)
                .register(WallMoves.class, WallMoves::new)
                .register(LedgeGrab.class, LedgeGrab::new)
                .register(Crouch.class, Crouch::new)
                .register(CharacterAnimation.class, CharacterAnimation::new)
                .register(AimBody.class, AimBody::new)   // F3-161
                .register(FootIk.class, FootIk::new)
                .register(FallOut.class, FallOut::new)
                .register(Pit.class, Pit::new);
    }
}
