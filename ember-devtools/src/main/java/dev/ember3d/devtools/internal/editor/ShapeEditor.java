package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Intersector;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.math.collision.Ray;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.core.Log;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.shapes.LevelShape;
import imgui.ImGui;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Editing the corners, edges and faces of the selected greybox shape (F3-170), between Tab and Tab. What the operations
 * do is in {@link ShapeMesh}; this chooses, shows and writes them into the map.
 */
final class ShapeEditor {

    enum Mode { CORNERS, EDGES, FACES }

    /** What the mouse says the measure of before it is done. */
    private enum Adjust { NONE, INSET, CUT }

    private static final Color EDGE = new Color(0.1f, 0.1f, 0.1f, 1f);
    private static final Color CHOSEN = new Color(1f, 0.55f, 0.1f, 1f);
    private static final Color WOULD_BE = new Color(1f, 1f, 0.3f, 1f);
    private static final float NEAR_CORNER = 14f;   // pixels
    private static final float NEAR_EDGE = 10f;
    private static final float METRES_PER_PIXEL = 0.005f;

    private final MapEditor map;
    private final MapEditor.Changes changes;
    private World world;
    private int number = -1;
    private Mode mode = Mode.FACES;
    private final Set<Integer> corners = new LinkedHashSet<>();
    private final Set<Long> edges = new LinkedHashSet<>();
    private final Set<Integer> faces = new LinkedHashSet<>();

    private JsonValue readOf;
    private ShapeMesh read;
    private final Matrix4 place = new Matrix4();
    private final Matrix4 back = new Matrix4();
    private boolean told;          // that measures are gone, once
    private int steps;

    private boolean extruding;     // the move that is going on pulls faces out
    private ShapeMesh.Result last; // of that move
    private Adjust adjust = Adjust.NONE;
    private float pulledFrom;
    private final StringBuilder typed = new StringBuilder();
    private ShapeMesh.Result wouldBe;
    private String why = "";
    private long leftFrame = -1;

    ShapeEditor(MapEditor map, MapEditor.Changes changes) {
        this.map = map;
        this.changes = changes;
    }

    void enter(World world) {
        this.world = world;
    }

    // ---- Opening and closing ----

    boolean canOpen() {
        MapDocument.Item item = map.main();
        return item != null && item.kind().equals(MapDocument.SHAPE) && map.selection().size() == 1
                && !map.isLocked(item.number()) && readable(item) != null;
    }

    boolean isOpen() {
        return number >= 0;
    }

    /** Tab: opens the selected shape, or closes it. */
    void toggle() {
        if (isOpen()) {
            close();
        } else if (canOpen()) {
            number = map.main().number();
            choose(Set.of(), Set.of(), Set.of());
        }
    }

    void close() {
        number = -1;
        adjust = Adjust.NONE;
        extruding = false;
        last = null;
        wouldBe = null;
        readOf = null;
        choose(Set.of(), Set.of(), Set.of());
    }

    /** Once per frame: closes when the shape is gone or another object was chosen. */
    void follow() {
        if (isOpen() && (map.main() == null || map.main().number() != number || !canOpen())) {
            close();
        }
        if (isOpen()) {
            int count = mesh().points.length;
            corners.removeIf(c -> c >= count);
            faces.removeIf(f -> f >= mesh().faces.length);
            Set<Long> there = edges.isEmpty() ? Set.of() : mesh().edges().keySet();
            edges.removeIf(e -> !there.contains(e));
        }
    }

    Mode mode() {
        return mode;
    }

    /** Goes over to corners, edges or faces; what is chosen is kept as far as it means something there. */
    void mode(Mode next) {
        Set<Integer> now = chosenCorners();
        mode = next;
        ShapeMesh mesh = mesh();
        Set<Long> e = new LinkedHashSet<>();
        Set<Integer> f = new LinkedHashSet<>();
        mesh.edges().keySet().stream().filter(each -> now.contains(ShapeMesh.first(each))
                && now.contains(ShapeMesh.second(each))).forEach(e::add);
        for (int i = 0; i < mesh.faces.length; i++) {
            if (now.containsAll(mesh.cornersOf(List.of(i)))) {
                f.add(i);
            }
        }
        choose(now, e, f);
    }

    /** Whether keys belong to a measure that is being given. */
    boolean hasKeys() {
        return adjust != Adjust.NONE || leftFrame == Gdx.graphics.getFrameId();
    }

    String hint() {
        return switch (adjust) {
            case INSET -> "Move the mouse sideways or type the distance, then click; Esc drops" + (why.isEmpty() ? ""
                    : ". " + why);
            case CUT -> "Click on an edge: cuts all round; Ctrl leaves the grid, Esc drops"
                    + (why.isEmpty() ? "" : ". " + why);
            case NONE -> "1 2 3 corners, edges, faces; G R S move, E pulls out, I insets, K cuts, X deletes, F fills, "
                    + "M merges; Tab closes";
        };
    }

    // ---- The mesh ----

    private MapDocument.Item item() {
        return map.tree().item(number);
    }

    private static LevelShape readable(MapDocument.Item item) {
        return LevelShape.read(MapDocument.value(item.json(), MapDocument.SHAPE), item.name(), new ArrayList<>());
    }

    static ShapeMesh meshOf(MapDocument.Item item) {
        LevelShape shape = readable(item);
        return shape == null ? null : ShapeMesh.read(shape.toMesh().write());
    }

    ShapeMesh mesh() {
        JsonValue json = MapDocument.value(item().json(), MapDocument.SHAPE);
        if (json != readOf) {
            ShapeMesh now = meshOf(item());
            if (now != null) {
                read = now;
            }
            readOf = json;
        }
        return read;
    }

    private void place() {
        world.transforms().getWorldMatrix(map.entity(number), place);
        back.set(place).inv();
    }

    private void choose(Set<Integer> corners, Set<Long> edges, Set<Integer> faces) {
        List<Integer> c = List.copyOf(corners);
        List<Long> e = List.copyOf(edges);
        List<Integer> f = List.copyOf(faces);
        this.corners.clear();
        this.corners.addAll(c);
        this.edges.clear();
        this.edges.addAll(e);
        this.faces.clear();
        this.faces.addAll(f);
    }

    private void choose(ShapeMesh.Result of) {
        Set<Long> e = new LinkedHashSet<>();
        of.mesh().edges().keySet().stream().filter(each -> of.corners().contains(ShapeMesh.first(each))
                && of.corners().contains(ShapeMesh.second(each))).forEach(e::add);
        choose(of.corners(), e, of.faces());
    }

    private Set<Integer> chosenCorners() {
        Set<Integer> out = new LinkedHashSet<>();
        switch (mode) {
            case CORNERS -> out.addAll(corners);
            case EDGES -> edges.forEach(e -> {
                out.add(ShapeMesh.first(e));
                out.add(ShapeMesh.second(e));
            });
            case FACES -> out.addAll(mesh().cornersOf(faces));
        }
        return out;
    }

    /** The chosen faces; of corners and edges those that have all of theirs chosen. */
    private Set<Integer> chosenFaces() {
        if (mode == Mode.FACES) {
            return new LinkedHashSet<>(faces);
        }
        Set<Integer> now = chosenCorners();
        Set<Integer> out = new LinkedHashSet<>();
        for (int i = 0; i < mesh().faces.length; i++) {
            if (now.containsAll(mesh().cornersOf(List.of(i)))) {
                out.add(i);
            }
        }
        return out;
    }

    // ---- Choosing ----

    void all(boolean on) {
        if (!on) {
            choose(Set.of(), Set.of(), Set.of());
            return;
        }
        Set<Integer> c = new LinkedHashSet<>();
        Set<Integer> f = new LinkedHashSet<>();
        for (int i = 0; i < mesh().points.length; i++) {
            c.add(i);
        }
        for (int i = 0; i < mesh().faces.length; i++) {
            f.add(i);
        }
        choose(c, mesh().edges().keySet(), f);
    }

    /** A click in the scene. */
    void pick(TransformTool.View view, float x, float y, boolean also) {
        place();
        Ray ray = view.ray(x, y);
        Object found = switch (mode) {
            case CORNERS -> corner(view, ray, x, y);
            case EDGES -> edge(view, ray, x, y);
            case FACES -> {
                int f = face(ray);
                yield f < 0 ? null : f;
            }
        };
        if (!also) {
            choose(Set.of(), Set.of(), Set.of());
        }
        if (found == null) {
            return;
        }
        if (found instanceof Long e) {
            toggle(edges, e);
        } else if (mode == Mode.FACES) {
            toggle(faces, (Integer) found);
        } else {
            toggle(corners, (Integer) found);
        }
    }

    private static <T> void toggle(Set<T> set, T value) {
        if (!set.remove(value)) {
            set.add(value);
        }
    }

    /** The nearest face on a ray in the world, or -1. */
    private int face(Ray ray) {
        return face(mesh(), back, place, ray, new float[1]);
    }

    /** @param distance is set to how far the hit is in the world */
    static int face(ShapeMesh mesh, Matrix4 back, Matrix4 place, Ray ray, float[] distance) {
        Ray local = new Ray().set(ray).mul(back);
        int best = -1;
        distance[0] = Float.MAX_VALUE;
        Vector3 at = new Vector3();
        for (int f = 0; f < mesh.faces.length; f++) {
            int[] t = mesh.triangles(f);
            for (int i = 0; i + 2 < t.length; i += 3) {
                if (Intersector.intersectRayTriangle(local, mesh.points[t[i]], mesh.points[t[i + 1]],
                        mesh.points[t[i + 2]], at)) {
                    float far = at.mul(place).dst(ray.origin);
                    if (far < distance[0]) {
                        distance[0] = far;
                        best = f;
                    }
                }
            }
        }
        return best;
    }

    private Vector3 inWorld(int corner) {
        return new Vector3(mesh().points[corner]).mul(place);
    }

    /** Whether nothing of the shape itself is in front of a point. */
    private boolean isSeen(TransformTool.View view, Vector3 point) {
        Vector2 at = view.onScreen(point);
        Ray ray = view.ray(at.x, at.y);
        float[] first = new float[1];
        return face(mesh(), back, place, ray, first) < 0
                || first[0] > point.dst(ray.origin) - 0.01f - first[0] * 1e-3f;
    }

    private Integer corner(TransformTool.View view, Ray ray, float x, float y) {
        Integer best = null;
        float least = NEAR_CORNER;
        for (int i = 0; i < mesh().points.length; i++) {
            Vector3 at = inWorld(i);
            float far = view.onScreen(at).dst(x, y);
            if (far < least && isInFront(view, ray, at) && isSeen(view, at)) {
                least = far;
                best = i;
            }
        }
        return best;
    }

    private static boolean isInFront(TransformTool.View view, Ray ray, Vector3 at) {
        return view.direction().dot(new Vector3(at).sub(ray.origin)) > 0f;
    }

    private Long edge(TransformTool.View view, Ray ray, float x, float y) {
        Long best = null;
        float least = NEAR_EDGE;
        for (long e : mesh().edges().keySet()) {
            Vector3 a = inWorld(ShapeMesh.first(e));
            Vector3 b = inWorld(ShapeMesh.second(e));
            if (!isInFront(view, ray, a) || !isInFront(view, ray, b)) {
                continue;
            }
            Vector2 from = new Vector2(view.onScreen(a));
            Vector2 to = new Vector2(view.onScreen(b));
            float part = part(from, to, x, y);
            float far = new Vector2(from).lerp(to, part).dst(x, y);
            if (far < least && isSeen(view, new Vector3(a).lerp(b, part))) {
                least = far;
                best = e;
            }
        }
        return best;
    }

    /** How far along a line of the screen the point nearest to another is, 0 to 1. */
    private static float part(Vector2 from, Vector2 to, float x, float y) {
        Vector2 along = new Vector2(to).sub(from);
        float square = along.len2();
        return square == 0f ? 0f : Math.max(0f, Math.min(1f, new Vector2(x, y).sub(from).dot(along) / square));
    }

    /** What a box on the screen has touched or holds. */
    void take(BoxSelect box, boolean add, boolean remove) {
        place();
        Set<Integer> c = new LinkedHashSet<>();
        for (int i = 0; i < mesh().points.length; i++) {
            if (box.contains(inWorld(i))) {
                c.add(i);
            }
        }
        Set<Long> e = new LinkedHashSet<>();
        for (long each : mesh().edges().keySet()) {
            if (box.contains(inWorld(ShapeMesh.first(each)).lerp(inWorld(ShapeMesh.second(each)), 0.5f))) {
                e.add(each);
            }
        }
        Set<Integer> f = new LinkedHashSet<>();
        for (int i = 0; i < mesh().faces.length; i++) {
            if (box.contains(mesh().middle(mesh().cornersOf(List.of(i))).mul(place))) {
                f.add(i);
            }
        }
        if (remove) {
            corners.removeAll(c);
            edges.removeAll(e);
            faces.removeAll(f);
        } else if (add) {
            corners.addAll(c);
            edges.addAll(e);
            faces.addAll(f);
        } else {
            choose(c, e, f);
        }
    }

    // ---- Moving (SceneTools) ----

    /** Where what is chosen is before it is moved, or null when nothing is. @param pull faces are pulled out */
    SceneTools.Start start(boolean pull) {
        Set<Integer> now = pull ? mesh().cornersOf(chosenFaces()) : chosenCorners();
        if (now.isEmpty()) {
            if (pull) {
                tell("Choose faces first (3)");
            }
            return null;
        }
        place();
        extruding = pull;
        last = null;
        Vector3 middle = mesh().middle(now).mul(place);
        Set<Integer> of = chosenFaces();
        Quaternion own = new Quaternion();
        if (of.isEmpty()) {
            place.getRotation(own, true);
        } else {   // its Y is the way the faces look
            Vector3 up = mesh().way(of).rot(place).nor();
            Vector3 side = new Vector3(Math.abs(up.y) > 0.9f ? Vector3.X : Vector3.Y).crs(up).nor();
            own.setFromMatrix(new Matrix4().set(side, up, new Vector3(side).crs(up), Vector3.Zero)).conjugate();
        }
        return new SceneTools.Start(middle, own, new Vector3(middle));
    }

    /** The map with what is chosen moved from where it was in {@code state}. */
    MapDocument.State moved(MapDocument.State state, PoseChange change) {
        MapDocument.Item item = state.item(number);
        ShapeMesh mesh = meshOf(item);
        try {
            if (extruding) {
                if (change.move().len() < 1e-3f) {
                    last = null;
                    return state;
                }
                Vector3 by = new Vector3(change.move()).rot(back);
                last = mesh.extruded(chosenFaces(mesh), by);
            } else {
                Map<Integer, Vector3> to = new HashMap<>();
                Transform t = new Transform();
                for (int c : cornersIn(mesh)) {
                    t.position.set(mesh.points[c]).mul(place);
                    change.applyTo(t);
                    to.put(c, new Vector3(t.position).mul(back));
                }
                last = mesh.moved(to, mode == Mode.FACES ? faces : Set.of());
            }
            why = "";
        } catch (IllegalArgumentException e) {
            why = e.getMessage();
            return last == null ? state : written(state, item, last.mesh());
        }
        return written(state, item, last.mesh());
    }

    private Set<Integer> cornersIn(ShapeMesh mesh) {
        if (mode != Mode.FACES) {
            return chosenCorners();
        }
        return mesh.cornersOf(faces);
    }

    private Set<Integer> chosenFaces(ShapeMesh mesh) {
        if (mode == Mode.FACES) {
            return faces;
        }
        Set<Integer> now = chosenCorners();
        Set<Integer> out = new LinkedHashSet<>();
        for (int i = 0; i < mesh.faces.length; i++) {
            if (now.containsAll(mesh.cornersOf(List.of(i)))) {
                out.add(i);
            }
        }
        return out;
    }

    /** The move is over. */
    void moved(boolean keep) {
        if (keep && last != null) {
            choose(last);
            tellOnce();
        }
        if (keep && !why.isEmpty()) {
            tell(why);
        }
        why = "";
        extruding = false;
        last = null;
    }

    private static MapDocument.State written(MapDocument.State state, MapDocument.Item item, ShapeMesh mesh) {
        return state.with(item.with(MapDocument.SHAPE, mesh.write()));
    }

    // ---- The other operations ----

    void delete() {
        ShapeMesh mesh = mesh();
        run("Delete faces", m -> m.without(mode == Mode.FACES ? faces : mode == Mode.EDGES
                ? mesh.facesAt(Set.of(), edges) : mesh.facesAt(corners, Set.of())));
    }

    void fill() {
        run("Fill", m -> m.filled(chosenCorners()));
    }

    void merge() {
        run("Merge corners", m -> m.merged(chosenCorners()));
    }

    void split() {
        run("Split faces", m -> m.split(chosenFaces()));
    }

    void flip() {
        run("Flip faces", m -> m.flipped(chosenFaces()));
    }

    void paint(String material) {
        run("Paint faces", m -> m.painted(chosenFaces(), material));
    }

    void startInset() {
        if (chosenFaces().isEmpty()) {
            tell("Choose faces first (3)");
            return;
        }
        adjust = Adjust.INSET;
        pulledFrom = ImGui.getMousePosX();
        typed.setLength(0);
    }

    void startCut() {
        adjust = Adjust.CUT;
        typed.setLength(0);
    }

    private void run(String label, Function<ShapeMesh, ShapeMesh.Result> operation) {
        try {
            take(label, operation.apply(mesh()));
        } catch (IllegalArgumentException e) {
            tell(e.getMessage());
        }
    }

    private void take(String label, ShapeMesh.Result result) {
        MapDocument.Item item = item();
        changes.change("mesh " + steps++, label + " of " + item.name(),
                state -> written(state, item, result.mesh()));
        choose(result);
        tellOnce();
    }

    private void tellOnce() {
        if (!told && !item().text(MapDocument.SHAPE).equals("mesh")) {
            return;
        }
        if (!told) {
            told = true;
            Log.get("editor").info(item().name() + " is a free mesh now: its corners count, not its measures. "
                    + "Undo brings them back");
        }
    }

    private static void tell(String text) {
        Log.get("editor").warn(text);
    }

    /** The mouse and keys while a measure is given; once per frame. @return whether the click was for it */
    boolean frame(boolean inView, TransformTool.View view, float x, float y, float grid) {
        wouldBe = null;
        if (adjust == Adjust.NONE) {
            return false;
        }
        if (SceneTools.pressed(Input.Keys.ESCAPE) || ImGui.isMouseClicked(1)) {
            leave();
            return true;
        }
        place();
        for (int i = 0; i < 10; i++) {
            if (SceneTools.pressed(Input.Keys.NUM_0 + i) || SceneTools.pressed(Input.Keys.NUMPAD_0 + i)) {
                typed.append(i);
            }
        }
        if ((SceneTools.pressed(Input.Keys.PERIOD) || SceneTools.pressed(Input.Keys.NUMPAD_DOT))
                && typed.indexOf(".") < 0) {
            typed.append('.');
        }
        if (SceneTools.pressed(Input.Keys.BACKSPACE)) {
            typed.setLength(Math.max(0, typed.length() - 1));
        }
        why = "";
        String text = "";
        try {
            if (adjust == Adjust.INSET) {
                float by = Math.max(0f, (ImGui.getMousePosX() - pulledFrom) * METRES_PER_PIXEL);
                float step = grid > 0f ? 0.05f : 0f;
                by = number(step > 0f ? Math.max(step, Math.round(by / step) * step) : by);
                text = String.format(Locale.ROOT, "%.2f m", by);
                wouldBe = mesh().inset(chosenFaces(), by);
            } else if (inView) {
                Long edge = edge(view, view.ray(x, y), x, y);
                if (edge != null) {
                    Vector3 a = inWorld(ShapeMesh.first(edge));
                    Vector3 b = inWorld(ShapeMesh.second(edge));
                    float length = a.dst(b);
                    float at = ShapeHandles.nearest(a, new Vector3(b).sub(a).scl(1f / length), view.ray(x, y));
                    at = number(grid > 0f ? Math.round(at / grid) * grid : at);
                    text = String.format(Locale.ROOT, "%.2f of %.2f m", at, length);
                    wouldBe = mesh().cut(edge, at / length);
                }
            }
        } catch (IllegalArgumentException e) {
            why = e.getMessage();
        }
        if (!text.isEmpty()) {
            Greybox.label(text);
        }
        boolean enter = SceneTools.pressed(Input.Keys.ENTER) || SceneTools.pressed(Input.Keys.NUMPAD_ENTER);
        if (enter || inView && ImGui.isMouseClicked(0)) {
            ShapeMesh.Result result = wouldBe;
            String label = adjust == Adjust.INSET ? "Inset faces" : "Cut";
            if (result != null) {
                leave();
                if (label.equals("Cut")) {
                    mode = Mode.EDGES;
                }
                take(label, result);
            } else if (!why.isEmpty()) {
                tell(why);
            }
        }
        return true;
    }

    private float number(float pointed) {
        if (typed.length() == 0 || typed.toString().equals(".")) {
            return pointed;
        }
        return Float.parseFloat(typed.toString());
    }

    private void leave() {
        adjust = Adjust.NONE;
        wouldBe = null;
        why = "";
        leftFrame = Gdx.graphics.getFrameId();
    }

    // ---- What the view shows ----

    void shapes(DebugOverlay debug, Vector3 camera) {
        if (!isOpen()) {
            return;
        }
        place();
        ShapeMesh mesh = mesh();
        boolean moving = last != null;
        Set<Integer> f = moving ? last.faces() : chosenFaces();
        Set<Integer> c = moving ? last.corners() : chosenCorners();
        Set<Long> lines = new LinkedHashSet<>();
        for (int face : f) {
            if (face < mesh.faces.length) {
                int[] of = mesh.faces[face];
                for (int i = 0; i < of.length; i++) {
                    lines.add(ShapeMesh.edge(of[i], of[(i + 1) % of.length]));
                }
                Vector3 middle = mesh.middle(mesh.cornersOf(List.of(face))).mul(place);
                debug.sphere(middle.x, middle.y, middle.z, camera.dst(middle) * 0.004f, CHOSEN);
            }
        }
        if (mode == Mode.EDGES && !moving) {
            lines.addAll(edges);
        }
        for (long e : mesh.edges().keySet()) {
            line(debug, mesh, e, lines.contains(e) ? CHOSEN : EDGE);
        }
        if (mode == Mode.CORNERS) {
            for (int i = 0; i < mesh.points.length; i++) {
                Vector3 at = new Vector3(mesh.points[i]).mul(place);
                debug.sphere(at.x, at.y, at.z, camera.dst(at) * 0.005f, c.contains(i) ? CHOSEN : EDGE);
            }
        }
        if (wouldBe != null) {
            Set<Integer> now = wouldBe.corners();
            for (long e : wouldBe.mesh().edges().keySet()) {
                if (now.contains(ShapeMesh.first(e)) && now.contains(ShapeMesh.second(e))) {
                    line(debug, wouldBe.mesh(), e, WOULD_BE);
                }
            }
        }
    }

    private void line(DebugOverlay debug, ShapeMesh mesh, long edge, Color colour) {
        Vector3 a = new Vector3(mesh.points[ShapeMesh.first(edge)]).mul(place);
        Vector3 b = new Vector3(mesh.points[ShapeMesh.second(edge)]).mul(place);
        debug.line(a.x, a.y, a.z, b.x, b.y, b.z, colour);
    }

    /** For looking at what is chosen. */
    boolean bounds(BoundingBox out) {
        Set<Integer> now = chosenCorners();
        if (now.isEmpty()) {
            return false;
        }
        place();
        out.inf();
        now.forEach(c -> out.ext(inWorld(c)));
        return true;
    }

    /** What is chosen, for the panel. */
    String text() {
        ShapeMesh mesh = mesh();
        return switch (mode) {
            case CORNERS -> corners.size() + " of " + mesh.points.length + " corners";
            case EDGES -> edges.size() + " of " + mesh.edges().size() + " edges";
            case FACES -> faces.size() + " of " + mesh.faces.length + " faces";
        } + (mesh.isOpen() ? "; it has holes and is solid by its faces" : "");
    }

    boolean hasFaces() {
        return !chosenFaces().isEmpty();
    }

    /** For the scripted checks: chooses the faces that look this way. */
    void chooseLooking(float x, float y, float z) {
        mode = Mode.FACES;
        Set<Integer> f = new LinkedHashSet<>();
        for (int i = 0; i < mesh().faces.length; i++) {
            if (mesh().normal(i).nor().dst(x, y, z) < 0.01f) {
                f.add(i);
            }
        }
        choose(Set.of(), Set.of(), f);
    }
}
