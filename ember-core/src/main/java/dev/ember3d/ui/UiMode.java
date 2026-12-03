package dev.ember3d.ui;

import dev.ember3d.core.PublicApi;

/** How the UI is laid out (Ember2D F-012; redefined for 3D in F3-004, {@code EngineConfig.uiMode}). */
@PublicApi
public enum UiMode {
    /**
     * A reference size ({@code EngineConfig.uiWidth x uiHeight}) scaled uniformly to fit the window; the spare width
     * or height is added to the UI area, so there are no bars and the layout looks the same on every screen.
     */
    VIRTUAL,
    /** In screen pixels divided by {@code EngineConfig.uiScale}: smooth text at native resolution (the default). */
    SCREEN
}
