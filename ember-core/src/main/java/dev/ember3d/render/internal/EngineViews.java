package dev.ember3d.render.internal;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.utils.Array;
import dev.ember3d.render.RenderView;
import dev.ember3d.render.RenderViews;
import dev.ember3d.render.SeeThroughWindow;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/** The renderer's views (F3-123): the main one first, then the added ones in the order they are drawn. */
final class EngineViews implements RenderViews {

    final Array<EngineView> all = new Array<>(true, MAX);
    final MaterialLibrary library;
    final EnvironmentStage environment;
    final SeeThroughWindow window;
    final BooleanSupplier smoothWindow;
    int screenWidth = 1;
    int screenHeight = 1;
    private int frame;

    EngineViews(PerspectiveCamera camera, PostChain post, MaterialLibrary library, EnvironmentStage environment,
            SeeThroughWindow window, BooleanSupplier smoothWindow) {
        this.window = window;
        this.smoothWindow = smoothWindow;
        this.library = library;
        this.environment = environment;
        all.add(new EngineView(this, camera, post));
    }

    @Override
    public EngineView main() {
        return all.first();
    }

    @Override
    public RenderView add(PerspectiveCamera camera) {
        Objects.requireNonNull(camera, "camera");
        if (all.size >= MAX) {
            throw new IllegalStateException("There are " + MAX + " views already, the main one included; remove one "
                    + "first (a scene removes its own in exit)");
        }
        EngineView view = new EngineView(this, camera, null);
        all.add(view);
        return view;
    }

    @Override
    public int size() {
        return all.size;
    }

    @Override
    public RenderView get(int index) {
        if (index < 0 || index >= all.size) {
            throw new IndexOutOfBoundsException("index " + index + " is outside 0 to " + (all.size - 1));
        }
        return all.get(index);
    }

    @Override
    public RenderView at(float x, float y) {
        float right = x / windowWidth();
        float up = 1f - y / windowHeight();
        for (int i = all.size - 1; i >= 0; i--) {
            EngineView v = all.get(i);
            if (v.onScreen() && v.contains(right, up)) {
                return v;
            }
        }
        return null;
    }

    static float windowWidth() {
        return Math.max(1, Gdx.graphics.getWidth());
    }

    static float windowHeight() {
        return Math.max(1, Gdx.graphics.getHeight());
    }

    @Override
    public void clear() {
        while (all.size > 1) {
            all.peek().remove();
        }
        main().reset();
    }

    void resize(int width, int height) {
        screenWidth = width;
        screenHeight = height;
        for (int i = 0; i < all.size; i++) {
            all.get(i).place();
        }
    }

    /** Starts a frame: which views are drawn in it, with their cameras as they are now. */
    void beginFrame() {
        frame++;
        for (int i = 0; i < all.size; i++) {
            EngineView v = all.get(i);
            v.due = v.isEnabled() && (v.every == 1 || !v.drawn || (frame + i) % v.every == 0);
            if (v.due || i == 0) {   // the main camera is asked by others too, such as the sound
                v.updateCamera();
            }
        }
    }

    /** The view the shared work is done for: the main one, else the first on the screen; the main one if none is. */
    EngineView lead() {
        for (int i = 0; i < all.size; i++) {
            if (all.get(i).onScreen()) {
                return all.get(i);
            }
        }
        return main();
    }

    void dispose() {
        while (all.size > 1) {
            all.peek().remove();
        }
        main().post().dispose();
    }
}
