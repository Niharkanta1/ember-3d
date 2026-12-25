package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.devtools.internal.Icons;
import dev.ember3d.devtools.internal.Tones;
import imgui.ImGui;
import imgui.ImGuiListClipper;
import imgui.callback.ImListClipperCallback;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiDragDropFlags;
import imgui.flag.ImGuiHoveredFlags;
import imgui.flag.ImGuiTreeNodeFlags;
import imgui.type.ImString;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** The tree of the open map's objects (F3-104) and what is beside them. Only the lines in sight are drawn. */
final class HierarchyPanel {

    private static final String DRAGGED = "map objects";

    private final MapEditor map;
    static final String WINDOW = "Hierarchy###editorHierarchy";

    private final MapEditor.Changes changes;
    private final PrefabLibrary prefabs;
    private final Hierarchy hierarchy = new Hierarchy(this::componentsOf);
    private final Map<String, Collection<String>> components = new HashMap<>();   // of prefabs, while a filter is used
    private final ImString filter = new ImString(128);

    private final Set<Integer> opened = new HashSet<>();
    private boolean openedChanged;
    private List<Hierarchy.Row> rows = List.of();
    private MapTree rowsOf;
    private String rowsFor;

    /** The main object as last drawn; when it is another one, the list goes to it. */
    private int seen = -1;
    private int goTo = -1;
    /** Where a range of Shift + click begins. */
    private int anchor = -1;
    /** An object of a selection that was pressed: a click keeps only it, a drag takes them all. */
    private int pressed = -1;

    private boolean overMark;
    private boolean placed;
    private int dropOn;
    private MapTree.Drop drop;

    HierarchyPanel(MapEditor map, PrefabLibrary prefabs, MapEditor.Changes changes) {
        this.map = map;
        this.prefabs = prefabs;
        this.changes = changes;
    }

    /** The objects whose children show; they stay while the map is open. */
    Set<Integer> opened() {
        return opened;
    }

    void open(Collection<Integer> numbers) {
        openedChanged |= opened.addAll(numbers);
    }

    /** A prefab may have other components now. */
    void assetsChanged() {
        components.clear();
        rowsOf = null;
    }

    /** Whether the layout knows where the panel stands. */
    boolean hasPlace() {
        if (!placed) {
            placed = ImGui.saveIniSettingsToMemory().contains("[Window][editorHierarchy]");
        }
        return placed;
    }

    /** An eye and a lock at the right end of a line: small letters, bright when they are set. */
    private void marks(int number) {
        float size = ImGui.getFontSize();
        float right = ImGui.getWindowPosX() + ImGui.getWindowWidth() - ImGui.getStyle().getScrollbarSize();
        float top = ImGui.getItemRectMinY();
        float bottom = ImGui.getItemRectMaxY();
        boolean line = ImGui.isMouseHoveringRect(ImGui.getWindowPosX(), top, right, bottom);
        overMark = false;
        for (int i = 0; i < 2; i++) {
            boolean set = i == 0 ? map.isHidden(number) : map.isLocked(number);
            float left = right - (2 - i) * size * 1.3f;
            boolean over = line && ImGui.isMouseHoveringRect(left, top, left + size * 1.3f, bottom);
            if (set || line) {
                ImGui.getWindowDrawList().addRectFilled(left, top, left + size * 1.3f, bottom,   // over long names
                        ImGui.getColorU32(ImGuiCol.WindowBg));
                ImGui.getWindowDrawList().addText(left + size * 0.3f, top,
                        ImGui.getColorU32(set ? ImGuiCol.CheckMark : ImGuiCol.TextDisabled),
                        i == 0 ? Icons.HIDDEN.or("H") : Icons.LOCK.or("L"));
            }
            if (over) {
                overMark = true;
                ImGui.setTooltip(i == 0 ? set ? "hidden here; click shows it" : "hide it here"
                        : set ? "locked: clicks in the scene go past it" : "lock it");
                if (ImGui.isMouseClicked(0)) {
                    if (i == 0) {
                        map.setHidden(List.of(number), !set);
                    } else {
                        map.setLocked(List.of(number), !set);
                    }
                }
            }
        }
    }

    /** @param dock where it goes when it has no place yet, or 0 */
    void draw(int dock) {
        if (dock != 0) {
            ImGui.setNextWindowDockID(dock, ImGuiCond.FirstUseEver);
        }
        ImGui.setNextWindowPos(320f, 120f, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSize(300f, 420f, ImGuiCond.FirstUseEver);
        if (ImGui.begin(WINDOW)) {
            ImGui.setNextItemWidth(-1f);
            ImGui.inputTextWithHint("##hierarchyFilter", map.tree().state().items().size() + " object(s); filter",
                    filter);
            ImGui.setItemTooltip("words in the name, kind, asset or components;\n"
                    + "name:, kind:, prefab:, model: or component: before a word looks only there");
            follow();
            if (ImGui.beginChild("hierarchy")) {
                beside();
                float top = ImGui.getCursorPosY();
                drop = null;
                ImGuiListClipper.forEach(rows.size(), new ImListClipperCallback() {
                    @Override
                    public void accept(int i) {
                        row(rows.get(i), i);
                    }
                });
                goThere(top);
                space();
                dropped();
            }
            ImGui.endChild();
        }
        ImGui.end();
    }

    /** Works the lines out again when something they show has changed, and opens what is above the main object. */
    private void follow() {
        MapDocument.Item main = map.main();
        int number = main == null ? -1 : main.number();
        MapTree tree = map.tree();
        if (number != seen) {
            seen = number;
            if (number >= 0) {
                goTo = number;
                for (MapDocument.Item p = tree.parent(number); p != null; p = tree.parent(p.number())) {
                    openedChanged |= opened.add(p.number());
                }
            }
        }
        String wanted = filter.get();
        if (tree != rowsOf || openedChanged || !wanted.equals(rowsFor)) {
            rows = hierarchy.rows(tree, opened, wanted);
            rowsOf = tree;
            rowsFor = wanted;
            openedChanged = false;
        }
    }

    /** What is in the map beside its objects. */
    private void beside() {
        MapDocument.State state = map.tree().state();
        String wanted = filter.get().trim().toLowerCase(Locale.ROOT);
        if (state.base() != null) {
            boolean open = ImGui.treeNodeEx("Base: " + state.base() + "###base", ImGuiTreeNodeFlags.SpanAvailWidth);
            ImGui.setItemTooltip("the level below the objects; it is changed in Blender");
            if (open) {
                List<String> names = map.baseNames().stream()
                        .filter(name -> name.toLowerCase(Locale.ROOT).contains(wanted)).sorted().toList();
                ImGuiListClipper.forEach(names.size(), new ImListClipperCallback() {
                    @Override
                    public void accept(int i) {
                        ImGui.textDisabled(names.get(i));
                    }
                });
                ImGui.treePop();
            }
        }
        String environment = map.environment();
        if (environment != null) {
            ImGui.treeNodeEx("Environment: " + environment + "###environment", ImGuiTreeNodeFlags.Leaf
                    | ImGuiTreeNodeFlags.NoTreePushOnOpen | ImGuiTreeNodeFlags.SpanAvailWidth);
            ImGui.setItemTooltip("light, sky and fog; chosen in the Map panel");
        }
    }

    private void row(Hierarchy.Row row, int index) {
        MapDocument.Item item = row.item();
        int number = item.number();
        float in = row.depth() * ImGui.getTreeNodeToLabelSpacing() * 0.7f;
        if (in > 0f) {
            ImGui.indent(in);
        }
        boolean broken = map.isBroken(number);
        if (broken) {
            Tones.PROBLEM.push();
        } else if (!row.match()) {
            ImGui.pushStyleColor(ImGuiCol.Text, ImGui.getColorU32(ImGuiCol.TextDisabled));
        }
        int flags = ImGuiTreeNodeFlags.NoTreePushOnOpen | ImGuiTreeNodeFlags.SpanAvailWidth
                | ImGuiTreeNodeFlags.OpenOnArrow | (row.parent() ? 0 : ImGuiTreeNodeFlags.Leaf)
                | (map.isSelected(number) ? ImGuiTreeNodeFlags.Selected : 0);
        ImGui.setNextItemOpen(row.open());
        String what = MapEditor.asset(item);
        ImGui.treeNodeEx(icon(item, row.parent()).before(item.name()) + (what.equals("marker") ? row.parent() ? "" : "  (marker)" : "  (" + what + ")")
                + "###" + number, flags);
        if (broken || !row.match()) {
            ImGui.popStyleColor();
        }
        boolean toggled = ImGui.isItemToggledOpen();
        marks(number);
        if (toggled && row.parent()) {
            openedChanged |= row.open() ? opened.remove(number) : opened.add(number);
        }
        if (ImGui.isItemHovered() && !toggled && !overMark) {
            mouse(number, index);
        }
        if (ImGui.beginDragDropSource()) {
            ImGui.setDragDropPayload(DRAGGED, DRAGGED);
            ImGui.text(map.what());
            pressed = -1;
            ImGui.endDragDropSource();
        }
        target(number);
        if (in > 0f) {
            ImGui.unindent(in);
        }
    }

    private static Icons icon(MapDocument.Item item, boolean parent) {
        return switch (item.kind()) {
            case "prefab" -> Icons.PREFAB;
            case "model" -> Icons.MODEL;
            case MapDocument.SHAPE -> Icons.SHAPE;
            case MapDocument.TILES -> Icons.TILES;
            case MapDocument.TERRAIN -> Icons.TERRAIN;
            default -> {
                if (item.json().has("light") || MapEditor.asset(item).contains("light")) {
                    yield Icons.LIGHT;
                }
                yield parent ? Icons.GROUP : Icons.MARKER;
            }
        };
    }

    private void mouse(int number, int index) {
        boolean also = ImGui.getIO().getKeyCtrl();
        boolean range = ImGui.getIO().getKeyShift();
        if (ImGui.isMouseDoubleClicked(0)) {
            map.look();
        } else if (ImGui.isMouseClicked(0)) {
            pressed = -1;
            if (range) {
                range(index, also);
            } else if (also) {
                anchor = number;
                List<Integer> now = new ArrayList<>(map.selection());
                if (!now.remove((Integer) number)) {
                    now.add(number);
                }
                choose(now);
            } else if (map.isSelected(number)) {
                pressed = number;
            } else {
                anchor = number;
                choose(List.of(number));
            }
        } else if (ImGui.isMouseReleased(0) && pressed == number) {
            pressed = -1;
            anchor = number;
            choose(List.of(number));
        }
    }

    /** Selects the lines from the last one clicked to this one, which is the main one then. */
    private void range(int index, boolean also) {
        int from = index;
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).item().number() == anchor) {
                from = i;
            }
        }
        List<Integer> now = new ArrayList<>(also ? map.selection() : List.of());
        for (int i = from; ; i += Integer.signum(index - from)) {
            Integer number = rows.get(i).item().number();
            now.remove(number);
            now.add(number);
            if (i == index) {
                break;
            }
        }
        choose(now);
    }

    private void choose(List<Integer> numbers) {
        map.choose(numbers);
        seen = numbers.isEmpty() ? -1 : numbers.get(numbers.size() - 1);   // it is in sight: the list stays
    }

    private void target(int number) {
        if (!ImGui.beginDragDropTarget()) {
            return;
        }
        float top = ImGui.getItemRectMinY();
        float bottom = ImGui.getItemRectMaxY();
        float at = (ImGui.getMousePosY() - top) / (bottom - top);
        MapTree.Drop where = at < 0.25f ? MapTree.Drop.BEFORE : at > 0.75f ? MapTree.Drop.AFTER : MapTree.Drop.INTO;
        int flags = ImGuiDragDropFlags.AcceptBeforeDelivery
                | (where == MapTree.Drop.INTO ? 0 : ImGuiDragDropFlags.AcceptNoDrawDefaultRect);
        if (ImGui.acceptDragDropPayload(DRAGGED, flags) != null) {
            if (where != MapTree.Drop.INTO) {
                float y = where == MapTree.Drop.BEFORE ? top : bottom;
                ImGui.getWindowDrawList().addLine(ImGui.getItemRectMinX(), y, ImGui.getItemRectMaxX(), y,
                        ImGui.getColorU32(ImGuiCol.DragDropTarget), 2f);
            }
            if (ImGui.isMouseReleased(0)) {
                dropOn = number;
                drop = where;
            }
        }
        ImGui.endDragDropTarget();
    }

    /** The empty space below the lines: a click selects nothing, a drop takes objects out of their parents. */
    private void space() {
        ImGui.dummy(Math.max(1f, ImGui.getContentRegionAvailX()),
                Math.max(ImGui.getTextLineHeight(), ImGui.getContentRegionAvailY() - 2f));
        if (ImGui.isItemHovered(ImGuiHoveredFlags.None) && ImGui.isMouseClicked(0)) {
            choose(List.of());
        }
        if (ImGui.beginDragDropTarget()) {
            if (ImGui.acceptDragDropPayload(DRAGGED) != null) {
                dropOn = -1;
                drop = MapTree.Drop.AFTER;
            }
            ImGui.endDragDropTarget();
        }
    }

    private void dropped() {
        if (drop == null) {
            return;
        }
        List<Integer> moved = map.selection();
        int target = dropOn;
        MapTree.Drop where = drop;
        drop = null;
        if (where == MapTree.Drop.INTO) {
            open(List.of(target));
        }
        changes.change("drop", "Move " + map.what() + " in the hierarchy",
                state -> new MapTree(state).dropped(moved, target, where));
    }

    /** Scrolls to an object that was selected elsewhere, unless its line is in sight. */
    private void goThere(float top) {
        if (goTo < 0) {
            return;
        }
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).item().number() == goTo) {
                float height = ImGui.getTextLineHeightWithSpacing();
                float y = top + i * height;
                if (y < ImGui.getScrollY() || y + height > ImGui.getScrollY() + ImGui.getWindowHeight()) {
                    ImGui.setScrollY(Math.max(0f, y - ImGui.getWindowHeight() / 2f));
                }
            }
        }
        goTo = -1;
    }

    private Collection<String> componentsOf(String prefab) {
        return components.computeIfAbsent(prefab, id -> {
            List<String> out = new ArrayList<>();
            try {
                for (PrefabTree.Node node : new PrefabTree(prefabs.data(id), prefabs::data).nodes()) {
                    for (JsonValue v = node.components.child; v != null; v = v.next) {
                        out.add(v.name);
                    }
                }
            } catch (RuntimeException e) {
                return List.of();   // the map's problems name it
            }
            return out;
        });
    }
}
