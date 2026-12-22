package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import dev.ember3d.core.Log;
import dev.ember3d.ecs.World;
import dev.ember3d.render.RenderLook;
import dev.ember3d.render.RenderView;
import dev.ember3d.render.RenderViews;
import dev.ember3d.render.Renderer;
import imgui.ImDrawList;
import imgui.ImGui;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiWindowFlags;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * The scene in one, two or four parts, each with its own camera and look, and the picture of a selected camera
 * (F3-123). The part under the pointer is the renderer's main view, so that everything the editor does with the pointer
 * works in it as in a single one; the others are textures that are drawn less often.
 */
final class SceneViews {

    /** Frames between two pictures of a part that the pointer is not on. */
    static final int EVERY = 4;
    /** The same in a world of many entities, where each picture takes milliseconds. */
    static final int EVERY_IN_LARGE = 8;
    static final int LARGE = 2000;
    static final int MOST = 4;
    private static final Log LOG = Log.get("editor");
    private static final String CAMERA = "editor.camera";
    /** The part of the scene's height that a selected camera's picture takes. */
    private static final float CAMERA_SHARE = 0.28f;
    private static final float FIELD_OF_VIEW = 50f;

    /** One part, with where it looks from while the pointer is elsewhere. */
    private static final class Part {
        final FlyCamera fly = new FlyCamera();
        final PerspectiveCamera camera = new PerspectiveCamera();
        RenderLook look = RenderLook.LIT;
        float gameView;     // the field of view while the game's camera is looked through, or 0
        boolean placed;     // it has looked at something
        RenderView view;
    }

    /** What is kept of the parts while the game is loaded again. */
    record Kept(int count, int active, List<FlyCamera> flies, List<RenderLook> looks) {
    }

    private final ViewArea whole;
    private final FlyCamera fly;
    private final Part[] parts = new Part[MOST];
    private int count = 1;
    private int active;
    /** Shows the camera of the selected thing. */
    boolean cameraShown = true;
    private final PerspectiveCamera camera = new PerspectiveCamera();
    private final CameraPicture picture = new CameraPicture();
    private RenderView cameraView;
    private boolean cameraDrawn;
    private int cameraOf;
    private int cameraAge;

    private Renderer renderer;
    // The game's own views, off while the editor is open.
    private final List<RenderView> gameViews = new ArrayList<>();
    private final Rectangle gameScreen = new Rectangle();
    private RenderLook gameLook = RenderLook.LIT;
    private int gameLayers;
    private boolean gameEnabled;
    private boolean full;   // said that there are too many

    /** @param fly the camera that the editor moves: the active part's */
    SceneViews(ViewArea whole, FlyCamera fly) {
        this.whole = Objects.requireNonNull(whole, "view");
        this.fly = fly;
        for (int i = 0; i < MOST; i++) {
            parts[i] = new Part();
        }
    }

    // ---- The parts ----

    int count() {
        return count;
    }

    int active() {
        return active;
    }

    RenderLook look() {
        return parts[active].look;
    }

    void setLook(RenderLook look) {
        parts[active].look = look;
    }

    /** One, two or four parts. New ones look at the same place from above, from the front and from the right. */
    void show(int parts) {
        if (parts != 1 && parts != 2 && parts != MOST) {
            throw new IllegalArgumentException("1, 2 or 4 (was " + parts + ")");
        }
        if (active >= parts) {   // the part that was worked in stays
            this.parts[0].fly.set(fly);
            this.parts[0].look = look();
            active = 0;
        }
        count = parts;
        for (int i = 0; i < MOST; i++) {
            Part part = this.parts[i];
            if (i >= count) {
                close(part);
            } else if (i != active && !part.placed) {
                part.placed = true;
                part.fly.set(fly);
                switch (i) {
                    case 1 -> part.fly.along(0f, -90f);
                    case 2 -> part.fly.along(0f, 0f);
                    case 3 -> part.fly.along(-90f, 0f);
                    default -> { }
                }
            }
        }
    }

    /**
     * Makes the part under the pointer the one that is worked in.
     *
     * @param gameView the active part's field of view of the game's camera, or 0
     * @return the same for the part that is active now
     */
    float follow(float gameView) {
        if (count == 1 || whole.pointerTaken()) {
            return gameView;
        }
        return follow(partAt(ImGui.getMousePosX(), ImGui.getMousePosY()), gameView);
    }

    private float follow(int next, float gameView) {
        if (next < 0 || next == active) {
            return gameView;
        }
        Part old = parts[active];
        old.fly.set(fly);
        old.gameView = gameView;
        old.placed = true;
        active = next;
        fly.set(parts[next].fly);
        if (parts[next].view != null) {
            parts[next].view.setEnabled(false);
        }
        return parts[next].gameView;
    }

    /** For an asset that is held over the scene: ImGui has the mouse then, so the place is given. */
    float followHeld(float x, float y, float gameView) {
        return follow(partAt(whole.x() + x, whole.y() + y), gameView);
    }

    private int partAt(float x, float y) {
        for (int i = 0; i < count; i++) {
            if (x >= left(i) && x < left(i) + width() && y >= top(i) && y < top(i) + height()) {
                return i;
            }
        }
        return -1;
    }

    private float left(int part) {
        return whole.x() + part % 2 * width();
    }

    private float top(int part) {
        return whole.y() + part / 2 * height();
    }

    private float width() {
        return whole.width() / (count > 1 ? 2f : 1f);
    }

    private float height() {
        return whole.height() / (count > 2 ? 2f : 1f);
    }

    /** All parts look at a box, each from its side; the active one has done so already. */
    void frame(BoundingBox box) {
        for (int i = 0; i < count; i++) {
            if (i != active) {
                parts[i].gameView = 0f;
                parts[i].fly.frame(box, FIELD_OF_VIEW, width() / Math.max(1f, height()));
            }
        }
        for (int i = count; i < MOST; i++) {
            parts[i].placed = false;   // it looks where the others do when it comes
        }
    }

    Kept keep() {
        List<FlyCamera> flies = new ArrayList<>();
        List<RenderLook> looks = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            FlyCamera copy = new FlyCamera();
            copy.set(i == active ? fly : parts[i].fly);
            flies.add(copy);
            looks.add(parts[i].look);
        }
        return new Kept(count, active, flies, looks);
    }

    /** Goes on with what {@link #keep} returned; the editor sets its own camera itself. */
    void restore(Kept kept) {
        if (kept == null || kept.count() != count) {
            for (Part part : parts) {
                part.placed = false;
            }
            show(count);
            return;
        }
        for (int i = 0; i < count; i++) {
            parts[i].fly.set(kept.flies().get(i));
            parts[i].look = kept.looks().get(i);
            parts[i].placed = true;
        }
        fly.set(kept.flies().get(active));
    }

    /** The same after the game was loaded again, with the number of parts. */
    void restoreAll(Kept kept) {
        if (kept != null) {
            count = kept.count();
            active = kept.active();
            restore(kept);
        }
    }

    // ---- With the renderer ----

    void open(Renderer renderer) {
        this.renderer = renderer;
        RenderViews views = renderer.views();
        for (int i = 1; i < views.size(); i++) {
            if (views.get(i).isEnabled()) {
                gameViews.add(views.get(i).setEnabled(false));
            }
        }
        RenderView main = views.main();
        main.getScreen(gameScreen);
        gameLook = main.look();
        gameLayers = main.layers();
        gameEnabled = main.isEnabled();
        main.setEnabled(true).setLayers(~0);
    }

    void close() {
        for (Part part : parts) {
            close(part);
        }
        if (cameraView != null) {
            cameraView.remove();
            cameraView = null;
        }
        cameraDrawn = false;
        gameViews.forEach(view -> view.setEnabled(true));
        gameViews.clear();
        renderer.views().main().setScreen(gameScreen.x, gameScreen.y, gameScreen.width, gameScreen.height)
                .setLook(gameLook).setLayers(gameLayers).setEnabled(gameEnabled);
        renderer = null;
    }

    private static void close(Part part) {
        if (part.view != null) {
            part.view.remove();
            part.view = null;
        }
    }

    /**
     * Before the world is drawn, when the main camera has its place: sets what each part shows.
     *
     * @param entities how many the world has; with many of them the other parts are drawn less often
     */
    void place(PerspectiveCamera main, int entities) {
        float w = 1f / (count > 1 ? 2f : 1f);
        float h = 1f / (count > 2 ? 2f : 1f);
        renderer.views().main().setScreen(active % 2 * w, 1f - (active / 2 + 1) * h, w, h).setLook(look());
        for (int i = 0; i < count; i++) {
            if (i == active) {
                continue;
            }
            Part part = parts[i];
            part.view = texture(part.view, part.camera, "editor.part." + i, width(), height(),
                    entities > LARGE ? EVERY_IN_LARGE : EVERY);
            if (part.view == null) {
                continue;
            }
            part.fly.applyTo(part.camera);
            part.camera.near = main.near;
            part.camera.far = main.far;
            part.camera.fieldOfView = part.gameView > 0f ? part.gameView : FIELD_OF_VIEW;
            part.view.setFlatView(part.fly.flatHeight(part.camera.fieldOfView)).setLook(part.look).setEnabled(true);
        }
    }

    /** The view with a texture of this size, made when there is none; null when the game has too many. */
    private RenderView texture(RenderView view, PerspectiveCamera camera, String id, float width, float height,
            int every) {
        RenderView out = view;
        if (out == null) {
            if (renderer.views().size() >= RenderViews.MAX) {
                if (!full) {
                    full = true;
                    LOG.warn("The game has too many views of its own for all parts of the scene");
                }
                return null;
            }
            out = renderer.views().add(camera).sharePostEffects(true);
        }
        int w = Math.max(1, Math.min(4096, Math.round(width)));
        int h = Math.max(1, Math.min(4096, Math.round(height)));
        Texture now = out.textureId() == null ? null : out.texture();
        if (now == null || now.getWidth() != w || now.getHeight() != h) {
            out.setTexture(id, w, h).setDebugShapes(true);
        }
        out.setEvery(every);
        return out;
    }

    /** Shows what the camera of the selected entity sees; {@link World#NONE} for nothing. */
    void placeCamera(World world, int entity, SurfacePick surfaces, Vector3 gameDirection, float gameFieldOfView) {
        boolean shown = cameraShown && CameraPicture.shows(world, entity);
        if (shown) {
            float h = Math.max(60f, whole.height() * CAMERA_SHARE);
            cameraView = texture(cameraView, camera, CAMERA, h * 16f / 9f, h, 2);
            shown = cameraView != null;
        }
        if (cameraView != null) {
            cameraView.setEnabled(shown).setDebugShapes(false);
        }
        if (shown) {
            camera.near = 0.1f;
            camera.far = 1000f;
            if (--cameraAge < 0 || entity != cameraOf) {   // looking for walls takes milliseconds in a large map
                cameraAge = 10;
                cameraOf = entity;
                picture.place(world, entity, surfaces, camera, gameDirection, gameFieldOfView);
            }
        }
        cameraDrawn = shown;
    }

    /** Whether the picture of a selected camera shows. */
    boolean showsCamera() {
        return cameraDrawn;
    }

    // ---- With ImGui ----

    /** The other parts' pictures, the lines between them and the selected camera's picture. */
    void draw(boolean chips) {
        if (count > 1 || cameraDrawn) {
            whole.beginHandles();
            ImDrawList list = whole.drawList();
            for (int i = 0; i < count; i++) {
                if (i != active && parts[i].view != null) {
                    list.addImage(parts[i].view.texture().getTextureObjectHandle(), left(i), top(i),
                            left(i) + width(), top(i) + height());
                }
            }
            int line = ImGui.getColorU32(0f, 0f, 0f, 1f);
            if (count > 1) {
                float x = whole.x() + width();
                list.addLine(x, whole.y(), x, whole.y() + whole.height(), line, 2f);
                if (count > 2) {
                    float y = whole.y() + height();
                    list.addLine(whole.x(), y, whole.x() + whole.width(), y, line, 2f);
                }
                list.addRect(left(active) + 1f, top(active) + 1f, left(active) + width() - 1f,
                        top(active) + height() - 1f, ImGui.getColorU32(0.95f, 0.65f, 0.2f, 0.8f));
            }
            if (cameraDrawn) {
                Texture t = cameraView.texture();
                float x = whole.x() + whole.width() - t.getWidth() - 10f;
                float y = whole.y() + whole.height() - t.getHeight() - 10f;
                list.addImage(t.getTextureObjectHandle(), x, y, x + t.getWidth(), y + t.getHeight());
                list.addRect(x - 1f, y - 1f, x + t.getWidth() + 1f, y + t.getHeight() + 1f,
                        ImGui.getColorU32(1f, 1f, 1f, 0.7f));
                list.addText(x + 6f, y + 4f, ImGui.getColorU32(1f, 1f, 1f, 1f), "Selected camera");
            }
            whole.endHandles();
        }
        if (chips && count > 1) {
            for (int i = 0; i < count; i++) {
                chip(i);
            }
        }
    }

    /** A part's name, which opens its direction and look. */
    private void chip(int i) {
        // The bar with the steps is in the middle of the upper edge, where the second part begins.
        float down = i == 1 ? whole.toolbarOffset() + ImGui.getFrameHeight() * 1.9f : 6f;
        ImGui.setNextWindowPos(left(i) + 6f, top(i) + down, ImGuiCond.Always);
        ImGui.setNextWindowBgAlpha(0.6f);
        if (ImGui.begin("##part" + i, ImGuiWindowFlags.AlwaysAutoResize | ImGuiWindowFlags.NoMove
                | ImGuiWindowFlags.NoTitleBar | ImGuiWindowFlags.NoDocking | ImGuiWindowFlags.NoSavedSettings
                | ImGuiWindowFlags.NoFocusOnAppearing)) {
            FlyCamera its = i == active ? fly : parts[i].fly;
            if (ImGui.smallButton(name(its) + ", " + name(parts[i].look))) {
                ImGui.openPopup("part");
            }
            if (ImGui.beginPopup("part")) {
                for (Direction d : Direction.values()) {
                    if (ImGui.menuItem(d.title)) {
                        its.along(d.yaw, d.pitch);
                        parts[i].gameView = 0f;
                    }
                }
                if (ImGui.menuItem("Perspective", "", !its.flat)) {
                    its.setFlat(!its.flat);
                }
                ImGui.separator();
                for (RenderLook look : RenderLook.values()) {
                    if (ImGui.menuItem(name(look), "", parts[i].look == look)) {
                        parts[i].look = look;
                    }
                }
                ImGui.endPopup();
            }
        }
        ImGui.end();
    }

    private enum Direction {
        FRONT("Front", 0f, 0f), BACK("Back", 180f, 0f), RIGHT("Right", -90f, 0f), LEFT("Left", 90f, 0f),
        TOP("Top", 0f, -90f), BOTTOM("Bottom", 0f, 90f);

        final String title;
        final float yaw;
        final float pitch;

        Direction(String title, float yaw, float pitch) {
            this.title = title;
            this.yaw = yaw;
            this.pitch = pitch;
        }
    }

    /** "Top" and so on while a flat view looks along an axis. */
    static String name(FlyCamera fly) {
        for (Direction d : Direction.values()) {
            if (fly.flat && Math.abs(fly.pitch - d.pitch) < 0.01f
                    && Math.abs((fly.yaw - d.yaw + 540f) % 360f - 180f) < 0.01f) {
                return d.title;
            }
        }
        return fly.flat ? "Flat" : "Perspective";
    }

    static String name(RenderLook look) {
        String s = look.name().toLowerCase(Locale.ROOT);
        return s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1);
    }

    // ---- The active part, for all that works with the pointer ----

    /** Where the active part is. The pointer is taken while it is on another one. */
    final ViewArea area = new ViewArea() {
        @Override
        public float x() {
            return left(active);
        }

        @Override
        public float y() {
            return top(active);
        }

        @Override
        public float width() {
            return SceneViews.this.width();
        }

        @Override
        public float height() {
            return SceneViews.this.height();
        }

        @Override
        public float toolbarOffset() {
            return whole.toolbarOffset();
        }

        @Override
        public boolean pointerTaken() {
            return whole.pointerTaken()
                    || count > 1 && partAt(ImGui.getMousePosX(), ImGui.getMousePosY()) != active;
        }

        @Override
        public ImDrawList drawList() {
            return whole.drawList();
        }

        @Override
        public void beginHandles() {
            whole.beginHandles();
            whole.drawList().pushClipRect(x(), y(), x() + width(), y() + height(), true);
        }

        @Override
        public void endHandles() {
            whole.drawList().popClipRect();
            whole.endHandles();
        }
    };
}
