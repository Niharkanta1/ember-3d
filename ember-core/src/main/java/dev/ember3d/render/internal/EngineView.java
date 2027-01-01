package dev.ember3d.render.internal;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
import dev.ember3d.render.PostEffects;
import dev.ember3d.render.RenderLook;
import dev.ember3d.render.RenderView;
import dev.ember3d.render.SeeThroughWindow;
import java.util.Objects;

/** One view (F3-123): its settings, its place in pixels, its texture and its own chain of effects. */
final class EngineView implements RenderView {

    private static final int MAX_TEXTURE = 4096;

    final PassView pass = new PassView();
    private final EngineViews views;
    private final boolean isMain;
    private PostChain post;     // made when first needed; the main view's is the renderer's
    private boolean enabled = true;
    private boolean removed;
    // Shares of the screen.
    private float shareX;
    private float shareY;
    private float shareWidth = 1f;
    private float shareHeight = 1f;
    // Pixels, y up; a texture's are its size.
    int x;
    int y;
    private String textureId;
    private int textureWidth;
    private int textureHeight;
    private FrameBuffer buffer;
    int every = 1;
    private Color clear;        // null: the renderer's
    private float flatHeight;
    boolean debugShapes = true;
    /** Whether it is drawn in this frame, and whether it ever was. */
    boolean due;
    boolean drawn;
    private final Vector3 far = new Vector3();

    EngineView(EngineViews views, PerspectiveCamera camera, PostChain post) {
        this.views = views;
        this.post = post;
        this.isMain = post != null;
        pass.camera = camera;
        place();
    }

    // ---- For the renderer ----

    boolean onScreen() {
        return enabled && textureId == null;
    }

    /** Whether it leaves some of the window free. */
    boolean isPart() {
        return shareX != 0f || shareY != 0f || shareWidth != 1f || shareHeight != 1f;
    }

    boolean contains(float right, float up) {
        return right >= shareX && right <= shareX + shareWidth && up >= shareY && up <= shareY + shareHeight;
    }

    /** Works out its place in pixels. Neighbours share an edge, whatever the rounding. */
    void place() {
        if (textureId != null) {
            x = 0;
            y = 0;
            pass.width = textureWidth;
            pass.height = textureHeight;
        } else {
            x = Math.round(shareX * views.screenWidth);
            y = Math.round(shareY * views.screenHeight);
            pass.width = Math.max(1, Math.round((shareX + shareWidth) * views.screenWidth) - x);
            pass.height = Math.max(1, Math.round((shareY + shareHeight) * views.screenHeight) - y);
        }
    }

    void updateCamera() {
        PerspectiveCamera camera = pass.camera;
        camera.viewportWidth = pass.width;
        camera.viewportHeight = pass.height;
        camera.update();
        if (!isMain && flatHeight > 0f) {
            WorldCamera.flatten(camera, flatHeight, far);
        }
    }

    PostChain post() {
        if (post == null) {
            post = new PostChain(views.library);
            post.setEnvironment(views.environment);
        }
        return post;
    }

    Color clearColor(Color renderers) {
        return clear == null ? renderers : clear;
    }

    /** What the effects write to; null for the window. */
    FrameBuffer buffer() {
        if (textureId != null && buffer == null && Gdx.gl != null) {
            buffer = new FrameBuffer(Pixmap.Format.RGBA8888, textureWidth, textureHeight, false);
            buffer.getColorBufferTexture().setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
            buffer.bind();   // black until it is drawn, not what the memory held
            Gdx.gl.glClearColor(0f, 0f, 0f, 1f);
            Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
            FrameBuffer.unbind();
        }
        return buffer;
    }

    /** Back to the whole window with nothing changed; the main view's effects stay. */
    void reset() {
        setScreen(0f, 0f, 1f, 1f);
        clear = null;
        enabled = true;
        debugShapes = true;
        pass.layers = ~0;
        pass.look = RenderLook.LIT;
    }

    private void freeTexture() {
        if (textureId != null) {
            views.library.removeViewTexture(textureId);
            textureId = null;
        }
        if (buffer != null) {
            buffer.dispose();
            buffer = null;
        }
    }

    // ---- RenderView ----

    @Override
    public PerspectiveCamera camera() {
        return pass.camera;
    }

    @Override
    public RenderView setScreen(float x, float y, float width, float height) {
        float slack = 1.0001f;
        if (!(x >= 0f && y >= 0f && width > 0f && height > 0f && x + width <= slack && y + height <= slack)) {
            throw new IllegalArgumentException("A view's part of the screen is given in shares from 0 to 1 (was "
                    + x + ", " + y + ", " + width + ", " + height + ")");
        }
        check();
        freeTexture();
        pass.target = null;
        every = 1;
        shareX = x;
        shareY = y;
        shareWidth = width;
        shareHeight = height;
        place();
        return this;
    }

    @Override
    public RenderView setTexture(String id, int width, int height) {
        Objects.requireNonNull(id, "id");
        if (isMain) {
            throw new IllegalStateException("The main view is on the screen; add a view for a texture");
        }
        if (width < 1 || height < 1 || width > MAX_TEXTURE || height > MAX_TEXTURE) {
            throw new IllegalArgumentException("A view's texture is 1 to " + MAX_TEXTURE + " pixels wide and high (was "
                    + width + " x " + height + ")");
        }
        check();
        if (!id.equals(textureId)) {
            String taken = views.library.textureTaken(id);
            if (taken != null) {
                throw new IllegalArgumentException("The ID \"" + id + "\" " + taken);
            }
        }
        freeTexture();
        textureId = id;
        textureWidth = width;
        textureHeight = height;
        pass.target = id;
        debugShapes = false;
        drawn = false;
        views.library.addViewTexture(id, this::texture);
        place();
        return this;
    }

    @Override
    public String textureId() {
        return textureId;
    }

    @Override
    public Texture texture() {
        FrameBuffer b = buffer();
        return b == null ? null : b.getColorBufferTexture();
    }

    @Override
    public RenderView setEvery(int frames) {
        if (frames < 1) {
            throw new IllegalArgumentException("frames must be 1 or more (was " + frames + ")");
        }
        if (textureId == null) {
            throw new IllegalStateException("A view on the screen is drawn in every frame; only one with a texture can "
                    + "skip some (call setTexture first)");
        }
        every = frames;
        return this;
    }

    @Override
    public Rectangle getArea(Rectangle out) {
        return out.set(x, y, pass.width, pass.height);
    }

    @Override
    public Rectangle getScreen(Rectangle out) {
        return out.set(shareX, shareY, shareWidth, shareHeight);
    }

    @Override
    public RenderView setClearColor(float r, float g, float b, float a) {
        clear = new Color(r, g, b, a);
        return this;
    }

    @Override
    public RenderView setLayers(int mask) {
        pass.layers = mask;
        return this;
    }

    @Override
    public int layers() {
        return pass.layers;
    }

    @Override
    public RenderView setEnabled(boolean enabled) {
        if (enabled && !this.enabled) {
            drawn = false;
        }
        this.enabled = enabled;
        return this;
    }

    @Override
    public boolean isEnabled() {
        return enabled;
    }

    @Override
    public RenderView setShadows(boolean shadows) {
        if (isMain) {
            throw new IllegalStateException("The shadow map is made for the main view; switch shadows off for all "
                    + "with lighting().shadows");
        }
        pass.shadows = shadows;
        return this;
    }

    @Override
    public RenderView setLook(RenderLook look) {
        pass.look = Objects.requireNonNull(look, "look");
        return this;
    }

    @Override
    public RenderLook look() {
        return pass.look;
    }

    @Override
    public RenderView setFlatView(float height) {
        flatHeight = height;
        if (isMain) {
            ((WorldCamera) pass.camera).flatHeight = height;
        }
        return this;
    }

    @Override
    public RenderView setDebugShapes(boolean shown) {
        debugShapes = shown;
        return this;
    }

    @Override
    public PostEffects postEffects() {
        return post();
    }

    @Override
    public RenderView sharePostEffects(boolean share) {
        if (isMain) {
            throw new IllegalStateException("These are the main view's effects");
        }
        post().useEffectsOf(share ? views.main().post() : null);
        return this;
    }

    @Override
    public SeeThroughWindow seeThrough() {
        if (isMain) {
            return views.window;
        }
        if (pass.window == null) {
            pass.window = new SeeThroughWindow(views.smoothWindow);
        }
        return pass.window;
    }

    @Override
    public Ray ray(float px, float py, Ray out) {
        float right;
        float up;
        if (textureId != null) {
            right = px / textureWidth;
            up = 1f - py / textureHeight;
        } else {
            right = (px / EngineViews.windowWidth() - shareX) / shareWidth;
            up = (1f - py / EngineViews.windowHeight() - shareY) / shareHeight;
        }
        out.origin.set(2f * right - 1f, 2f * up - 1f, -1f).prj(pass.camera.invProjectionView);
        far.set(2f * right - 1f, 2f * up - 1f, 1f).prj(pass.camera.invProjectionView);
        out.direction.set(far).sub(out.origin).nor();
        return out;
    }

    @Override
    public void remove() {
        if (isMain) {
            throw new IllegalStateException("The main view cannot be removed; switch it off with setEnabled(false)");
        }
        if (removed) {
            return;
        }
        removed = true;
        freeTexture();
        views.all.removeValue(this, true);
        if (post != null) {
            post.dispose();
        }
    }

    private void check() {
        if (removed) {
            throw new IllegalStateException("The view was removed");
        }
    }
}
