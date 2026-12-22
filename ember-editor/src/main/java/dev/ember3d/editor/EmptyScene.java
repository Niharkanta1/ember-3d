package dev.ember3d.editor;

import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;

/** What the edited copy of a game starts with: the editor opens over it, and nothing of the game begins (F3-108). */
final class EmptyScene extends Scene {

    @Override
    protected void enter(EngineContext context) {
    }
}
