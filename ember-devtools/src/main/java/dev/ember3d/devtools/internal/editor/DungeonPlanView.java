package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.Input;
import dev.ember3d.kit.procgen.DungeonCheck;
import dev.ember3d.kit.procgen.DungeonLayout;
import dev.ember3d.scene3d.RoomGrid;
import imgui.ImDrawList;
import imgui.ImGui;
import imgui.flag.ImGuiButtonFlags;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiWindowFlags;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** The plan of the open dungeon (F3-112): one storey from above with -Z at the top, and the tools that draw in it. */
final class DungeonPlanView {

    static final String WINDOW = "Plan###editorPlan";

    /** What the left mouse button does. */
    enum Tool {
        SELECT("Select", "Click a room or stairs; drag a room to move it. X removes it, P pins a room"),
        ROOM("Room", "Drag a rectangle for a room. With a room made by hand chosen: click, R turns it"),
        CELLS("Cells", "Drag from a room to add cells to it; with Ctrl the cells under the box are taken"),
        CORRIDOR("Corridor", "Drag from a room or stairs to another"),
        DOOR("Door", "Click a wall: a door comes or goes"),
        STAIRS("Stairs", "Click where stairs begin; they rise to the storey above. R turns them");

        final String title;
        final String help;

        Tool(String title, String help) {
            this.title = title;
            this.help = help;
        }
    }

    private static final int[] ROLES = {0x5B8DB8, 0xB85B5B, 0x8A6BB8, 0xB8935B, 0x4FA58E, 0xA8A24C, 0xB86B9C, 0x6B78B8};
    private static final int PLAIN = 0x6E7683;
    private static final int CORRIDOR = 0x474C55;
    private static final int STAIRS = 0x9A8F7A;
    private static final float LEAST_ZOOM = 2f;
    private static final float MOST_ZOOM = 60f;

    private final DungeonEditor editor;
    private float zoom;   // pixels a cell; 0 until all of it was shown
    private float panX;
    private float panZ;
    private float left;
    private float top;
    private float width;
    private float height;
    private boolean dragging;
    private float fromX;
    private float fromZ;
    private int panning = -1;
    private int wait = 2;   // frames, so that the editor can give the window its place before it is there

    DungeonPlanView(DungeonEditor editor) {
        this.editor = editor;
    }

    void showAll() {
        zoom = 0f;
    }

    /** Where a place counted in cells is in the window. */
    float[] at(float x, float z) {
        return new float[] {left + panX + x * zoom, top + panZ + z * zoom};
    }

    void draw() {
        if (wait > 0) {
            wait--;
            return;
        }
        ImGui.setNextWindowPos(400f, 120f, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSize(520f, 520f, ImGuiCond.FirstUseEver);
        if (ImGui.begin(WINDOW, ImGuiWindowFlags.NoScrollbar | ImGuiWindowFlags.NoScrollWithMouse)) {
            bar();
            float w = ImGui.getContentRegionAvailX();
            float h = ImGui.getContentRegionAvailY() - ImGui.getTextLineHeightWithSpacing();
            if (w > 20f && h > 20f) {
                canvas(w, h);
                ImGui.textDisabled(status());
            }
        }
        ImGui.end();
    }

    private void bar() {
        for (Tool each : Tool.values()) {
            boolean on = each == editor.tool;
            if (on) {
                ImGui.pushStyleColor(ImGuiCol.Button, ImGui.getColorU32(ImGuiCol.ButtonActive));
            }
            if (ImGui.button(each.title)) {
                editor.tool = each;
            }
            if (on) {
                ImGui.popStyleColor();
            }
            ImGui.setItemTooltip(each.help + "\nKey " + (each.ordinal() + 1));
            fit(70f);
        }
        DungeonLayout layout = editor.layout();
        int storeys = layout == null ? 1 : layout.storeys();
        ImGui.beginDisabled(editor.storey <= 0);
        if (ImGui.button("-##storey")) {
            editor.storey--;
        }
        ImGui.endDisabled();
        ImGui.sameLine(0f, 4f);
        ImGui.text("storey " + editor.storey);
        ImGui.sameLine(0f, 4f);
        ImGui.beginDisabled(editor.storey >= storeys - 1);
        if (ImGui.button("+##storey")) {
            editor.storey++;
        }
        ImGui.endDisabled();
        fit(70f);
        if (ImGui.button("Show all")) {
            showAll();
        }
        List<String> modules = editor.modules();
        if (editor.tool == Tool.ROOM && !modules.isEmpty()) {
            ImGui.setNextItemWidth(160f);
            if (ImGui.beginCombo("##module", editor.module == null ? "a drawn room" : editor.module)) {
                if (ImGui.selectable("a drawn room", editor.module == null)) {
                    editor.module = null;
                }
                for (String each : modules) {
                    if (ImGui.selectable(each, each.equals(editor.module))) {
                        editor.module = each;
                    }
                }
                ImGui.endCombo();
            }
        }
    }

    /** Goes on in the same line if as much is free there. */
    private static void fit(float needed) {
        if (ImGui.getItemRectMaxX() + needed < ImGui.getWindowPosX() + ImGui.getWindowSizeX()) {
            ImGui.sameLine(0f, 4f);
        }
    }

    private String status() {
        float x = cellX();
        float z = cellZ();
        DungeonLayout layout = editor.layout();
        if (layout == null || !ImGui.isWindowHovered() || !inside(layout, x, z)) {
            return editor.tool.help.lines().findFirst().orElse("");
        }
        int room = layout.roomAt((int) x, (int) z, editor.storey);
        return "cell " + (int) x + ", " + (int) z + (room < 0 ? "" : "   " + editor.title(layout.room(room)))
                + (dragging && editor.tool == Tool.ROOM ? "   " + (Math.abs((int) x - (int) fromX) + 1) + " x "
                + (Math.abs((int) z - (int) fromZ) + 1) : "");
    }

    private static boolean inside(DungeonLayout layout, float x, float z) {
        return x >= 0f && z >= 0f && x < layout.width() && z < layout.depth();
    }

    private float cellX() {
        return (ImGui.getMousePosX() - left - panX) / zoom;
    }

    private float cellZ() {
        return (ImGui.getMousePosY() - top - panZ) / zoom;
    }

    private void canvas(float w, float h) {
        left = ImGui.getCursorScreenPosX();
        top = ImGui.getCursorScreenPosY();
        DungeonLayout layout = editor.layout();
        if (layout == null) {
            ImGui.textWrapped("The rules must be right first; the Dungeon panel says what is wrong.");
            return;
        }
        if (zoom == 0f || width != w || height != h) {
            boolean all = zoom == 0f;
            if (all) {
                zoom = Math.max(LEAST_ZOOM, Math.min(MOST_ZOOM, Math.min((w - 16f) / layout.width(),
                        (h - 16f) / layout.depth())));
                panX = (w - layout.width() * zoom) / 2f;
                panZ = (h - layout.depth() * zoom) / 2f;
            } else {
                panX += (w - width) / 2f;
                panZ += (h - height) / 2f;
            }
            width = w;
            height = h;
        }
        ImGui.invisibleButton("canvas", w, h, ImGuiButtonFlags.MouseButtonLeft | ImGuiButtonFlags.MouseButtonRight
                | ImGuiButtonFlags.MouseButtonMiddle);
        boolean over = ImGui.isItemHovered();
        move(over);
        if (over) {
            keys(layout);
        }
        use(layout, over);
        layout = editor.layout();   // as it is after that
        ImDrawList out = ImGui.getWindowDrawList();
        out.pushClipRect(left, top, left + w, top + h, true);
        paint(out, layout, over);
        out.popClipRect();
    }

    private void move(boolean over) {
        float wheel = over ? ImGui.getIO().getMouseWheel() : 0f;
        if (wheel != 0f) {
            float x = cellX();
            float z = cellZ();
            zoom = Math.max(LEAST_ZOOM, Math.min(MOST_ZOOM, zoom * (float) Math.pow(1.15, wheel)));
            panX = ImGui.getMousePosX() - left - x * zoom;
            panZ = ImGui.getMousePosY() - top - z * zoom;
        }
        if (panning < 0 && over) {
            panning = ImGui.isMouseClicked(2) ? 2 : ImGui.isMouseClicked(1) ? 1 : -1;
        }
        if (panning >= 0) {
            if (!ImGui.isMouseDown(panning)) {
                panning = -1;
            } else {
                panX += ImGui.getIO().getMouseDeltaX();
                panZ += ImGui.getIO().getMouseDeltaY();
            }
        }
    }

    private void keys(DungeonLayout layout) {
        if (ImGui.getIO().getWantTextInput() || ImGui.getIO().getKeyCtrl()) {
            return;
        }
        for (Tool each : Tool.values()) {
            if (SceneTools.pressed(Input.Keys.NUM_1 + each.ordinal())) {
                editor.tool = each;
            }
        }
        if (SceneTools.pressed(Input.Keys.R)) {
            editor.turns = editor.turns + 1 & 3;
        }
        if (SceneTools.pressed(Input.Keys.X) || SceneTools.pressed(Input.Keys.FORWARD_DEL)) {
            editor.removeSelected();
        }
        if (SceneTools.pressed(Input.Keys.P) && editor.room >= 0) {
            editor.pin(editor.room);
        }
        if (SceneTools.pressed(Input.Keys.HOME)) {
            showAll();
        }
        if (SceneTools.pressed(Input.Keys.PAGE_UP)) {
            editor.storey = Math.min(layout.storeys() - 1, editor.storey + 1);
        }
        if (SceneTools.pressed(Input.Keys.PAGE_DOWN)) {
            editor.storey = Math.max(0, editor.storey - 1);
        }
        if (SceneTools.pressed(Input.Keys.ESCAPE)) {
            dragging = false;
        }
    }

    private void use(DungeonLayout layout, boolean over) {
        if (over && ImGui.isMouseClicked(0)) {
            dragging = true;
            fromX = cellX();
            fromZ = cellZ();
            editor.said = null;
        }
        if (dragging && !ImGui.isMouseDown(0)) {
            dragging = false;
            editor.act(editor.tool, fromX, fromZ, cellX(), cellZ(), ImGui.getIO().getKeyCtrl());
        }
    }

    // ---- The picture ----

    private static int color(int rgb, float light, float alpha) {
        return ImGui.getColorU32((rgb >> 16 & 255) / 255f * light, (rgb >> 8 & 255) / 255f * light,
                (rgb & 255) / 255f * light, alpha);
    }

    static int roleColor(DungeonLayout layout, String role) {
        for (int i = 0; i < layout.rules().roles().size(); i++) {
            if (layout.rules().roles().get(i).role().equals(role)) {
                return ROLES[i % ROLES.length];
            }
        }
        return PLAIN;
    }

    private void paint(ImDrawList out, DungeonLayout layout, boolean over) {
        float right = at(layout.width(), 0)[0];
        float low = at(0, layout.depth())[1];
        out.addRectFilled(left, top, left + width, top + height, color(0x1B1D21, 1f, 1f));
        out.addRectFilled(at(0, 0)[0], at(0, 0)[1], right, low, color(0x26292F, 1f, 1f));
        if (zoom >= 9f) {
            int line = color(0xFFFFFF, 1f, 0.05f);
            for (int x = 1; x < layout.width(); x++) {
                out.addLine(at(x, 0)[0], at(0, 0)[1], at(x, 0)[0], low, line);
            }
            for (int z = 1; z < layout.depth(); z++) {
                out.addLine(at(0, 0)[0], at(0, z)[1], right, at(0, z)[1], line);
            }
        }
        if (editor.storey > 0) {
            cells(out, layout, editor.storey - 1, true);
        }
        cells(out, layout, editor.storey, false);
        walls(out, layout);
        stairs(out, layout);
        way(out);
        things(out, layout);
        labels(out, layout);
        if (over || dragging) {
            preview(out, layout);
        }
    }

    /** The cells of a storey, those beside each other that are alike in one box. */
    private void cells(ImDrawList out, DungeonLayout layout, int storey, boolean below) {
        for (int z = 0; z < layout.depth(); z++) {
            int begin = 0;
            for (int x = 1; x <= layout.width(); x++) {
                int cell = layout.at(begin, z, storey);
                if (x < layout.width() && layout.at(x, z, storey) == cell) {
                    continue;
                }
                if (cell != DungeonLayout.NOTHING) {
                    int room = layout.roomAt(begin, z, storey);
                    int rgb = room >= 0 ? roleColor(layout, layout.room(room).role())
                            : cell == DungeonLayout.CORRIDOR ? CORRIDOR : STAIRS;
                    float light = room >= 0 && editor.room == room ? 1.25f : 1f;
                    out.addRectFilled(at(begin, 0)[0], at(0, z)[1], at(x, 0)[0], at(0, z + 1)[1],
                            color(rgb, Math.min(light, 1.25f), below ? 0.16f : 0.92f));
                }
                begin = x;
            }
        }
    }

    private void walls(ImDrawList out, DungeonLayout layout) {
        int wall = color(0xD8DCE3, 1f, 0.8f);
        int chosen = color(0xFFFFFF, 1f, 1f);
        int faint = color(0xD8DCE3, 1f, 0.25f);
        for (int z = 0; z < layout.depth(); z++) {
            for (int x = 0; x < layout.width(); x++) {
                int cell = layout.at(x, z, editor.storey);
                if (cell == DungeonLayout.NOTHING) {
                    continue;
                }
                int room = layout.roomAt(x, z, editor.storey);
                for (int side = 0; side < 4; side++) {
                    int nx = x + RoomGrid.stepX(side);
                    int nz = z + RoomGrid.stepZ(side);
                    boolean in = nx >= 0 && nz >= 0 && nx < layout.width() && nz < layout.depth();
                    if (in && layout.at(nx, nz, editor.storey) == cell) {
                        continue;
                    }
                    boolean its = room >= 0 && room == editor.room;
                    edge(out, x, z, side, its ? chosen : room >= 0 ? wall : faint, its ? 3f : room >= 0 ? 1.6f : 1f);
                }
            }
        }
        for (DungeonLayout.Door d : layout.doors()) {
            if (d.storey() == editor.storey) {
                edge(out, d.x(), d.z(), d.side(), color(d.lock() == null ? 0xE0A95A : 0xF05545, 1f, 1f),
                        Math.max(4f, zoom * 0.28f));
            }
        }
    }

    private void edge(ImDrawList out, int x, int z, int side, int color, float thick) {
        float x0 = side == RoomGrid.PLUS_X ? x + 1 : x;
        float z0 = side == RoomGrid.PLUS_Z ? z + 1 : z;
        boolean alongX = side == RoomGrid.PLUS_Z || side == RoomGrid.MINUS_Z;
        float[] a = at(x0, z0);
        float[] b = at(alongX ? x0 + 1 : x0, alongX ? z0 : z0 + 1);
        out.addLine(a[0], a[1], b[0], b[1], color, thick);
    }

    private void stairs(ImDrawList out, DungeonLayout layout) {
        int dark = color(0x22242A, 1f, 1f);
        for (DungeonLayout.Stairs s : layout.stairs()) {
            if (s.storey() != editor.storey && s.storey() + 1 != editor.storey) {
                continue;
            }
            int end = s.length() - 1;
            float[] a = at(s.cellX(0) + 0.5f, s.cellZ(0) + 0.5f);
            float[] b = at(s.cellX(end) + 0.5f, s.cellZ(end) + 0.5f);
            arrow(out, a, b, RoomGrid.stepX(s.side()), RoomGrid.stepZ(s.side()), dark);
            if (editor.stairs == s.index()) {
                float[] low = at(Math.min(s.cellX(0), s.cellX(end)), Math.min(s.cellZ(0), s.cellZ(end)));
                float[] high = at(Math.max(s.cellX(0), s.cellX(end)) + 1, Math.max(s.cellZ(0), s.cellZ(end)) + 1);
                out.addRect(low[0], low[1], high[0], high[1], color(0xFFFFFF, 1f, 1f), 0f, 0, 3f);
            }
        }
    }

    /** Points up the stairs. */
    private void arrow(ImDrawList out, float[] a, float[] b, int wayX, int wayZ, int color) {
        float size = zoom * 0.35f;
        out.addLine(a[0] - wayX * size, a[1] - wayZ * size, b[0], b[1], color, Math.max(1.5f, zoom * 0.1f));
        out.addTriangleFilled(b[0] + wayX * size, b[1] + wayZ * size, b[0] - wayZ * size, b[1] - wayX * size,
                b[0] + wayZ * size, b[1] + wayX * size, color);
    }

    private void way(ImDrawList out) {
        DungeonCheck.Way way = editor.way();
        if (way == null || !editor.showWay) {
            return;
        }
        int color = color(way.complete() ? 0x59E0C8 : 0xF0905A, 1f, 0.9f);
        for (int i = 1; i < way.cells().size(); i++) {
            int[] a = way.cells().get(i - 1);
            int[] b = way.cells().get(i);
            if (a[2] == editor.storey && b[2] == editor.storey) {
                float[] p = at(a[0] + 0.5f, a[1] + 0.5f);
                float[] q = at(b[0] + 0.5f, b[1] + 0.5f);
                out.addLine(p[0], p[1], q[0], q[1], color, 2f);
            }
        }
    }

    private void things(ImDrawList out, DungeonLayout layout) {
        float size = Math.max(1.5f, zoom * 0.2f);
        for (DungeonLayout.Content c : layout.contents()) {
            if (layout.room(c.room()).storey() == editor.storey) {
                float[] p = at(c.x() + 0.5f, c.z() + 0.5f);
                out.addCircleFilled(p[0], p[1], size, color(c.loot() != null ? 0xF3D25B : 0x1B1D21, 1f, 0.85f));
            }
        }
        for (DungeonLayout.Key k : layout.keys()) {
            if (layout.room(k.room()).storey() == editor.storey) {
                float[] p = at(k.x() + 0.5f, k.z() + 0.5f);
                out.addCircleFilled(p[0], p[1], size * 1.6f, color(0xFFE14D, 1f, 1f));
                out.addCircle(p[0], p[1], size * 1.6f, color(0x222222, 1f, 1f));
            }
        }
    }

    private void labels(ImDrawList out, DungeonLayout layout) {
        Set<Integer> kept = editor.kept();
        for (DungeonLayout.Room r : layout.rooms()) {
            if (r.storey() != editor.storey) {
                continue;
            }
            float[] corner = at(r.x(), r.z());
            String text = Integer.toString(r.index());
            String more = r.name() != null ? r.name() : r.role().equals(layout.rules().fill()) ? "" : r.role();
            if (!more.isEmpty() && ImGui.calcTextSizeX(text + " " + more) < r.width() * zoom - 6f) {
                text += " " + more;
            }
            if (ImGui.calcTextSizeX(text) < r.width() * zoom) {
                float x = corner[0] + (r.width() * zoom - ImGui.calcTextSizeX(text)) / 2f;
                float y = corner[1] + 3f;
                out.addText(x + 1f, y + 1f, color(0x000000, 1f, 0.8f), text);
                out.addText(x, y, color(0xFFFFFF, 1f, 1f), text);
            }
            if (kept.contains(r.index())) {
                float[] p = at(r.middleX() + 0.5f, r.middleZ() + 0.5f);
                float size = Math.max(4f, zoom * 0.35f);
                out.addRectFilled(p[0] - size, p[1] - size, p[0] + size, p[1] + size, color(0xFFFFFF, 1f, 0.9f), 3f);
                out.addCircleFilled(p[0], p[1], size * 0.5f, color(0xC0392B, 1f, 1f));
            }
            if (editor.isWrong(r.index())) {
                float[] far = at(r.x() + r.width(), r.z() + r.depth());
                out.addRect(corner[0] - 3f, corner[1] - 3f, far[0] + 3f, far[1] + 3f, color(0xFF4040, 1f, 1f), 0f, 0,
                        2f);
            }
        }
    }

    /** What the tool would do. */
    private void preview(ImDrawList out, DungeonLayout layout) {
        int line = color(0xFFFFFF, 1f, 0.9f);
        int fill = color(0xFFFFFF, 1f, 0.15f);
        float x = cellX();
        float z = cellZ();
        int cx = (int) Math.floor(x);
        int cz = (int) Math.floor(z);
        switch (editor.tool) {
            case ROOM, CELLS -> {
                boolean module = editor.tool == Tool.ROOM && editor.module != null;
                int ox = dragging && !module ? (int) Math.floor(fromX) : cx;
                int oz = dragging && !module ? (int) Math.floor(fromZ) : cz;
                int[] size = module ? editor.moduleSize() : new int[] {1, 1};
                float[] a = at(Math.min(ox, cx), Math.min(oz, cz));
                float[] b = at(Math.max(ox, cx) + size[0], Math.max(oz, cz) + size[1]);
                out.addRectFilled(a[0], a[1], b[0], b[1], fill);
                out.addRect(a[0], a[1], b[0], b[1], line, 0f, 0, 1.5f);
            }
            case CORRIDOR -> {
                if (dragging) {
                    float[] a = at(fromX, fromZ);
                    float[] b = at(x, z);
                    out.addLine(a[0], a[1], b[0], b[1], line, 2f);
                }
            }
            case DOOR -> edge(out, cx, cz, DungeonEditor.nearestSide(x, z), line, 3f);
            case STAIRS -> {
                DungeonLayout.Stairs s = new DungeonLayout.Stairs(0, editor.storey, cx, cz, editor.turns,
                        layout.rules().stairsLength());
                for (int i = 0; i < s.length(); i++) {
                    float[] a = at(s.cellX(i), s.cellZ(i));
                    out.addRectFilled(a[0], a[1], a[0] + zoom, a[1] + zoom, fill);
                }
                int end = s.length() - 1;
                arrow(out, at(cx + 0.5f, cz + 0.5f), at(s.cellX(end) + 0.5f, s.cellZ(end) + 0.5f),
                        RoomGrid.stepX(s.side()), RoomGrid.stepZ(s.side()), line);
            }
            case SELECT -> {
                int room = dragging ? layout.roomAt((int) fromX, (int) fromZ, editor.storey) : -1;
                int byX = cx - (int) Math.floor(fromX);
                int byZ = cz - (int) Math.floor(fromZ);
                if (room >= 0 && (byX != 0 || byZ != 0)) {
                    DungeonLayout.Room r = layout.room(room);
                    float[] a = at(r.x() + byX, r.z() + byZ);
                    float[] b = at(r.x() + byX + r.width(), r.z() + byZ + r.depth());
                    out.addRectFilled(a[0], a[1], b[0], b[1], fill);
                    out.addRect(a[0], a[1], b[0], b[1], line, 0f, 0, 1.5f);
                }
            }
        }
    }

    /** One line about the way through. */
    static String text(DungeonCheck.Way way, float cell) {
        return way.cells().isEmpty() ? "There is no way: no room is the start"
                : String.format(Locale.ROOT, way.complete() ? "The way: %d cells, %.0f m"
                : "The way ends after %d cells, %.0f m", way.cells().size() - 1, (way.cells().size() - 1) * cell);
    }
}
