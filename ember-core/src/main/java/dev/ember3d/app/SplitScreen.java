package dev.ember3d.app;

import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.viewport.Viewport;
import dev.ember3d.audio.Audio;
import dev.ember3d.camera.SeatCameras;
import dev.ember3d.core.PublicApi;
import dev.ember3d.input.InputDevice;
import dev.ember3d.input.PlayerInputs;
import dev.ember3d.render.RenderView;
import dev.ember3d.render.RenderViews;
import dev.ember3d.render.SeeThroughWindow;
import dev.ember3d.ui.Insets;
import dev.ember3d.ui.Ui;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * A part of the window for each seat that is taken (F3-181), with its camera, HUD, see-through window and ears. It
 * follows {@code context.playerInputs()}: who comes gets a part, who leaves gives it to the others, and one person has
 * the whole window. A scene makes it, calls {@link #update} in every frame and disposes it.
 *
 * <pre>{@code
 * SplitScreen split = new SplitScreen(context(), ui());
 * world().addSystem(new TopDownCameraSystem(world(), split, context().time()));   // reads TopDownCamera.seat
 * split.ui(1).top().left().add(healthBar);
 * split.setFocus(1, hero.x, hero.y + 1.2f, hero.z);   // every frame: the see-through window
 * }</pre>
 *
 * <p>{@link #setSplit}{@code (false)} shows one picture by the renderer's camera, for a {@code GroupCamera}; HUDs stay
 * where they are, and the one see-through window opens round everybody.
 *
 * <p><b>Each part draws the world again.</b> The sun's shadows are made for the first part: far away from it the others
 * have none. Seat 0 always has the renderer's own camera, and the others show its effects.
 */
@PublicApi
public final class SplitScreen implements SeatCameras, Disposable {

    private final RenderViews views;
    private final PlayerInputs seats;
    private final Audio audio;
    private final Ui ui;
    /** Told whose rays the pointer has. */
    private final Consumer<RenderView> pointer;
    private final PerspectiveCamera[] cameras = new PerspectiveCamera[PlayerInputs.MOST];
    /** The added views of seats 1 to 3 while they have a part, and the main one for seat 0. */
    private final RenderView[] parts = new RenderView[PlayerInputs.MOST];
    private final Table[] huds = new Table[PlayerInputs.MOST];
    private final Rectangle[] places = new Rectangle[PlayerInputs.MOST];
    private final Vector3[] foci = new Vector3[PlayerInputs.MOST];
    private final boolean[] focused = new boolean[PlayerInputs.MOST];
    private final Rectangle screen = new Rectangle();
    private SplitLayout layout = SplitLayout.SIDE_BY_SIDE;
    private boolean split = true;
    private int people = -1;
    private float uiScale;
    /** What is on the screen: a bit for each seat, and others for the rest; -1 for nothing yet. */
    private int shown = -1;
    private boolean disposed;

    /** @param ui the scene's; null for none, without {@link #ui(int)} */
    public SplitScreen(EngineContext context, Ui ui) {
        this(context.renderer().views(), context.playerInputs(), context.audio(), ui, context::setPointerView);
    }

    SplitScreen(RenderViews views, PlayerInputs seats, Audio audio, Ui ui, Consumer<RenderView> pointer) {
        this.views = Objects.requireNonNull(views, "views");
        this.seats = Objects.requireNonNull(seats, "seats");
        this.audio = Objects.requireNonNull(audio, "audio");
        this.ui = ui;
        this.pointer = pointer;
        PerspectiveCamera main = views.main().camera();
        for (int i = 0; i < cameras.length; i++) {
            places[i] = new Rectangle(0f, 0f, 1f, 1f);
            foci[i] = new Vector3();
            if (i == 0) {
                cameras[i] = main;
                continue;
            }
            cameras[i] = new PerspectiveCamera(main.fieldOfView, main.viewportWidth, main.viewportHeight);
            cameras[i].near = main.near;
            cameras[i].far = main.far;
            cameras[i].position.set(main.position);
            cameras[i].direction.set(main.direction);
            cameras[i].up.set(main.up);
        }
        update();
    }

    /** For two people; side by side at start. */
    public SplitScreen setLayout(SplitLayout layout) {
        this.layout = Objects.requireNonNull(layout, "layout");
        return this;
    }

    public SplitLayout layout() {
        return layout;
    }

    /** False: one picture for all, by the renderer's camera. True at start. */
    public SplitScreen setSplit(boolean split) {
        this.split = split;
        return this;
    }

    /** Whether the window is to be split; with one person there is nothing to see of it. */
    public boolean isSplit() {
        return split;
    }

    /**
     * So many parts, for seats 0 and up, whoever sits there: for figures that a script plays. A negative number, the
     * start value, follows the seats.
     */
    public SplitScreen setPeople(int count) {
        if (count > PlayerInputs.MOST) {
            throw new IllegalArgumentException("There are " + PlayerInputs.MOST + " seats, not " + count);
        }
        people = count;
        return this;
    }

    private boolean isShown(int seat) {
        return people < 0 ? seats.isTaken(seat) : seat < people;
    }

    /** Size of the HUDs in their parts, 1 as the scene's UI; 0, the start value, makes them smaller with their part. */
    public SplitScreen setUiScale(float scale) {
        if (!(scale >= 0f)) {
            throw new IllegalArgumentException("The HUDs' size must not be below 0 (was " + scale + ")");
        }
        uiScale = scale;
        return this;
    }

    /** The camera of a seat's part, always the same one; that of seat 0 is the renderer's. */
    @Override
    public PerspectiveCamera camera(int seat) {
        return cameras[check(seat)];
    }

    /** The seat's view, or null while it has no part of its own. */
    public RenderView view(int seat) {
        return parts[check(seat)];
    }

    /** The seat's part of the window in shares of it, y up; the whole of it for a free seat. */
    public Rectangle getPart(int seat, Rectangle out) {
        return out.set(places[check(seat)]);
    }

    /**
     * A table over the seat's part, in the scene's UI and in its units: smaller parts have fewer of them. It is not
     * shown while the seat is free. In a picture for all it lies where the part would be.
     *
     * @throws IllegalStateException when this was made without a UI
     */
    public Table ui(int seat) {
        check(seat);
        if (ui == null) {
            throw new IllegalStateException("This SplitScreen was made without a Ui");
        }
        if (huds[seat] == null) {
            Table table = new Table();
            table.setTransform(true);
            table.setTouchable(Touchable.childrenOnly);
            huds[seat] = table;
            ui.stage().addActor(table);
            placeHud(seat);
        }
        return huds[seat];
    }

    /**
     * The point that the see-through window keeps in sight for a seat; every frame. How it looks and whether it is on
     * is as {@code renderer.seeThrough()} has it.
     */
    public void setFocus(int seat, float x, float y, float z) {
        foci[check(seat)].set(x, y, z);
        focused[seat] = true;
    }

    /** Divides the window anew if somebody came or left, or it has another size; every frame, before the cameras. */
    public void update() {
        if (disposed) {
            throw new IllegalStateException("This SplitScreen is disposed");
        }
        int taken = 0;
        int pointing = -1;
        for (int i = 0; i < PlayerInputs.MOST; i++) {
            if (isShown(i)) {
                taken |= 1 << i;
                pointing = seats.isTaken(i) && seats.device(i) != InputDevice.GAMEPAD ? i : pointing;
            } else {
                focused[i] = false;
            }
        }
        int now = taken | layout.ordinal() << 4 | (split ? 1 << 5 : 0) | pointing + 1 << 6;
        if (now != shown) {
            shown = now;
            divide(taken);
            pointer.accept(pointing > 0 ? parts[pointing] : null);
        }
        for (int i = 0; i < huds.length; i++) {
            if (huds[i] != null) {
                placeHud(i);
            }
        }
        open(taken);
    }

    private void divide(int taken) {
        int count = Integer.bitCount(taken);
        int next = 0;
        for (int i = 0; i < PlayerInputs.MOST; i++) {
            if ((taken & 1 << i) != 0) {
                place(next++, count, places[i]);
            } else {
                places[i].set(0f, 0f, 1f, 1f);
            }
        }
        RenderView main = views.main();
        boolean own = split && taken != 0;
        main.setEnabled(!own || (taken & 1) != 0);
        Rectangle first = own ? places[0] : screen.set(0f, 0f, 1f, 1f);
        main.setScreen(first.x, first.y, first.width, first.height);
        parts[0] = own && (taken & 1) != 0 ? main : null;
        for (int i = 1; i < PlayerInputs.MOST; i++) {
            if (!own || (taken & 1 << i) == 0) {
                if (parts[i] != null) {
                    parts[i].remove();
                    parts[i] = null;
                }
                continue;
            }
            if (parts[i] == null) {
                parts[i] = views.add(cameras[i]).sharePostEffects(true);
            }
            parts[i].setScreen(places[i].x, places[i].y, places[i].width, places[i].height);
        }
        if (!own) {
            audio.listenFromCamera();
            return;
        }
        Camera[] ears = new Camera[count];
        for (int i = 0, k = 0; i < PlayerInputs.MOST; i++) {
            if (parts[i] != null) {
                ears[k++] = cameras[i];
            }
        }
        audio.listenFrom(ears);
    }

    /** The part of the {@code index}-th of {@code count} people, from the upper left. */
    private void place(int index, int count, Rectangle out) {
        if (count <= 1) {
            out.set(0f, 0f, 1f, 1f);
        } else if (count == 2 && layout == SplitLayout.SIDE_BY_SIDE) {
            out.set(0.5f * index, 0f, 0.5f, 1f);
        } else if (count == 2) {
            out.set(0f, 0.5f - 0.5f * index, 1f, 0.5f);
        } else {
            out.set(0.5f * (index % 2), 0.5f - 0.5f * (index / 2), 0.5f, 0.5f);
        }
    }

    /** From shares of the window to the UI's units. The notches at the window's edges are kept free. */
    private void placeHud(int seat) {
        Table table = huds[seat];
        table.setVisible(isShown(seat));
        Rectangle p = places[seat];
        Viewport viewport = ui.stage().getViewport();
        float width = viewport.getWorldWidth();
        float height = viewport.getWorldHeight();
        float scale = uiScale > 0f ? uiScale : (float) Math.sqrt(p.width * p.height);
        Insets safe = ui.safeInsets();
        float left = Math.max(p.x * width, safe.left());
        float bottom = Math.max(p.y * height, safe.bottom());
        float right = Math.min((p.x + p.width) * width, width - safe.right());
        float top = Math.min((p.y + p.height) * height, height - safe.top());
        table.setScale(scale);
        table.setBounds(left, bottom, Math.max(0f, right - left) / scale, Math.max(0f, top - bottom) / scale);
    }

    private void open(int taken) {
        SeeThroughWindow main = views.main().seeThrough();
        if (parts[0] == null && (taken == 0 || !split)) {   // one picture
            int count = 0;
            for (int i = 0; i < PlayerInputs.MOST; i++) {
                if (focused[i]) {
                    main.setFocus(count++, foci[i].x, foci[i].y, foci[i].z);
                }
            }
            if (count > 0) {
                main.setFocusCount(count);
            }
            return;
        }
        for (int i = 0; i < PlayerInputs.MOST; i++) {
            if (parts[i] == null) {
                continue;
            }
            SeeThroughWindow w = parts[i].seeThrough();
            if (w != main) {
                w.setEnabled(main.isEnabled()).setRadius(main.radius()).setMask(main.mask()).setStyle(main.style());
            }
            if (focused[i]) {
                w.setFocus(foci[i].x, foci[i].y, foci[i].z);
            } else {
                w.setFocusCount(0);
            }
        }
    }

    private static int check(int seat) {
        if (seat < 0 || seat >= PlayerInputs.MOST) {
            throw new IllegalArgumentException("Seats are 0 to " + (PlayerInputs.MOST - 1) + ", not " + seat);
        }
        return seat;
    }

    /** Gives the whole window back to the main view. */
    @Override
    public void dispose() {
        if (disposed) {
            return;
        }
        disposed = true;
        for (int i = 1; i < parts.length; i++) {
            if (parts[i] != null) {
                parts[i].remove();
            }
        }
        for (Table hud : huds) {
            if (hud != null) {
                hud.remove();
            }
        }
        views.main().setEnabled(true).setScreen(0f, 0f, 1f, 1f);
        audio.listenFromCamera();
        pointer.accept(null);
    }
}
