package dev.ember3d.editor;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.app.EngineContext;
import dev.ember3d.core.Log;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.devtools.internal.EmbeddedTools;
import dev.ember3d.devtools.internal.MapExtra;
import dev.ember3d.devtools.internal.Tones;
import dev.ember3d.nav.NavFilter;
import dev.ember3d.nav.NavInput;
import dev.ember3d.nav.NavLinkKind;
import dev.ember3d.nav.NavLinkRules;
import dev.ember3d.nav.NavMesh;
import dev.ember3d.nav.NavMeshBuilder;
import dev.ember3d.nav.NavMeshBytes;
import dev.ember3d.nav.NavMeshDrawing;
import dev.ember3d.nav.NavMeshPath;
import dev.ember3d.nav.NavMeshSettings;
import dev.ember3d.nav.NavQuery;
import imgui.ImGui;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * The Navigation panel (F3-117): builds the navmesh of the open map on a thread, shows it, bakes it for the game, says
 * when a baked one is out of date, places links by both ends, and tries ways between two clicked points.
 */
final class NavPanel implements MapExtra {

    static final String NAME = "Navigation";
    private static final Log LOG = Log.get("editor");
    private static final Color LINK = new Color(1f, 0.6f, 0.1f, 1f);
    private static final Color WAY = new Color(0.2f, 1f, 0.4f, 1f);
    private static final Color STOPS = new Color(1f, 0.3f, 0.2f, 1f);
    private static final float ABOVE = 0.12f;
    private static final int LINK_STEPS = 10;

    /** Whether a map's baked mesh fits it. */
    enum Baked { NONE, CURRENT, OLD }

    private final Consumer<Runnable> run;
    private GameHost host;
    private Path assets;
    private String map;              // the one that all here is of
    private String path;
    private NavMeshSettings settings = new NavMeshSettings();
    private String problem;
    private String told = "";
    private Thread builder;
    private volatile Built done;     // by the thread
    private boolean bakeThen;
    private NavInput input;
    private NavMesh mesh;
    private Object builtOf;          // the map as it was then
    private Baked baked = Baked.NONE;
    private Object checked;          // the map that baked was found out with
    private boolean shown = true;
    private NavLinkKind kind = NavLinkKind.JUMP;
    private boolean bothWays;
    private NavQuery query;
    private final NavMeshPath way = new NavMeshPath();
    private Vector3 from;
    private Vector3 to;

    private record Built(NavMesh mesh, NavInput input, Object state, String map, long millis, String problem) {
    }

    /** @param run runs what a button stands for, outside of ImGui's frame, inside the project */
    NavPanel(Consumer<Runnable> run) {
        this.run = run;
    }

    /** Each frame, inside the project; null without a map that is edited. */
    void follow(GameHost now, Path assetsDir, boolean open) {
        String id = now == null || !now.tools().editing() ? null : now.tools().openId();
        String its = id == null || !now.tools().showsMap() ? null : now.tools().assetPath(id);
        if (now != host || (NavFiles.isMap(its) ? !id.equals(map) : map != null)) {
            clear();
            host = now;
            assets = assetsDir;
            map = NavFiles.isMap(its) ? id : null;
            path = map == null ? null : its;
            if (map != null) {
                readSettings();
            }
        }
        if (host != null) {
            host.tools().extra(open && map != null ? this : null);
        }
        if (map == null) {
            return;
        }
        if (open && !host.tools().unsaved() && host.tools().mapState() != checked) {
            check();
        }
        Built made = done;
        if (made != null) {
            done = null;
            builder = null;
            take(made);
        }
    }

    private void readSettings() {
        settings = new NavMeshSettings();
        try {
            NavMeshSettings its = NavFiles.settings(assets, map, path);
            settings = its == null ? settings : its;
        } catch (IOException | RuntimeException e) {
            problem = NavFiles.BAKE + ": " + e.getMessage();
        }
    }

    void clear() {
        if (mesh != null) {
            mesh.dispose();
        }
        mesh = null;
        input = null;
        query = null;
        builtOf = null;
        checked = null;
        baked = Baked.NONE;
        problem = null;
        told = "";
        from = null;
        to = null;
        way.clear();
        bakeThen = false;
        map = null;
    }

    Baked baked() {
        return baked;
    }

    boolean isBuilding() {
        return builder != null;
    }

    NavMesh mesh() {
        return mesh;
    }

    NavMeshPath way() {
        return way;
    }

    NavMeshSettings settings() {
        return settings;
    }

    String problem() {
        return problem;
    }

    /** Finds out whether the baked mesh is that of the saved map. */
    private void check() {
        checked = host.tools().mapState();
        String text = host.tools().mapText();
        Path file = assets.resolve(NavFiles.navmesh(path));
        baked = Baked.NONE;
        if (!Files.isRegularFile(file)) {
            return;
        }
        try {
            NavInput now = NavFiles.input(context().assets(), context().events(), map, text);
            NavMesh its = NavMeshBytes.readBaked(Files.readAllBytes(file), settings, now);
            baked = its == null ? Baked.OLD : Baked.CURRENT;
            if (its != null && mesh == null) {
                show(its, now, checked);
            } else if (its != null) {
                its.dispose();
            }
        } catch (IOException | RuntimeException e) {
            problem = e.getMessage();
            baked = Baked.OLD;
        }
    }

    private EngineContext context() {
        return host.game().context();
    }

    /** Builds from the map as it is now, saved or not. */
    void build(boolean thenBake) {
        if (builder != null || map == null) {
            return;
        }
        problem = null;
        bakeThen = thenBake;
        String text = host.tools().mapText();
        Object state = host.tools().mapState();
        String its = map;
        NavMeshSettings used = settings.copy();
        long begin = System.nanoTime();
        NavInput now;
        NavMeshBuilder of;
        try {
            now = NavFiles.input(context().assets(), context().events(), map, text);
            of = new NavMeshBuilder(used);
        } catch (RuntimeException e) {
            problem = e.getMessage();
            return;
        }
        builder = new Thread(() -> {
            NavMesh made = null;
            String wrong = null;
            try {
                made = of.build(now);
            } catch (RuntimeException | OutOfMemoryError e) {
                wrong = e.getMessage() == null ? e.toString() : e.getMessage();
            }
            done = new Built(made, now, state, its, (System.nanoTime() - begin) / 1_000_000L, wrong);
        }, "navmesh");
        builder.setDaemon(true);
        builder.start();
    }

    private void take(Built made) {
        if (!made.map().equals(map)) {   // another map was opened meanwhile
            if (made.mesh() != null) {
                made.mesh().dispose();
            }
            return;
        }
        if (made.mesh() == null) {
            problem = made.problem();
            return;
        }
        show(made.mesh(), made.input(), made.state());
        told = String.format(Locale.ROOT, "%d polygons of %d triangles, %.1f s", mesh.polygonCount(),
                input.triangleCount(), made.millis() / 1000f);
        if (mesh.polygonCount() == 0) {
            problem = "Nothing to walk on: floors need a collider, or a tile map or terrain";
        }
        if (bakeThen) {
            bakeThen = false;
            bake();
        }
    }

    private void show(NavMesh next, NavInput of, Object state) {
        if (mesh != null) {
            mesh.dispose();
        }
        mesh = next;
        input = of;
        builtOf = state;
        query = new NavQuery(mesh);
        findWay();
    }

    private void bake() {
        try {
            String to = NavFiles.bake(assets, map, path, mesh, input, settings);
            baked = Baked.CURRENT;
            checked = builtOf;
            told += ", baked";
            LOG.info("Baked " + to);
        } catch (IOException | RuntimeException e) {
            problem = "Cannot bake: " + e.getMessage();
        }
    }

    // ---- Links and ways ----

    void newLink() {
        host.tools().askPoint("Click where the link begins", start -> host.tools().askPoint(
                "Click where the link ends", end -> addLink(start, end)));
    }

    void addLink(Vector3 start, Vector3 end) {
        host.tools().addMarker("link", start, NavFiles.link(kind, bothWays, new Vector3(),
                new Vector3(end).sub(start)));
    }

    void moveEnd(int number, String which) {
        host.tools().askPoint("Click where the link " + (which.equals("start") ? "begins" : "ends"), at ->
                host.tools().marked(NavFiles.LINK).stream().filter(m -> m.number() == number).findFirst().ifPresent(m ->
                        host.tools().setProperties(number, "Move the " + which + " of " + m.name(),
                                NavFiles.withEnd(m.properties(), which, at, m.pose()))));
    }

    void testWay() {
        host.tools().askPoint("Click where the way begins", a -> host.tools().askPoint("Click where it leads",
                b -> testWay(a, b)));
    }

    void testWay(Vector3 a, Vector3 b) {
        from = a;
        to = b;
        findWay();
    }

    private void findWay() {
        way.clear();
        if (from != null && query != null) {
            query.findPath(from, to, new NavFilter(), way);
        }
    }

    @Override
    public void shapes(DebugOverlay debug) {
        if (mesh != null && shown) {
            NavMeshDrawing.draw(mesh, debug, true, false);
            NavMeshDrawing.drawFoundLinks(mesh, debug);
        }
        for (Marked each : host.tools().marked(NavFiles.LINK)) {
            Vector3 a = NavFiles.end(each.properties(), "start", each.pose());
            Vector3 b = NavFiles.end(each.properties(), "end", each.pose());
            if (a != null && b != null) {
                arc(debug, a, b);
            }
        }
        if (from != null) {
            debug.sphere(from.x, from.y, from.z, 0.2f, WAY);
            debug.sphere(to.x, to.y, to.z, 0.2f, way.size() == 0 || way.partial() ? STOPS : WAY);
        }
        Vector3 a = new Vector3();
        Vector3 b = new Vector3();
        for (int i = 1; i < way.size(); i++) {
            way.corner(i - 1, a);
            way.corner(i, b);
            debug.line(a.x, a.y + ABOVE, a.z, b.x, b.y + ABOVE, b.z, way.partial() ? STOPS : WAY);
        }
    }

    private static void arc(DebugOverlay debug, Vector3 a, Vector3 b) {
        float high = 0.3f + a.dst(b) * 0.2f;
        Vector3 last = new Vector3(a);
        Vector3 now = new Vector3();
        for (int i = 1; i <= LINK_STEPS; i++) {
            float t = (float) i / LINK_STEPS;
            now.set(a).lerp(b, t).add(0f, high * 4f * t * (1f - t), 0f);
            debug.line(last.x, last.y, last.z, now.x, now.y, now.z, LINK);
            last.set(now);
        }
        debug.sphere(a.x, a.y, a.z, 0.12f, LINK);
        debug.sphere(b.x, b.y, b.z, 0.2f, LINK);
    }

    // ---- The panel ----

    void draw() {
        if (map == null) {
            ImGui.textWrapped("Open a map to build the navmesh on which characters find their way.");
            return;
        }
        EmbeddedTools tools = host.tools();
        boolean unsaved = tools.unsaved();
        ImGui.text(map);
        ImGui.sameLine();
        switch (unsaved && baked == Baked.CURRENT ? Baked.OLD : baked) {
            case NONE -> ImGui.textDisabled("not baked");
            case CURRENT -> Tones.GOOD.text("baked");
            case OLD -> Tones.WARNING.text("the baked mesh is out of date");
        }
        boolean busy = builder != null;
        ImGui.beginDisabled(busy);
        if (ImGui.button(busy ? "Building..." : "Build")) {
            run.accept(() -> build(false));
        }
        ImGui.setItemTooltip("Makes the mesh of the map as it is now, and shows it");
        ImGui.sameLine();
        ImGui.beginDisabled(unsaved);
        if (ImGui.button("Bake")) {
            run.accept(() -> build(true));
        }
        ImGui.endDisabled();
        ImGui.endDisabled();
        ImGui.setItemTooltip(unsaved ? "Save the map first" : "Builds it and writes " + NavFiles.navmesh(path)
                + " for the game");
        ImGui.sameLine();
        if (ImGui.checkbox("Show", shown)) {
            shown = !shown;
        }
        if (problem != null) {
            Tones.PROBLEM.push();
            ImGui.textWrapped(problem);
            ImGui.popStyleColor();
        }
        if (mesh != null) {
            ImGui.textDisabled(tools.mapState() == builtOf ? told : told + "; the map has changed since");
        }
        ways();
        links(tools);
        if (ImGui.collapsingHeader("Who walks, and how fine")) {
            walker();
        }
    }

    private void ways() {
        ImGui.separatorText("Test a way");
        ImGui.beginDisabled(mesh == null);
        if (ImGui.button("Click two points")) {
            run.accept(this::testWay);
        }
        ImGui.endDisabled();
        if (from != null) {
            ImGui.sameLine();
            if (ImGui.button("Clear")) {
                from = null;
                way.clear();
            }
        }
        if (from != null) {
            ImGui.text(way.size() == 0 ? "No way" : way.partial() ? "No way there; the nearest place is shown"
                    : String.format(Locale.ROOT, "%.1f m, %d corners", way.length(), way.size()));
        }
    }

    private void links(EmbeddedTools tools) {
        ImGui.separatorText("Links: jumps, drops, ladders");
        ImGui.setNextItemWidth(110f);
        if (ImGui.beginCombo("##kind", word(kind))) {
            for (NavLinkKind each : NavLinkKind.values()) {
                if (ImGui.selectable(word(each), each == kind)) {
                    kind = each;
                }
            }
            ImGui.endCombo();
        }
        ImGui.sameLine();
        if (ImGui.checkbox("both ways", bothWays)) {
            bothWays = !bothWays;
        }
        ImGui.sameLine();
        if (ImGui.button("New link")) {
            run.accept(this::newLink);
        }
        ImGui.setItemTooltip("Click both ends in the scene");
        List<Marked> all = tools.marked(NavFiles.LINK);
        for (Marked each : all) {
            ImGui.pushID(each.number());
            if (ImGui.selectable(each.name() + ": " + each.properties().getString("kind", "jump")
                    + (each.properties().getBoolean("bothWays", false) ? ", both ways" : ""), false, 0, 170f, 0f)) {
                run.accept(() -> tools.selectObject(each.name()));
            }
            ImGui.sameLine();
            if (ImGui.smallButton("start")) {
                run.accept(() -> moveEnd(each.number(), "start"));
            }
            ImGui.setItemTooltip("Click where it begins");
            ImGui.sameLine();
            if (ImGui.smallButton("end")) {
                run.accept(() -> moveEnd(each.number(), "end"));
            }
            ImGui.setItemTooltip("Click where it ends");
            ImGui.popID();
        }
        if (all.isEmpty()) {
            ImGui.textDisabled("none in this map");
        }
        found();
    }

    private void found() {
        if (ImGui.checkbox("Find jumps and drops", settings.links != null)) {
            settings.links = settings.links == null ? new NavLinkRules() : null;
        }
        ImGui.setItemTooltip("Build then looks for places to jump or drop from, and shows them in pink. "
                + "Your own links win over them");
        if (settings.links == null) {
            return;
        }
        ImGui.pushItemWidth(120f);
        settings.links.maxDrop = number("deepest drop", settings.links.maxDrop, settings.agentClimb, 20f,
                "How far down a walker may drop, in metres");
        settings.links.maxJump = number("widest gap", settings.links.maxJump, 0f, 10f,
                "From rim to rim, in metres. The walker's jump must reach about 1.4 m further");
        settings.links.maxRise = number("highest jump", settings.links.maxRise, 0f, 5f,
                "How much higher the far side may be, in metres");
        ImGui.popItemWidth();
    }

    private static String word(NavLinkKind kind) {
        return kind.name().toLowerCase(Locale.ROOT);
    }

    private void walker() {
        ImGui.pushItemWidth(120f);
        settings.agentRadius = number("radius", settings.agentRadius, 0.1f, 3f, "How wide the walker is, in metres");
        settings.agentHeight = number("height", settings.agentHeight, 0.5f, 5f, "How much room it needs above");
        settings.agentClimb = number("step", settings.agentClimb, 0f, 2f,
                "How high a step it takes; for stairs, at least twice the height of one of their steps");
        settings.agentMaxSlope = number("slope", settings.agentMaxSlope, 5f, 80f, "Steepest ground, in degrees");
        settings.cellSize = number("cell", settings.cellSize, 0.05f, 1f,
                "Finer cells follow narrow doors better and take longer");
        settings.cellHeight = number("cell height", settings.cellHeight, 0.05f, 1f, "About half the step at most");
        settings.tileSize = number("tile", settings.tileSize, 0f, 128f, "Tiles that can be built again one by one "
                + "while playing; 0 makes one piece");
        ImGui.popItemWidth();
        ImGui.textDisabled("Written with Bake to " + NavFiles.BAKE);
    }

    private static float number(String label, float now, float least, float most, String help) {
        float[] v = {now};
        ImGui.dragFloat(label, v, 0.01f, least, most, "%.2f");
        ImGui.setItemTooltip(help);
        return Math.max(least, Math.min(most, Math.round(v[0] * 100f) / 100f));
    }
}
