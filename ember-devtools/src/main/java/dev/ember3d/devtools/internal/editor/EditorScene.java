package dev.ember3d.devtools.internal.editor;

import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.assets.AssetReloaded;

/**
 * The scene the editor pushes on top of the game's (F3-055): its own world without game systems, so nothing in it acts.
 * The game's scene waits below, unchanged, until this one is popped.
 */
final class EditorScene extends Scene {

    private final Editor editor;

    EditorScene(Editor editor) {
        this.editor = editor;
    }

    @Override
    protected void enter(EngineContext context) {
        editor.entered(world());
    }

    @Override
    protected void exit() {
        editor.exited();
    }

    @Override
    protected void update(float delta) {
        editor.update();
    }

    @Override
    protected boolean onAssetReloaded(AssetReloaded event) {
        editor.assetReloaded(event);
        return true;   // a changed Tiled map must not restart the editor
    }
}
