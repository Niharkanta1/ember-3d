package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.devtools.internal.Tones;
import dev.ember3d.land.Land;
import dev.ember3d.land.LandBaker;
import dev.ember3d.land.LandFar;
import imgui.ImDrawList;
import imgui.ImGui;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImString;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

/** The window <i>Land</i> with all pieces from above, and the questions for a new land (F3-184). */
final class LandPanel {

    private static final String WINDOW = "Land###editorLand";
    private static final String NEW = "New land###newLand";
    private static final int[] SIZES = {64, 128, 256};
    private static final int SQUARES = 64;   // at most drawn along a side
    private static final int OPEN = abgr(1f, 0.8f, 0.2f, 1f);
    private static final int GROUND = abgr(0.4f, 0.8f, 1f, 0.9f);
    private static final int LINE = abgr(0f, 0f, 0f, 0.45f);
    private static final int EMPTY = abgr(0.12f, 0.12f, 0.14f, 1f);
    private static final int PLAIN = abgr(0.33f, 0.42f, 0.3f, 1f);
    private static final int UNSAVED = abgr(1f, 0.55f, 0.15f, 1f);
    private static final int OLD = abgr(1f, 0.3f, 0.3f, 1f);

    /** What the editor does for it. */
    enum Work { BAKE, CHECK, MEND, MAKE, GIVE }

    /** The editor. */
    interface Host {
        void openMap(String id);

        void openGround(Lands.Place at);

        /** Whether any piece, or the ground, has changes that are not saved. */
        boolean isUnsaved(Land land);

        boolean isUnsaved(String map);

        /** Why nothing can be written, or null. */
        String cannotSave();

        void run(Work work, Lands.Place at);

        /** The choice whether neighbours are seen has changed. */
        void neighbours();

        String nameProblem(String name);

        List<String> environments();

        void create(LandFiles.New made);

        void choosePicture(Consumer<Path> then);
    }

    private final Assets assets;
    private boolean neighbours = true;
    private String message;
    private List<String> found;
    private int chosenX = -1;
    private int chosenZ = -1;

    // The far view, and which pieces are not as it says; one piece is looked at in a frame.
    private String of;
    private int generation = -1;
    private LandFar far;
    private boolean[] old = {};
    private int looked;

    private boolean ask;
    private final ImString name = new ImString(64);
    private final int[] count = {4, 4};
    private int size = 1;
    private float spacing = 1f;
    private final float[] heights = {-40f, 160f, 0f, 6f};
    private final float[] value = new float[1];
    private String environment;
    private HeightPicture picture;
    private String pictureName;

    LandPanel(Assets assets) {
        this.assets = assets;
    }

    void askForNew() {
        ask = true;
    }

    boolean showsNeighbours() {
        return neighbours;
    }

    void say(String text) {
        message = text;
    }

    /** What the check found; null when that is no longer known. */
    void found(List<String> problems) {
        found = problems;
        message = null;
    }

    /** Whether a piece's heights are other than the far view says. */
    boolean isOld(Land land, int x, int z) {
        int i = z * land.across() + x;
        return far == null || i < old.length && old[i];
    }

    /** Whether the whole far view has been compared with the pieces. */
    boolean isLooked(Land land) {
        return land.asset().equals(of) && looked >= land.across() * land.down();
    }

    /**
     * Compares the far view with one more piece.
     */
    void follow(Land land) {
        if (!land.asset().equals(of) || generation != assets.generation()) {
            if (!land.asset().equals(of)) {
                chosenX = -1;
                message = null;
                found = null;
            }
            of = land.asset();
            generation = assets.generation();
            looked = 0;
            old = new boolean[land.across() * land.down()];
            String id = assets.get(of, JsonValue.class).getString("far", null);
            far = null;
            if (id != null && assets.isLoaded(id)) {
                try {
                    far = LandFar.read(assets.get(id, byte[].class));
                    far = far.fits(land) ? far : null;
                } catch (IllegalArgumentException e) {
                    message = "The far view cannot be read, bake it: " + e.getMessage();
                }
            }
        }
        if (looked < old.length) {
            int x = looked % land.across();
            int z = looked / land.across();
            String map = land.map(x, z);
            try {
                old[looked] = far != null && (map == null ? far.isThere(x, z)
                        : assets.isLoaded(map) && !far.isLike(x, z, LandBaker.terrain(assets, map)));
            } catch (IllegalArgumentException e) {
                old[looked] = true;   // the check says what is wrong with it
            }
            looked++;
        }
    }

    /**
     * Draws it.
     *
     * @param place of the open map, or of the map the open ground is shown in; null for no window
     * @param open the open ground, or null
     */
    void draw(Lands.Place place, LandDocument open, Host host) {
        newLand(host);
        if (place == null) {
            return;
        }
        follow(place.land());
        ImGui.setNextWindowPos(380f, 390f, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSize(300f, 420f, ImGuiCond.FirstUseEver);
        if (ImGui.begin(WINDOW)) {
            Land land = place.land();
            ImGui.textDisabled(land.asset() + ", " + land.across() + " x " + land.down() + " pieces of "
                    + Math.round(land.pieceSize()) + " m");
            overview(place, open, host);
            buttons(place, open, host);
            if (message != null) {
                ImGui.textWrapped(message);
            }
            if (found != null) {
                ImGui.textWrapped(found.isEmpty() ? "Nothing is wrong with it." : found.size() + " problem"
                        + (found.size() == 1 ? "" : "s") + ":");
                for (String each : found) {
                    Tones.WARNING.push();
                    ImGui.textWrapped(each);
                    ImGui.popStyleColor();
                }
            }
        }
        ImGui.end();
    }

    private void overview(Lands.Place place, LandDocument open, Host host) {
        Land land = place.land();
        float side = Math.max(4f, Math.min(ImGui.getContentRegionAvailX() / land.across(), 480f / land.down()));
        float left = ImGui.getCursorScreenPosX();
        float top = ImGui.getCursorScreenPosY();
        ImGui.invisibleButton("##land", side * land.across(), side * land.down());
        boolean over = ImGui.isItemHovered();
        ImDrawList list = ImGui.getWindowDrawList();
        int per = Math.max(1, Math.min(8, SQUARES / Math.max(land.across(), land.down())));
        Color color = new Color();
        for (int z = 0; z < land.down(); z++) {
            for (int x = 0; x < land.across(); x++) {
                float x0 = left + x * side;
                float z0 = top + z * side;
                String map = land.map(x, z);
                if (map == null || far == null || !far.isThere(x, z)) {
                    list.addRectFilled(x0, z0, x0 + side, z0 + side, map == null ? EMPTY : PLAIN);
                } else {
                    float part = side / per;
                    for (int i = 0; i < per * per; i++) {
                        far.colorAt(x, z, (i % per + 0.5f) / per, (i / per + 0.5f) / per, color);
                        float px = x0 + i % per * part;
                        float pz = z0 + i / per * part;
                        list.addRectFilled(px, pz, px + part, pz + part,
                                abgr(color.r, color.g, color.b, 1f));
                    }
                }
                list.addRect(x0, z0, x0 + side, z0 + side, LINE);
                if (map != null && isOld(land, x, z)) {
                    list.addTriangleFilled(x0 + side, z0, x0 + side, z0 + side * 0.3f, x0 + side * 0.7f, z0, OLD);
                }
                if (map != null && host.isUnsaved(map) || open != null && open.isChanged(x, z)) {
                    list.addCircleFilled(x0 + side * 0.2f, z0 + side * 0.2f, Math.max(2f, side * 0.1f), UNSAVED);
                }
                if (open != null && open.isOpen(x, z)) {
                    list.addRect(x0 + 1f, z0 + 1f, x0 + side - 1f, z0 + side - 1f, GROUND);
                }
            }
        }
        frame(list, left, top, side, place.x(), place.z(), OPEN);
        if (chosenX >= 0) {
            frame(list, left, top, side, chosenX, chosenZ, -1);
        }
        if (!over) {
            return;
        }
        int x = Math.min(land.across() - 1, (int) ((ImGui.getMousePosX() - left) / side));
        int z = Math.min(land.down() - 1, (int) ((ImGui.getMousePosY() - top) / side));
        String map = land.map(x, z);
        ImGui.setTooltip(map == null ? "Empty (" + x + ", " + z + ")" : map + (isOld(land, x, z)
                ? "\nRed corner: the far view is older than its ground" : "") + "\nDouble click opens it");
        if (ImGui.isMouseClicked(0)) {
            chosenX = x;
            chosenZ = z;
        }
        if (ImGui.isMouseDoubleClicked(0) && map != null) {
            if (open != null) {
                host.openGround(new Lands.Place(land, x, z));
            } else {
                host.openMap(map);
            }
        }
    }

    /** A colour for a draw list, also before the user interface has begun. */
    private static int abgr(float r, float g, float b, float a) {
        return Math.round(a * 255f) << 24 | Math.round(b * 255f) << 16 | Math.round(g * 255f) << 8
                | Math.round(r * 255f);
    }

    private static void frame(ImDrawList list, float left, float top, float side, int x, int z, int color) {
        list.addRect(left + x * side, top + z * side, left + (x + 1) * side, top + (z + 1) * side, color, 0f, 0, 2.5f);
    }

    private void buttons(Lands.Place place, LandDocument open, Host host) {
        Land land = place.land();
        Lands.Place at = chosenX >= 0 && chosenX < land.across() && chosenZ < land.down()
                ? new Lands.Place(land, chosenX, chosenZ) : place;
        String wrong = host.cannotSave() != null ? host.cannotSave() : host.isUnsaved(land)
                ? "Save all pieces first: this works with the files" : null;
        if (at.map() == null) {
            button("Make a piece here", "Its edges fit its neighbours", wrong, () -> host.run(Work.MAKE, at));
        } else {
            button("Ground here", "The ground of this piece and those round it, to shape over their edges.\n"
                    + "Tab goes there from a piece and back", null, () -> host.openGround(at));
            ImGui.sameLine();
            button("Open map", "Its objects", null, () -> host.openMap(at.map()));
        }
        button("Bake far view", "What is seen of pieces that are not loaded; a red corner says that it is old", wrong,
                () -> host.run(Work.BAKE, at));
        ImGui.sameLine();
        button("Check", "Edges that do not meet, pieces that do not fit, objects outside of theirs", null,
                () -> host.run(Work.CHECK, at));
        if (found != null && found.stream().anyMatch(p -> p.contains(" do not meet"))) {
            button("Mend edges", "Edges that do not meet go to the middle between them. No undo", wrong,
                    () -> host.run(Work.MEND, at));
        }
        if (open == null) {
            if (ImGui.checkbox("Show neighbours", neighbours)) {
                neighbours = !neighbours;
                host.neighbours();
            }
            button("Give objects to neighbours", "Objects of this map that stand in another piece go into its map.\n"
                    + "Both maps are saved", wrong, () -> ImGui.openPopup("give"));
            if (ImGui.beginPopup("give")) {
                ImGui.text("This writes the maps of the neighbours at once, and saves this one.");
                if (ImGui.button("Give them")) {
                    host.run(Work.GIVE, place);
                    ImGui.closeCurrentPopup();
                }
                ImGui.endPopup();
            }
        }
    }

    private static void button(String label, String tip, String wrong, Runnable then) {
        ImGui.beginDisabled(wrong != null);
        if (ImGui.button(label)) {
            then.run();
        }
        ImGui.endDisabled();
        if (ImGui.isItemHovered(imgui.flag.ImGuiHoveredFlags.AllowWhenDisabled)) {
            ImGui.setTooltip(wrong != null ? wrong : tip);
        }
    }

    // ---- A new one ----

    private void newLand(Host host) {
        if (ask) {
            ask = false;
            name.set("");
            picture = null;
            pictureName = null;
            message = null;
            ImGui.openPopup(NEW);
        }
        if (!ImGui.beginPopupModal(NEW, ImGuiWindowFlags.AlwaysAutoResize)) {
            return;
        }
        ImGui.setNextItemWidth(240f);
        ImGui.inputTextWithHint("##name", "name", name);
        ImGui.setNextItemWidth(160f);
        ImGui.dragInt2("pieces across and down", count, 0.1f, 1, Land.MOST);
        ImGui.setNextItemWidth(160f);
        if (ImGui.beginCombo("piece", SIZES[size] + " m")) {
            for (int i = 0; i < SIZES.length; i++) {
                if (ImGui.selectable(SIZES[i] + " m", i == size)) {
                    size = i;
                }
            }
            ImGui.endCombo();
        }
        ImGui.setItemTooltip("Smaller pieces load sooner, larger ones are fewer files; "
                + "128 m is a good size for walking");
        ImGui.setNextItemWidth(160f);
        if (ImGui.beginCombo("between heights", spacing + " m")) {
            for (float each : new float[] {0.5f, 1f, 2f}) {
                if (ImGui.selectable(each + " m", each == spacing)) {
                    spacing = each;
                }
            }
            ImGui.endCombo();
        }
        String[] names = {"lowest height, m", "highest height, m", "begins at, m", "hills of, m"};
        for (int i = 0; i < names.length; i++) {
            ImGui.beginDisabled(i > 1 && picture != null);
            value[0] = heights[i];
            ImGui.setNextItemWidth(160f);
            if (ImGui.dragFloat(names[i], value, 0.5f, i < 3 ? -2000f : 0f, 2000f, "%.1f")) {
                heights[i] = value[0];
            }
            ImGui.endDisabled();
        }
        if (ImGui.button("Height picture...")) {
            host.choosePicture(this::picture);
        }
        ImGui.setItemTooltip("A greyscale PNG or 16-bit RAW over the whole land: black is the lowest height, white the "
                + "highest");
        if (picture != null) {
            ImGui.sameLine();
            ImGui.text(pictureName);
            ImGui.sameLine();
            if (ImGui.smallButton("Without")) {
                picture = null;
            }
        }
        environment(host);
        LandFiles.New made = made();
        String wrong = made.name().isEmpty() ? "A name is needed" : host.nameProblem(made.name());
        wrong = wrong != null ? wrong : made.problem();
        ImGui.textDisabled(wrong != null ? wrong : made.id() + ": " + made.across() * made.metres() + " x "
                + made.down() * made.metres() + " m, " + made.across() * made.down() + " maps");
        if (message != null) {
            ImGui.textWrapped(message);
        }
        ImGui.beginDisabled(wrong != null);
        if (ImGui.button("Create")) {
            host.create(made);
            ImGui.closeCurrentPopup();
        }
        ImGui.endDisabled();
        ImGui.sameLine();
        if (ImGui.button("Cancel")) {
            ImGui.closeCurrentPopup();
        }
        ImGui.endPopup();
    }

    private void environment(Host host) {
        ImGui.setNextItemWidth(240f);
        if (ImGui.beginCombo("environment", environment == null ? "none" : environment)) {
            if (ImGui.selectable("none", environment == null)) {
                environment = null;
            }
            for (String each : host.environments()) {
                if (ImGui.selectable(each, each.equals(environment))) {
                    environment = each;
                }
            }
            ImGui.endCombo();
        }
    }

    private LandFiles.New made() {
        return new LandFiles.New(name.get().trim(), count[0], count[1], SIZES[size], spacing, heights[0], heights[1],
                heights[2], heights[3], picture, environment);
    }

    private void picture(Path file) {
        try {
            pictureName = file.getFileName().toString();
            picture = HeightPicture.read(pictureName, Files.readAllBytes(file));
        } catch (IOException e) {
            picture = null;
            message = "The picture cannot be read: " + e.getMessage();
        }
    }
}
