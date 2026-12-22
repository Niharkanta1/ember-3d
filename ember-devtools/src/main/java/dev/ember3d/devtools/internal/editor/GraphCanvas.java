package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.devtools.internal.editor.GraphTypes.Kind;
import dev.ember3d.devtools.internal.editor.GraphTypes.Type;
import dev.ember3d.devtools.internal.editor.ShaderGraph.Link;
import dev.ember3d.devtools.internal.editor.ShaderGraph.Node;
import dev.ember3d.devtools.internal.editor.ShaderGraph.Note;
import imgui.ImDrawList;
import imgui.ImGui;
import imgui.flag.ImGuiButtonFlags;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiInputTextFlags;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImString;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;

/**
 * The ground on which a shader graph lies (F3-119): nodes with their dots, lines, pictures and comment boxes; moved,
 * joined, searched and copied with the mouse and Blender's keys. Drawn by the editor itself, so that each change is a
 * step of the document, whose nodes are never changed behind its back.
 */
final class GraphCanvas {

    static final String WINDOW = "Graph###editorGraph";
    static final float WIDTH = 150f;
    private static final float TITLE = 20f;
    private static final float ROW = 18f;
    private static final float PICTURE = 64f;
    private static final float PAD = 6f;
    private static final float NEAR = 10f;
    private static final float LEAST_ZOOM = 0.2f;
    private static final float MOST_ZOOM = 2.5f;
    private static final Set<String> PLAIN = Set.of("number", "vector2", "vector3", "param.number", "param.vector",
            "param.texture", "time", "side", "pixel");

    /** Many calls with one key are one step. */
    interface Changes {
        void change(String key, String label, UnaryOperator<ShaderGraph> change);

        /** Ends the step that {@link #change} began. */
        void done();
    }

    private enum Drag { NONE, PAN, NODES, BOX, LINE, NOTE, NOTE_SIZE }

    /** A dot of a node. */
    private record Dot(int node, String name, boolean output) {
    }

    private final GraphTypes types;
    private final Changes changes;
    private final Set<Integer> chosen = new LinkedHashSet<>();
    private final Map<Integer, String> wrong = new HashMap<>();
    private int note = -1;
    private Link line;             // the chosen line
    private boolean pictures = true;
    private int wait = 2;          // a frame in which the program gives the window its place
    private float left;
    private float top;
    private float width;
    private float height;
    private float panX;
    private float panY;
    private float zoom;            // 0 until everything has been shown
    private Drag drag = Drag.NONE;
    private int panButton;
    private float fromX;           // where the drag began, on the ground
    private float fromY;
    private Dot dot;               // the line that is being drawn begins here
    private String refused;        // why it cannot end where the mouse is
    private float askedX;          // where the new node goes
    private float askedY;
    private Dot askedFor;          // it is joined to this
    private boolean ask;
    private final ImString search = new ImString(64);
    private final ImString noteText = new ImString(300);
    private int found;
    private Map<Integer, Kind> kinds = Map.of();
    private ShaderGraph kindsOf;

    GraphCanvas(GraphTypes types, Changes changes) {
        this.types = types;
        this.changes = changes;
    }

    /** The chosen node, when it is one. */
    int node() {
        return chosen.size() == 1 ? chosen.iterator().next() : 0;
    }

    void choose(int node) {
        chosen.clear();
        note = -1;
        line = null;
        if (node > 0) {
            chosen.add(node);
        }
    }

    boolean isHeld() {
        return drag != Drag.NONE && drag != Drag.PAN;
    }

    void showAll() {
        zoom = 0f;
    }

    /** The nodes that have a mistake, and what it is. */
    void wrong(List<GraphCompiler.Problem> problems) {
        wrong.clear();
        problems.forEach(each -> wrong.putIfAbsent(each.node(), each.text()));
    }

    // ---- Where things are: x and y of the ground, 0 to 1 a unit of a node's own size ----

    private float scale() {
        return zoom * ImGui.getFontSize() / 13f;
    }

    private float sx(float x) {
        return left + panX + x * scale();
    }

    private float sy(float y) {
        return top + panY + y * scale();
    }

    private float gx(float x) {
        return (x - left - panX) / scale();
    }

    private float gy(float y) {
        return (y - top - panY) / scale();
    }

    private boolean hasPicture(Type type) {
        return pictures && type != null && !type.isOutput() && !type.group().equals("Maths")
                && !PLAIN.contains(type.id());
    }

    float high(Node node) {
        Type type = types.find(node.type());
        int rows = type == null ? 1 : Math.max(ShaderGraph.inputs(type, node).size(), type.out().size());
        return TITLE + rows * ROW + PAD + (hasPicture(type) ? PICTURE + PAD : 0f);
    }

    /** Null when the node has no such dot. */
    private float[] at(ShaderGraph graph, Dot of) {
        Node node = graph.node(of.node());
        Type type = node == null ? null : types.find(node.type());
        if (type == null) {
            return null;
        }
        if (of.output()) {
            for (int i = 0; i < type.out().size(); i++) {
                if (type.out().get(i).name().equals(of.name())) {
                    return new float[] {node.x() + WIDTH, node.y() + TITLE + (i + 0.5f) * ROW};
                }
            }
            return null;
        }
        List<GraphTypes.In> in = ShaderGraph.inputs(type, node);
        for (int i = 0; i < in.size(); i++) {
            if (in.get(i).name().equals(of.name())) {
                return new float[] {node.x(), node.y() + TITLE + (i + 0.5f) * ROW};
            }
        }
        return null;
    }

    /** For checks: where a dot is in the window; without a name, the node's title. */
    float[] screen(ShaderGraph graph, int node, String name, boolean output) {
        if (name == null) {
            Node of = graph.node(node);
            return new float[] {sx(of.x() + WIDTH / 2f), sy(of.y() + TITLE / 2f)};
        }
        float[] at = at(graph, new Dot(node, name, output));
        return new float[] {sx(at[0]), sy(at[1])};
    }

    /** For checks: a place that has nothing on it. */
    float[] empty() {
        return new float[] {left + 12f, top + height - 12f};
    }

    private Kind kind(ShaderGraph graph, Dot of) {
        if (kindsOf != graph) {
            kinds = graph.kinds(types);
            kindsOf = graph;
        }
        Node node = graph.node(of.node());
        Type type = node == null ? null : types.find(node.type());
        Kind out = null;
        if (type != null && of.output()) {
            GraphTypes.Out its = type.output(of.name());
            out = its == null ? null : its.kind();
        } else if (type != null) {
            for (GraphTypes.In in : ShaderGraph.inputs(type, node)) {
                out = in.name().equals(of.name()) ? in.kind() : out;
            }
        }
        return out == Kind.ANY ? kinds.getOrDefault(of.node(), Kind.NUMBER) : out == null ? Kind.NUMBER : out;
    }

    // ---- The window ----

    void draw(ShaderGraph graph, NodePictures shown, Runnable bar) {
        if (wait > 0) {
            wait--;
            return;
        }
        ImGui.setNextWindowPos(400f, 120f, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSize(760f, 560f, ImGuiCond.FirstUseEver);
        if (ImGui.begin(WINDOW, ImGuiWindowFlags.NoScrollbar | ImGuiWindowFlags.NoScrollWithMouse)) {
            if (ImGui.button("Add")) {
                ask(gx(left + width / 2f) - WIDTH / 2f, gy(top + height / 2f), null);
            }
            ImGui.setItemTooltip("Adds a node: also Space, a right click, or a line dropped on empty ground");
            ImGui.sameLine();
            ImGui.beginDisabled(chosen.isEmpty());
            if (ImGui.button("Comment")) {
                comment(graph);
            }
            ImGui.endDisabled();
            ImGui.setItemTooltip("A box with a comment round the chosen nodes (Ctrl+J)");
            ImGui.sameLine();
            if (ImGui.button("Show all")) {
                showAll();
            }
            ImGui.setItemTooltip("Home; with chosen nodes, only those");
            ImGui.sameLine();
            if (ImGui.checkbox("Pictures", pictures)) {
                pictures = !pictures;
            }
            ImGui.setItemTooltip("What each node gives, on a ball seen from the front");
            ImGui.sameLine();
            bar.run();
            float w = ImGui.getContentRegionAvailX();
            float h = ImGui.getContentRegionAvailY() - ImGui.getTextLineHeightWithSpacing();
            if (w > 20f && h > 20f) {
                ground(graph, w, h, shown);
                ImGui.textDisabled(refused != null ? refused : status(graph));
            }
        }
        ImGui.end();
    }

    private String status(ShaderGraph graph) {
        if (drag == Drag.LINE) {
            return "drop it on a dot, or on empty ground for a new node";
        }
        String mistake = wrong.get(node());
        if (mistake != null) {
            return mistake.lines().findFirst().orElse("");
        }
        Node one = graph.node(node());
        Type type = one == null ? null : types.find(one.type());
        return type != null ? type.help() : "Space adds a node; drag from dot to dot joins them; X removes; "
                + "middle mouse moves the ground, the wheel zooms";
    }

    private void ground(ShaderGraph graph, float w, float h, NodePictures shown) {
        left = ImGui.getCursorScreenPosX();
        top = ImGui.getCursorScreenPosY();
        width = w;
        height = h;
        if (zoom == 0f) {
            frame(graph);
        }
        ImGui.invisibleButton("ground", w, h, ImGuiButtonFlags.MouseButtonLeft | ImGuiButtonFlags.MouseButtonRight
                | ImGuiButtonFlags.MouseButtonMiddle);
        boolean over = ImGui.isItemHovered();
        move(over);
        ShaderGraph now = use(graph, over);
        if (over && drag == Drag.NONE) {
            keys(graph);
        }
        ImDrawList out = ImGui.getWindowDrawList();
        out.pushClipRect(left, top, left + w, top + h, true);
        paint(out, now, over, shown);
        out.popClipRect();
        search(graph);
        noteMenu(graph);
    }

    private void frame(ShaderGraph graph) {
        float x0 = Float.MAX_VALUE;
        float y0 = Float.MAX_VALUE;
        float x1 = -Float.MAX_VALUE;
        float y1 = -Float.MAX_VALUE;
        for (Node each : graph.nodes()) {
            if (chosen.isEmpty() || chosen.contains(each.id())) {
                x0 = Math.min(x0, each.x());
                y0 = Math.min(y0, each.y());
                x1 = Math.max(x1, each.x() + WIDTH);
                y1 = Math.max(y1, each.y() + high(each));
            }
        }
        for (Note each : chosen.isEmpty() ? graph.notes() : List.<Note>of()) {
            x0 = Math.min(x0, each.x());
            y0 = Math.min(y0, each.y());
            x1 = Math.max(x1, each.x() + each.width());
            y1 = Math.max(y1, each.y() + each.height());
        }
        float font = ImGui.getFontSize() / 13f;
        zoom = Math.max(LEAST_ZOOM, Math.min(1f, Math.min((width - 40f) / (x1 - x0), (height - 40f) / (y1 - y0))
                / font));
        panX = width / 2f - (x0 + x1) / 2f * scale();
        panY = height / 2f - (y0 + y1) / 2f * scale();
    }

    private void move(boolean over) {
        float mx = ImGui.getMousePosX();
        float my = ImGui.getMousePosY();
        float wheel = over ? ImGui.getIO().getMouseWheel() : 0f;
        if (wheel != 0f) {
            float x = gx(mx);
            float y = gy(my);
            zoom = Math.max(LEAST_ZOOM, Math.min(MOST_ZOOM, zoom * (float) Math.pow(1.15, wheel)));
            panX = mx - left - x * scale();
            panY = my - top - y * scale();
        }
        if (drag == Drag.NONE && over && (ImGui.isMouseClicked(2) || ImGui.isMouseClicked(1))) {
            panButton = ImGui.isMouseClicked(2) ? 2 : 1;
            drag = Drag.PAN;
            fromX = mx;
            fromY = my;
        }
        if (drag == Drag.PAN) {
            panX += ImGui.getIO().getMouseDeltaX();
            panY += ImGui.getIO().getMouseDeltaY();
        }
    }

    // ---- The mouse ----

    private ShaderGraph use(ShaderGraph graph, boolean over) {
        float mx = ImGui.getMousePosX();
        float my = ImGui.getMousePosY();
        float x = gx(mx);
        float y = gy(my);
        if (drag == Drag.NONE && over && ImGui.isMouseClicked(0)) {
            press(graph, x, y);
            return graph;
        }
        switch (drag) {
            case PAN -> {
                if (!ImGui.isMouseDown(panButton)) {
                    drag = Drag.NONE;
                    if (panButton == 1 && Math.abs(mx - fromX) + Math.abs(my - fromY) < 4f) {
                        right(graph, x, y);
                    }
                }
            }
            case NODES -> {
                float dx = Math.round(x - fromX);
                float dy = Math.round(y - fromY);
                if (dx != 0f || dy != 0f || ImGui.isMouseDragging(0)) {
                    Set<Integer> moved = Set.copyOf(chosen);
                    changes.change("move nodes", "Move nodes", from -> {
                        ShaderGraph to = from;
                        for (int each : moved) {
                            Node node = from.node(each);
                            to = node == null ? to : to.with(node.at(node.x() + dx, node.y() + dy));
                        }
                        return to;
                    });
                }
                end();
            }
            case NOTE, NOTE_SIZE -> {
                float dx = Math.round(x - fromX);
                float dy = Math.round(y - fromY);
                if (dx != 0f || dy != 0f || ImGui.isMouseDragging(0)) {
                    boolean size = drag == Drag.NOTE_SIZE;
                    int which = note;
                    Set<Integer> inside = Set.copyOf(chosen);
                    changes.change("move comment", size ? "Resize a comment" : "Move a comment",
                            from -> moved(from, which, size, dx, dy, inside));
                }
                end();
            }
            case BOX -> {
                if (!ImGui.isMouseDown(0)) {
                    drag = Drag.NONE;
                    box(graph, Math.min(x, fromX), Math.min(y, fromY), Math.max(x, fromX), Math.max(y, fromY));
                }
            }
            case LINE -> join(graph, x, y, over);
            default -> {
            }
        }
        return graph;
    }

    private void end() {
        if (!ImGui.isMouseDown(0)) {
            drag = Drag.NONE;
            changes.done();
        }
    }

    private static ShaderGraph moved(ShaderGraph from, int which, boolean size, float dx, float dy,
            Set<Integer> inside) {
        if (which >= from.notes().size()) {
            return from;
        }
        List<Note> notes = new ArrayList<>(from.notes());
        Note n = notes.get(which);
        notes.set(which, size ? new Note(n.text(), n.x(), n.y(), Math.max(80f, n.width() + dx),
                Math.max(50f, n.height() + dy)) : new Note(n.text(), n.x() + dx, n.y() + dy, n.width(), n.height()));
        ShaderGraph to = from.noted(notes);
        for (int each : size ? Set.<Integer>of() : inside) {
            Node node = from.node(each);
            to = node == null ? to : to.with(node.at(node.x() + dx, node.y() + dy));
        }
        return to;
    }

    private void press(ShaderGraph graph, float x, float y) {
        fromX = x;
        fromY = y;
        refused = null;
        Dot hit = dotAt(graph, x, y, null);
        if (hit != null) {
            Link into = hit.output() ? null : graph.into(hit.node(), hit.name());
            if (into != null) {   // takes the line off, to lead it elsewhere
                changes.change("line", "Take off a line", g -> g.without(into));
                changes.done();
                hit = new Dot(into.from(), into.output(), true);
            }
            dot = hit;
            drag = Drag.LINE;
            return;
        }
        Node node = nodeAt(graph, x, y);
        boolean more = ImGui.getIO().getKeyShift();
        if (node != null) {
            if (more && !chosen.add(node.id())) {
                chosen.remove(node.id());
                return;
            } else if (!more && !chosen.contains(node.id())) {
                choose(node.id());
            }
            note = -1;
            line = null;
            drag = Drag.NODES;
            return;
        }
        Link link = lineAt(graph, x, y);
        if (link != null) {
            choose(0);
            line = link;
            return;
        }
        for (int i = graph.notes().size() - 1; i >= 0; i--) {
            Note n = graph.notes().get(i);
            boolean corner = Math.abs(x - n.x() - n.width()) < 14f && Math.abs(y - n.y() - n.height()) < 14f;
            if (corner || x >= n.x() && x <= n.x() + n.width() && y >= n.y() && y <= n.y() + TITLE * 1.3f) {
                choose(0);
                for (Node each : corner ? List.<Node>of() : graph.nodes()) {   // what lies in it goes with it
                    if (each.x() >= n.x() && each.x() + WIDTH <= n.x() + n.width() && each.y() >= n.y()
                            && each.y() + high(each) <= n.y() + n.height()) {
                        chosen.add(each.id());
                    }
                }
                note = i;
                drag = corner ? Drag.NOTE_SIZE : Drag.NOTE;
                return;
            }
        }
        if (!more) {
            choose(0);
        }
        drag = Drag.BOX;
    }

    private void box(ShaderGraph graph, float x0, float y0, float x1, float y1) {
        for (Node each : graph.nodes()) {
            if (each.x() < x1 && each.x() + WIDTH > x0 && each.y() < y1 && each.y() + high(each) > y0) {
                chosen.add(each.id());
            }
        }
    }

    private void join(ShaderGraph graph, float x, float y, boolean over) {
        Dot other = dotAt(graph, x, y, dot);
        Link made = other == null ? null : dot.output() ? new Link(dot.node(), dot.name(), other.node(), other.name())
                : new Link(other.node(), other.name(), dot.node(), dot.name());
        refused = made == null ? null : graph.refuses(types, made);
        if (ImGui.isMouseDown(0)) {
            return;
        }
        drag = Drag.NONE;
        if (made != null && refused == null) {
            changes.change("line", "Join nodes", g -> g.with(made));
            changes.done();
        } else if (made == null && over && nodeAt(graph, x, y) == null
                && Math.abs(x - fromX) + Math.abs(y - fromY) > 12f) {
            ask(dot.output() ? x : x - WIDTH, y - TITLE - ROW / 2f, dot);
        }
    }

    private void right(ShaderGraph graph, float x, float y) {
        Node node = nodeAt(graph, x, y);
        Link link = node == null ? lineAt(graph, x, y) : null;
        if (link != null) {
            changes.change("line", "Take off a line", g -> g.without(link));
            changes.done();
            return;
        }
        for (int i = 0; node == null && i < graph.notes().size(); i++) {
            Note n = graph.notes().get(i);
            if (x >= n.x() && x <= n.x() + n.width() && y >= n.y() && y <= n.y() + TITLE * 1.3f) {
                note = i;
                noteText.set(n.text());
                ImGui.openPopup("note");
                return;
            }
        }
        if (node == null) {
            ask(x, y, null);
        } else if (!chosen.contains(node.id())) {
            choose(node.id());
        }
    }

    private Node nodeAt(ShaderGraph graph, float x, float y) {
        for (int i = graph.nodes().size() - 1; i >= 0; i--) {
            Node n = graph.nodes().get(i);
            if (x >= n.x() && x <= n.x() + WIDTH && y >= n.y() && y <= n.y() + high(n)) {
                return n;
            }
        }
        return null;
    }

    /** @param from the other end; only dots of the other side count then, also when the mouse is on their row */
    private Dot dotAt(ShaderGraph graph, float x, float y, Dot from) {
        for (int i = graph.nodes().size() - 1; i >= 0; i--) {
            Node n = graph.nodes().get(i);
            Type type = types.find(n.type());
            if (type == null) {
                continue;
            }
            for (boolean output : new boolean[] {false, true}) {
                if (from != null && from.output() == output) {
                    continue;
                }
                List<String> names = output ? type.out().stream().map(GraphTypes.Out::name).toList()
                        : ShaderGraph.inputs(type, n).stream().map(GraphTypes.In::name).toList();
                float cx = output ? n.x() + WIDTH : n.x();
                boolean row = from != null && x > n.x() && x < n.x() + WIDTH;
                for (int k = 0; k < names.size(); k++) {
                    float cy = n.y() + TITLE + (k + 0.5f) * ROW;
                    if (Math.abs(y - cy) < ROW / 2f && (row || Math.abs(x - cx) < NEAR)) {
                        return new Dot(n.id(), names.get(k), output);
                    }
                }
            }
        }
        return null;
    }

    private Link lineAt(ShaderGraph graph, float x, float y) {
        for (Link each : graph.links()) {
            float[] a = at(graph, new Dot(each.from(), each.output(), true));
            float[] b = at(graph, new Dot(each.to(), each.input(), false));
            if (a == null || b == null) {
                continue;
            }
            float bend = bend(a[0], b[0]);
            for (int i = 0; i <= 24; i++) {
                float t = i / 24f;
                float u = 1f - t;
                float px = u * u * u * a[0] + 3f * u * u * t * (a[0] + bend) + 3f * u * t * t * (b[0] - bend)
                        + t * t * t * b[0];
                float py = u * u * u * a[1] + 3f * u * u * t * a[1] + 3f * u * t * t * b[1] + t * t * t * b[1];
                if (Math.abs(px - x) + Math.abs(py - y) < 9f) {
                    return each;
                }
            }
        }
        return null;
    }

    private static float bend(float from, float to) {
        return Math.max(30f, Math.abs(to - from) * 0.45f);
    }

    // ---- Keys ----

    private void keys(ShaderGraph graph) {
        if (ImGui.getIO().getWantTextInput()) {
            return;
        }
        boolean ctrl = ImGui.getIO().getKeyCtrl();
        if (!ctrl && SceneTools.pressed(Input.Keys.SPACE)) {
            ask(gx(ImGui.getMousePosX()), gy(ImGui.getMousePosY()), null);
        } else if (!ctrl && (SceneTools.pressed(Input.Keys.X) || SceneTools.pressed(Input.Keys.FORWARD_DEL))) {
            remove(graph);
        } else if (!ctrl && SceneTools.pressed(Input.Keys.HOME)) {
            showAll();
        } else if (!ctrl && SceneTools.pressed(Input.Keys.A)) {
            boolean all = chosen.size() == graph.nodes().size();
            choose(0);
            graph.nodes().forEach(each -> {
                if (!all) {
                    chosen.add(each.id());
                }
            });
        } else if (ctrl && SceneTools.pressed(Input.Keys.C)) {
            copy(graph);
        } else if (ctrl && SceneTools.pressed(Input.Keys.V)) {
            paste(gx(ImGui.getMousePosX()), gy(ImGui.getMousePosY()));
        } else if (!ctrl && ImGui.getIO().getKeyShift() && SceneTools.pressed(Input.Keys.D)) {
            duplicate(graph);
        } else if (ctrl && SceneTools.pressed(Input.Keys.J) && !chosen.isEmpty()) {
            comment(graph);
        }
    }

    void remove(ShaderGraph graph) {
        if (line != null) {
            Link gone = line;
            changes.change("remove", "Take off a line", g -> g.without(gone));
        } else if (note >= 0) {
            int which = note;
            changes.change("remove", "Remove a comment", g -> {
                List<Note> notes = new ArrayList<>(g.notes());
                notes.remove(which);
                return g.noted(notes);
            });
        } else if (!chosen.isEmpty()) {
            Set<Integer> gone = Set.copyOf(chosen);
            changes.change("remove", "Remove nodes", g -> g.without(gone));
        } else {
            return;
        }
        changes.done();
        choose(0);
    }

    void copy(ShaderGraph graph) {
        if (!chosen.isEmpty()) {
            ImGui.setClipboardText(graph.only(chosen).text());
        }
    }

    /** What was copied, also in another graph; its upper left corner comes to the place. */
    void paste(float x, float y) {
        ShaderGraph copied;
        try {
            copied = ShaderGraph.of(new JsonReader().parse(ImGui.getClipboardText()));
        } catch (RuntimeException e) {
            refused = "what was copied last are no nodes";
            return;
        }
        float x0 = Float.MAX_VALUE;
        float y0 = Float.MAX_VALUE;
        for (Node each : copied.nodes()) {
            x0 = Math.min(x0, each.x());
            y0 = Math.min(y0, each.y());
        }
        paste("Paste nodes", copied, x - x0, y - y0);
    }

    private void duplicate(ShaderGraph graph) {
        paste("Duplicate nodes", graph.only(chosen), 30f, 30f);
    }

    private void paste(String label, ShaderGraph copied, float dx, float dy) {
        if (copied.nodes().isEmpty()) {
            return;
        }
        Set<Integer> made = new LinkedHashSet<>();
        changes.change("paste", label, g -> {
            made.clear();
            return g.paste(copied, dx, dy, made);
        });
        changes.done();
        choose(0);
        chosen.addAll(made);
    }

    void comment(ShaderGraph graph) {
        float x0 = Float.MAX_VALUE;
        float y0 = Float.MAX_VALUE;
        float x1 = -Float.MAX_VALUE;
        float y1 = -Float.MAX_VALUE;
        for (int id : chosen) {
            Node each = graph.node(id);
            if (each != null) {
                x0 = Math.min(x0, each.x());
                y0 = Math.min(y0, each.y());
                x1 = Math.max(x1, each.x() + WIDTH);
                y1 = Math.max(y1, each.y() + high(each));
            }
        }
        Note made = new Note("Comment", x0 - 16f, y0 - 40f, x1 - x0 + 32f, y1 - y0 + 56f);
        changes.change("comment", "Add a comment", g -> {
            List<Note> notes = new ArrayList<>(g.notes());
            notes.add(made);
            return g.noted(notes);
        });
        changes.done();
        note = graph.notes().size();
        chosen.clear();
    }

    private void noteMenu(ShaderGraph graph) {
        if (!ImGui.beginPopup("note")) {
            return;
        }
        int which = note;
        ImGui.setNextItemWidth(260f);
        if (ImGui.inputText("##text", noteText)) {
            String text = noteText.get();
            changes.change("note " + which, "Write a comment", g -> {
                if (which >= g.notes().size()) {
                    return g;
                }
                List<Note> notes = new ArrayList<>(g.notes());
                Note n = notes.get(which);
                notes.set(which, new Note(text, n.x(), n.y(), n.width(), n.height()));
                return g.noted(notes);
            });
        }
        if (ImGui.menuItem("Remove")) {
            remove(graph);
        }
        ImGui.endPopup();
    }

    // ---- New nodes ----

    private void ask(float x, float y, Dot joined) {
        askedX = x;
        askedY = y;
        askedFor = joined;
        search.set("");
        found = 0;
        ask = true;
    }

    /** The kinds that a search finds, those whose title begins with the words first. */
    List<Type> find(ShaderGraph graph, String words, int node, String name, boolean output) {
        String wanted = words.trim().toLowerCase(Locale.ROOT);
        List<Type> begin = new ArrayList<>();
        List<Type> rest = new ArrayList<>();
        for (Type each : types.all()) {
            if (each.isOutput() || !each.fits(graph.post())
                    || name != null && joint(graph, each, new Dot(node, name, output)) == null) {
                continue;
            }
            String title = each.title().toLowerCase(Locale.ROOT);
            if (title.startsWith(wanted)) {
                begin.add(each);
            } else if (title.contains(wanted) || each.id().contains(wanted)
                    || wanted.length() > 2 && each.help().toLowerCase(Locale.ROOT).contains(wanted)) {
                rest.add(each);
            }
        }
        begin.addAll(rest);
        return begin;
    }

    /** The dot of a new node that a line from {@code other} can go to; null for none. */
    private String joint(ShaderGraph graph, Type type, Dot other) {
        Kind its = kind(graph, other);
        if (other.output()) {
            for (GraphTypes.In in : type.isCode() ? List.of(GraphTypes.input("a " + its.word())) : type.in()) {
                if (ShaderGraph.fits(its, in.kind()) && (in.kind() != Kind.TEXTURE || its == Kind.TEXTURE)) {
                    return in.name();
                }
            }
            return null;
        }
        for (GraphTypes.Out out : type.out()) {
            Kind gives = out.kind() == Kind.ANY ? Kind.NUMBER : out.kind();
            if (ShaderGraph.fits(gives, its)) {
                return out.name();
            }
        }
        return null;
    }

    private void search(ShaderGraph graph) {
        if (ask) {
            ask = false;
            ImGui.openPopup("search");
            ImGui.setNextWindowPos(ImGui.getMousePosX(), ImGui.getMousePosY());
        }
        ImGui.setNextWindowSize(300f, 340f, ImGuiCond.Appearing);
        if (!ImGui.beginPopup("search")) {
            return;
        }
        if (ImGui.isWindowAppearing()) {
            ImGui.setKeyboardFocusHere();
        }
        ImGui.setNextItemWidth(-1f);
        boolean enter = ImGui.inputTextWithHint("##find", "what the node does", search,
                ImGuiInputTextFlags.EnterReturnsTrue);
        List<Type> all = askedFor == null ? find(graph, search.get(), 0, null, false)
                : find(graph, search.get(), askedFor.node(), askedFor.name(), askedFor.output());
        found = Math.max(0, Math.min(all.size() - 1, found + (SceneTools.pressed(Input.Keys.DOWN) ? 1 : 0)
                - (SceneTools.pressed(Input.Keys.UP) ? 1 : 0)));
        Type picked = enter && !all.isEmpty() ? all.get(found) : null;
        if (ImGui.beginChild("found")) {
            String group = null;
            boolean grouped = search.get().isBlank();
            for (int i = 0; i < all.size(); i++) {
                Type each = all.get(i);
                if (grouped && !each.group().equals(group)) {
                    group = each.group();
                    ImGui.separatorText(group);
                }
                if (ImGui.selectable(each.title() + "##" + each.id(), i == found && !grouped)) {
                    picked = each;
                }
                ImGui.setItemTooltip(each.help());
            }
            if (all.isEmpty()) {
                ImGui.textDisabled("nothing is called that");
            }
        }
        ImGui.endChild();
        if (picked != null) {
            add(graph, picked, askedX, askedY, askedFor);
            ImGui.closeCurrentPopup();
        }
        ImGui.endPopup();
    }

    /** For checks and the panel: adds a node in the middle, or joined to a dot. */
    void add(ShaderGraph graph, String type, int node, String name, boolean output) {
        Node beside = graph.node(node);
        add(graph, types.get(type), beside == null ? 0f : beside.x() + (output ? WIDTH + 50f : -WIDTH - 50f),
                beside == null ? 0f : beside.y(), name == null ? null : new Dot(node, name, output));
    }

    private void add(ShaderGraph graph, Type type, float x, float y, Dot joined) {
        int id = graph.freeId();
        Map<String, String> words = new HashMap<>();
        if (type.isParam()) {
            words.put("name", freeName(graph, type.param().equals("texture") ? "picture"
                    : type.param().equals("color") ? "color" : "value"));
        } else if (type.isCode()) {
            Kind its = joined == null || !joined.output() ? Kind.NUMBER : kind(graph, joined);
            words.put("inputs", "a " + its.word());
            words.put("output", joined != null && !joined.output() ? kind(graph, joined).word() : its.word());
            words.put("code", "return " + (words.get("output").equals(its.word()) ? "a"
                    : Kind.of(words.get("output")).glsl + "(a)") + ";");
        }
        ShaderGraph with = graph.add(new Node(id, type.id(), Math.round(x), Math.round(y), Map.of(),
                new java.util.TreeMap<>(words)));
        String dotOfNew = joined == null ? null : joint(graph, type, joined);
        if (dotOfNew != null) {
            Link link = joined.output() ? new Link(joined.node(), joined.name(), id, dotOfNew)
                    : new Link(id, dotOfNew, joined.node(), joined.name());
            with = with.refuses(types, link) == null ? with.with(link) : with;
        }
        for (GraphTypes.In in : type.in()) {   // a picture is always needed: its setting comes along
            if (in.kind() == Kind.TEXTURE && with.into(id, in.name()) == null) {
                int setting = with.freeId();
                with = with.add(new Node(setting, "param.texture", Math.round(x) - WIDTH - 50f, Math.round(y),
                        Map.of(), new java.util.TreeMap<>(Map.of("name", freeName(with, "picture")))))
                        .with(new Link(setting, "out", id, in.name()));
            }
        }
        ShaderGraph made = with;
        changes.change("add", "Add " + type.title(), g -> made);
        changes.done();
        choose(id);
    }

    private String freeName(ShaderGraph graph, String like) {
        Set<String> taken = new HashSet<>(graph.params(types).keySet());
        String name = like;
        for (int i = 2; taken.contains(name); i++) {
            name = like + i;
        }
        return name;
    }

    // ---- Drawing ----

    private static int color(int rgb, float light, float alpha) {
        return ImGui.getColorU32(Math.min(1f, (rgb >> 16 & 255) / 255f * light),
                Math.min(1f, (rgb >> 8 & 255) / 255f * light), Math.min(1f, (rgb & 255) / 255f * light), alpha);
    }

    private static int rgb(Kind kind) {
        return switch (kind) {
            case NUMBER, ANY -> 0xB8BEC8;
            case TWO -> 0x7FC8A0;
            case THREE -> 0x7FA8F0;
            case FOUR -> 0xC88CE0;
            case COLOR -> 0xF0C050;
            case TEXTURE -> 0xF07860;
        };
    }

    private static int rgb(String group) {
        return switch (group) {
            case "Input" -> 0x8A4646;
            case "Maths" -> 0x3F5F86;
            case "Pictures" -> 0x86602F;
            case "Looks" -> 0x5A7A3E;
            case "Code" -> 0x6A4A86;
            default -> 0x3E7A74;
        };
    }

    private void paint(ImDrawList out, ShaderGraph graph, boolean over, NodePictures shown) {
        float s = scale();
        out.addRectFilled(left, top, left + width, top + height, color(0x1B1D21, 1f, 1f));
        float step = 40f * s;
        if (step > 12f) {
            int grid = color(0xFFFFFF, 1f, 0.035f);
            for (float x = left + (panX % step + step) % step; x < left + width; x += step) {
                out.addLine(x, top, x, top + height, grid);
            }
            for (float y = top + (panY % step + step) % step; y < top + height; y += step) {
                out.addLine(left, y, left + width, y, grid);
            }
        }
        for (int i = 0; i < graph.notes().size(); i++) {
            paint(out, graph.notes().get(i), i == note);
        }
        for (Link each : graph.links()) {
            float[] a = at(graph, new Dot(each.from(), each.output(), true));
            float[] b = at(graph, new Dot(each.to(), each.input(), false));
            if (a != null && b != null) {
                curve(out, a, b, color(rgb(kind(graph, new Dot(each.from(), each.output(), true))), 1f,
                        each.equals(line) ? 1f : 0.75f), each.equals(line) ? 4f : 2f);
            }
        }
        for (Node each : graph.nodes()) {
            paint(out, graph, each, shown);
        }
        if (drag == Drag.LINE) {
            float[] a = at(graph, dot);
            float[] mouse = {gx(ImGui.getMousePosX()), gy(ImGui.getMousePosY())};
            if (a != null) {
                curve(out, dot.output() ? a : mouse, dot.output() ? mouse : a,
                        refused != null ? color(0xF05040, 1f, 1f) : color(rgb(kind(graph, dot)), 1f, 1f), 2.5f);
            }
        } else if (drag == Drag.BOX) {
            out.addRectFilled(sx(fromX), sy(fromY), ImGui.getMousePosX(), ImGui.getMousePosY(),
                    color(0xF0A040, 1f, 0.12f));
            out.addRect(sx(fromX), sy(fromY), ImGui.getMousePosX(), ImGui.getMousePosY(), color(0xF0A040, 1f, 0.8f));
        }
        if (over && drag == Drag.NONE) {
            Node node = nodeAt(graph, gx(ImGui.getMousePosX()), gy(ImGui.getMousePosY()));
            Dot near = dotAt(graph, gx(ImGui.getMousePosX()), gy(ImGui.getMousePosY()), null);
            if (near != null) {
                ImGui.setTooltip(near.name() + ": " + kind(graph, near).title);
            } else if (node != null && wrong.containsKey(node.id())) {
                ImGui.setTooltip(wrong.get(node.id()));
            }
        }
    }

    private void curve(ImDrawList out, float[] a, float[] b, int color, float thick) {
        float bend = bend(a[0], b[0]);
        out.addBezierCubic(sx(a[0]), sy(a[1]), sx(a[0] + bend), sy(a[1]), sx(b[0] - bend), sy(b[1]), sx(b[0]),
                sy(b[1]), color, Math.max(1f, thick * Math.min(1.5f, scale())));
    }

    private void paint(ImDrawList out, Note note, boolean chosen) {
        float round = 6f * scale();
        out.addRectFilled(sx(note.x()), sy(note.y()), sx(note.x() + note.width()), sy(note.y() + note.height()),
                color(0x8FA0B8, 1f, 0.08f), round);
        out.addRect(sx(note.x()), sy(note.y()), sx(note.x() + note.width()), sy(note.y() + note.height()),
                color(chosen ? 0xF0A040 : 0x8FA0B8, 1f, chosen ? 0.9f : 0.3f), round);
        text(out, note.x() + 8f, note.y() + 6f, note.width() - 16f, color(0xD0D8E4, 1f, 0.9f), note.text(), 13f);
    }

    /** Cut off at the width; nothing when it would be too small to read. */
    private void text(ImDrawList out, float x, float y, float wide, int color, String text, float size) {
        float points = size * scale();
        if (points < 6f || sx(x) > left + width || sy(y) > top + height || sx(x + wide) < left) {
            return;
        }
        String shown = text;
        float most = wide * scale() * ImGui.getFontSize() / points;
        while (shown.length() > 1 && ImGui.calcTextSizeX(shown) > most) {
            shown = shown.substring(0, shown.length() - 1);
        }
        out.addText(ImGui.getFont(), Math.round(points), sx(x), sy(y), color, shown);
    }

    private void paint(ImDrawList out, ShaderGraph graph, Node node, NodePictures shown) {
        Type type = types.find(node.type());
        float high = high(node);
        float x0 = sx(node.x());
        float y0 = sy(node.y());
        float x1 = sx(node.x() + WIDTH);
        float y1 = sy(node.y() + high);
        if (x1 < left || y1 < top || x0 > left + width || y0 > top + height) {
            return;
        }
        float round = 5f * scale();
        boolean mistake = wrong.containsKey(node.id());
        out.addRectFilled(x0, y0, x1, y1, color(0x2B2F36, 1f, 0.97f), round);
        out.addRectFilled(x0, y0, x1, sy(node.y() + TITLE), color(mistake ? 0xB03028 : rgb(type == null ? ""
                : type.group()), 1f, 1f), round);
        boolean isChosen = chosen.contains(node.id());
        if (isChosen || mistake) {
            out.addRect(x0 - 1f, y0 - 1f, x1 + 1f, y1 + 1f, color(isChosen ? 0xF0A040 : 0xF05040, 1f, 1f), round, 0,
                    2f);
        }
        int white = color(0xFFFFFF, 1f, 1f);
        int grey = color(0xB8BEC8, 1f, 1f);
        text(out, node.x() + 7f, node.y() + 3f, WIDTH - 12f, white, title(type, node), 13f);
        if (type == null) {
            return;
        }
        List<GraphTypes.In> in = ShaderGraph.inputs(type, node);
        boolean both = !type.out().isEmpty();
        for (int i = 0; i < in.size(); i++) {
            GraphTypes.In each = in.get(i);
            Dot its = new Dot(node.id(), each.name(), false);
            boolean joined = graph.into(node.id(), each.name()) != null;
            float y = node.y() + TITLE + i * ROW;
            dot(out, node.x(), y + ROW / 2f, rgb(kind(graph, its)), joined);
            float room = both && i < type.out().size() ? WIDTH - 60f : WIDTH - 16f;
            text(out, node.x() + 9f, y + 2f, room, grey, joined ? each.name() : each.name() + " "
                    + value(node, each), 12f);
            if (!joined && each.kind() == Kind.COLOR) {
                List<Float> v = node.values().getOrDefault(each.name(), each.standard());
                if (v.size() == 3) {
                    out.addRectFilled(sx(node.x() + WIDTH - (both ? 60f : 24f)), sy(y + 4f),
                            sx(node.x() + WIDTH - (both ? 46f : 10f)), sy(y + ROW - 4f),
                            ImGui.getColorU32(v.get(0), v.get(1), v.get(2), 1f));
                }
            }
        }
        for (int i = 0; i < type.out().size(); i++) {
            Dot its = new Dot(node.id(), type.out().get(i).name(), true);
            float y = node.y() + TITLE + i * ROW;
            dot(out, node.x() + WIDTH, y + ROW / 2f, rgb(kind(graph, its)), true);
            String name = its.name().equals("out") ? "" : its.name();
            float wide = ImGui.calcTextSizeX(name) / ImGui.getFontSize() * 12f;
            text(out, node.x() + WIDTH - 10f - wide, y + 2f, wide + 4f, grey, name, 12f);
        }
        float[] place = new float[4];
        if (hasPicture(type) && shown.place(node.id(), place)) {
            float x = node.x() + (WIDTH - PICTURE) / 2f;
            float y = node.y() + high - PICTURE - PAD;
            out.addImage(shown.texture(), sx(x), sy(y), sx(x + PICTURE), sy(y + PICTURE), place[0], place[3],
                    place[2], place[1]);
        }
    }

    private void dot(ImDrawList out, float x, float y, int rgb, boolean full) {
        float r = 4.2f * scale();
        if (full) {
            out.addCircleFilled(sx(x), sy(y), r, color(rgb, 1f, 1f));
        } else {
            out.addCircleFilled(sx(x), sy(y), r, color(0x1B1D21, 1f, 1f));
            out.addCircle(sx(x), sy(y), r, color(rgb, 1f, 1f), 0, Math.max(1f, 1.4f * scale()));
        }
    }

    private static String title(Type type, Node node) {
        return type == null ? "? " + node.type() : type.isParam() ? node.word("name")
                : !type.choices().isEmpty() && !node.word("choice").isEmpty() ? type.title() + ": "
                + node.word("choice") : type.isCode() && !node.word("title").isEmpty() ? node.word("title")
                : type.title();
    }

    /** What an input has without a line, short. */
    private static String value(Node node, GraphTypes.In in) {
        List<Float> v = node.values().get(in.name());
        if (v == null && in.builtIn() != null) {
            return in.isModels() ? "(model's)" : "";
        }
        v = v == null ? in.standard() : v;
        if (in.kind() == Kind.COLOR || v.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder();
        for (float each : v) {
            out.append(out.isEmpty() ? "" : ", ").append(String.format(Locale.ROOT, "%.3g", each)
                    .replaceAll("(\\.\\d*?)0+$", "$1").replaceAll("\\.$", ""));
        }
        return out.toString();
    }
}
