package dev.ember3d.render.internal;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.g3d.RenderableProvider;
import com.badlogic.gdx.utils.Array;
import dev.ember3d.render.RenderLook;

/** What the world pass needs to know of one camera's picture, and what it found for it in this frame (F3-123). */
final class PassView {

    PerspectiveCamera camera;
    /** The size it is drawn at, in pixels. */
    int width = 1;
    int height = 1;
    int layers = ~0;
    boolean shadows = true;
    RenderLook look = RenderLook.LIT;
    /** The texture this view draws into; models that show it are left out. Null for none. */
    String target;
    /** What its picture is cleared with, for fog before it (F3-166). */
    Color background = Color.BLACK;
    /** Its own see-through window; null for none, or the renderer's in the leading view (F3-181). */
    dev.ember3d.render.SeeThroughWindow window;
    /** False: only the work that all views share is done for it. */
    boolean colors = true;

    final ViewCulling culling = new ViewCulling();
    final Array<RenderableProvider> onScreen = new Array<>(false, 256);
    final Array<WorldPass.Drawn> outlined = new Array<>(false, 16);
    /** A model in it reads the scene's depth (F3-016): this frame, and the last one it was drawn in. */
    boolean readsSceneDepth;
    boolean drewSceneDepth;

    void beginFrame(boolean cull) {
        culling.setEnabled(cull);
        culling.begin(camera);
        onScreen.clear();
        outlined.clear();
        readsSceneDepth = false;
    }

    boolean showsLayer(int layer) {
        return (layers & 1 << layer) != 0;
    }
}
