package dev.ember3d.devtools.internal;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.math.collision.Ray;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.camera.OrbitCamera;
import dev.ember3d.camera.TopDownCamera;
import dev.ember3d.data.ComponentDrawing;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import com.badlogic.gdx.utils.FloatArray;
import dev.ember3d.collision.Collision;
import dev.ember3d.collision.Collider;
import dev.ember3d.render.DirectionalLight;
import dev.ember3d.render.Lighting;
import dev.ember3d.render.Material;
import dev.ember3d.render.Model;
import dev.ember3d.render.PickHit;
import dev.ember3d.render.PointLight;
import dev.ember3d.render.PostEffect;
import dev.ember3d.render.PostEffects;
import dev.ember3d.render.Renderer;
import dev.ember3d.render.SeeThroughWindow;
import dev.ember3d.render.SpotLight;
import imgui.ImGui;
import imgui.flag.ImGuiCond;
import imgui.type.ImInt;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The render panels and tools of the dev tools (F3-020): Ctrl + click picking, the debug draw options, and the
 * Camera, Lighting and Shaders panels. Render thread only; dev builds only, so allocation is fine here.
 */
final class RenderPanels {

    private static final Color SELECTION = new Color(1f, 0.9f, 0.1f, 1f);
    private static final Color BOUNDS = new Color(0.4f, 0.9f, 1f, 1f);
    private static final Color LIGHT = new Color(1f, 0.8f, 0.4f, 1f);
    private static final Color COLLIDER = new Color(0.3f, 1f, 0.4f, 1f);
    private static final Color TRIGGER = new Color(1f, 0.8f, 0.2f, 1f);
    private final FloatArray outline = new FloatArray();
    private final float[] heights = new float[2];
    /** Width of edit fields, so their labels fit beside them. */
    private static final float FIELD_WIDTH = 170f;

    private final DevState state;
    private final Ray ray = new Ray();
    private final PickHit hit = new PickHit();
    private final BoundingBox box = new BoundingBox();
    private final Matrix4 matrix = new Matrix4();
    private final Vector3 position = new Vector3();
    private final Vector3 direction = new Vector3();
    private final IntArray ids = new IntArray();
    private final List<String> lines = new ArrayList<>();
    private final Color color = new Color();
    private final ImInt intValue = new ImInt();
    private final float[] f1 = new float[1];
    private final float[] f3 = new float[3];
    private final float[] f4 = new float[4];
    private final EnvironmentPanel environment = new EnvironmentPanel();

    RenderPanels(DevState state) {
        this.state = state;
    }

    // ---- Picking and debug shapes (every frame the tools are shown) ----

    /** Ctrl + left click in the world (not on a panel) selects the model under the mouse; on nothing, clears it. */
    void pick() {
        Renderer renderer = state.renderer;
        World world = state.world();
        boolean ctrl = Gdx.input.isKeyPressed(Input.Keys.CONTROL_LEFT)
                || Gdx.input.isKeyPressed(Input.Keys.CONTROL_RIGHT);
        if (state.editor.isOpen() || renderer == null || world == null || !ctrl || state.view.pointerTaken()
                || !Gdx.input.isButtonJustPressed(Input.Buttons.LEFT)) {
            return;
        }
        state.context.input().pointerRay(ray);
        state.selected = renderer.picking().pick(world, ray, hit) ? hit.entity : World.NONE;
    }

    /** The debug shapes the Debug draw panel asks for; they show while the overlay is visible. */
    void drawShapes() {
        state.editor.shapeProblems().clear();
        Renderer renderer = state.renderer;
        World world = state.world();
        DebugOverlay debug = state.context.debug();
        if (renderer == null || world == null || !debug.isVisible()) {
            return;
        }
        if (state.originAxes.get()) {
            debug.axes(0f, 0f, 0f, 1f);
        }
        if (state.allBounds.get()) {
            ids.clear();
            world.entities(ids);
            for (int i = 0; i < ids.size; i++) {
                int e = ids.get(i);
                if (world.get(e, Model.class) != null && renderer.picking().localBounds(world, e, box, matrix)) {
                    debug.box(box, matrix, BOUNDS);
                }
            }
        }
        if (state.lightRanges.get() || state.editor.showsLights()) {
            lights(world, debug);
        }
        if (state.colliders.get() || state.editor.showsShapes()) {
            colliders(world, debug);
            drawings(world, debug);
        }
        int selected = state.selection();
        if (state.selectionBounds.get() && selected != World.NONE) {
            if (renderer.picking().localBounds(world, selected, box, matrix)) {
                debug.box(box, matrix, SELECTION);
            }
            if (world.get(selected, Transform.class) != null) {
                world.transforms().getWorldPosition(selected, position);
                debug.axes(position.x, position.y, position.z, 0.75f);
            }
        }
    }

    /** Every collider's outline at its bottom and top height (F3-023); triggers in another colour. */
    private void colliders(World world, DebugOverlay debug) {
        ids.clear();
        world.entities(ids);
        for (int i = 0; i < ids.size; i++) {
            int e = ids.get(i);
            Collider c = world.get(e, Collider.class);
            if (c == null || Collision.outline(world, e, outline).size < 6) {
                continue;
            }
            if (c.trigger && !state.colliders.get() && !state.editor.showsTriggers()) {
                continue;
            }
            Collision.heights(world, e, heights);
            Color color = c.trigger ? TRIGGER : COLLIDER;
            float[] p = outline.items;
            int n = outline.size / 2;
            for (int k = 0; k < n; k++) {
                int j = (k + 1) % n;
                debug.line(p[k * 2], heights[0], p[k * 2 + 1], p[j * 2], heights[0], p[j * 2 + 1], color);
                debug.line(p[k * 2], heights[1], p[k * 2 + 1], p[j * 2], heights[1], p[j * 2 + 1], color);
            }
        }
    }

    /** What other modules draw for their components, such as the shapes of physics bodies (F3-062). */
    private void drawings(World world, DebugOverlay debug) {
        ComponentRegistry registry = state.context.prefabs().registry();
        for (Class<?> type : registry.drawnComponents()) {
            drawing(world, debug, type, registry);
        }
    }

    private <T> void drawing(World world, DebugOverlay debug, Class<T> type, ComponentRegistry registry) {
        ComponentDrawing<T> drawing = registry.drawing(type);
        ids.clear();
        world.entities(ids);
        for (int i = 0; i < ids.size; i++) {
            int e = ids.get(i);
            T component = world.get(e, type);
            if (component == null) {
                continue;
            }
            String problem = drawing.draw(world, e, component, state.context.assets(), debug);
            if (problem != null) {
                state.editor.shapeProblems().put(e, problem);
            }
        }
    }

    private void lights(World world, DebugOverlay debug) {
        ids.clear();
        world.entities(ids);
        for (int i = 0; i < ids.size; i++) {
            int e = ids.get(i);
            if (world.get(e, Transform.class) == null) {
                continue;
            }
            PointLight point = world.get(e, PointLight.class);
            SpotLight spot = world.get(e, SpotLight.class);
            DirectionalLight sun = world.get(e, DirectionalLight.class);
            if (point == null && spot == null && sun == null) {
                continue;
            }
            world.transforms().getWorldPosition(e, position);
            world.transforms().getWorldForward(e, direction);
            if (point != null) {
                debug.sphere(position.x, position.y, position.z, point.range, LIGHT);
            }
            if (spot != null) {
                spotCone(debug, spot);
            }
            if (sun != null) {
                debug.line(position.x, position.y, position.z, position.x + direction.x * 3f,
                        position.y + direction.y * 3f, position.z + direction.z * 3f, LIGHT);
                debug.cross(position.x, position.y, position.z, 0.5f, LIGHT);
            }
        }
    }

    /** Four lines from the light to the rim of its cone at its range, and the rim as a 16-sided ring. */
    private void spotCone(DebugOverlay debug, SpotLight spot) {
        Vector3 side = new Vector3(direction).crs(Vector3.Y);
        if (side.isZero(1e-4f)) {
            side.set(Vector3.X);
        }
        side.nor();
        Vector3 up = new Vector3(side).crs(direction).nor();
        float radius = spot.range * (float) Math.tan(Math.toRadians(spot.outerAngle));
        Vector3 centre = new Vector3(direction).scl(spot.range).add(position);
        Vector3 previous = new Vector3();
        Vector3 point = new Vector3();
        for (int i = 0; i <= 16; i++) {
            double a = Math.PI * 2 * i / 16;
            point.set(centre).mulAdd(side, (float) Math.cos(a) * radius).mulAdd(up, (float) Math.sin(a) * radius);
            if (i > 0) {
                debug.line(previous.x, previous.y, previous.z, point.x, point.y, point.z, LIGHT);
            }
            if (i % 4 == 0 && i < 16) {
                debug.line(position.x, position.y, position.z, point.x, point.y, point.z, LIGHT);
            }
            previous.set(point);
        }
    }

    // ---- Debug draw ----

    void debugDraw() {
        ImGui.setNextWindowPos(710, 340, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSize(330, 190, ImGuiCond.FirstUseEver);
        if (ImGui.begin("Debug draw", state.debugOpen)) {
            DebugOverlay debug = state.context.debug();
            if (!debug.isAvailable()) {
                ImGui.textDisabled("The debug overlay is off in this build");
            } else {
                boolean visible = debug.isVisible();
                if (ImGui.checkbox("Debug overlay (F3)", visible)) {
                    debug.setVisible(!visible);
                }
                boolean changed = ImGui.checkbox("Selection bounds", state.selectionBounds);
                changed |= ImGui.checkbox("All model bounds", state.allBounds);
                changed |= ImGui.checkbox("Light ranges", state.lightRanges);
                changed |= ImGui.checkbox("Colliders and bodies", state.colliders);
                changed |= ImGui.checkbox("Origin axes", state.originAxes);
                if (changed) {
                    debug.setVisible(true);   // the shapes draw through the overlay
                }
                ImGui.textDisabled("Ctrl + click a model to select it");
                ImGui.text("Line segments queued this frame: " + debug.segmentCount());
            }
        }
        ImGui.end();
    }

    // ---- Camera ----

    void camera() {
        ImGui.setNextWindowPos(870, 30, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSize(400, 260, ImGuiCond.FirstUseEver);
        if (ImGui.begin("Camera", state.cameraOpen)) {
            ImGui.pushItemWidth(FIELD_WIDTH);
            Renderer renderer = state.renderer;
            if (renderer == null) {
                ImGui.textDisabled("No renderer");
            } else {
                PerspectiveCamera camera = renderer.camera();
                ImGui.text(String.format(Locale.ROOT, "Position  %.2f, %.2f, %.2f", camera.position.x,
                        camera.position.y, camera.position.z));
                ImGui.text(String.format(Locale.ROOT, "Direction %.3f, %.3f, %.3f", camera.direction.x,
                        camera.direction.y, camera.direction.z));
                f1[0] = camera.fieldOfView;
                if (ImGui.dragFloat("Field of view", f1, 0.2f, 1f, 170f)) {
                    camera.fieldOfView = f1[0];
                }
                f1[0] = camera.near;
                if (ImGui.dragFloat("Near", f1, 0.01f, 0.01f, camera.far - 0.01f)) {
                    camera.near = f1[0];
                }
                f1[0] = camera.far;
                if (ImGui.dragFloat("Far", f1, 1f, camera.near + 0.01f, 100_000f)) {
                    camera.far = f1[0];
                }
                ImGui.textDisabled("A camera rig sets the field of view again every frame");
                ImGui.separator();
                rigs();
            }
            ImGui.popItemWidth();
        }
        ImGui.end();
    }

    private void rigs() {
        World world = state.world();
        if (world == null) {
            ImGui.textDisabled("No scene");
            return;
        }
        ids.clear();
        world.entities(ids);
        int shown = 0;
        for (int i = 0; i < ids.size; i++) {
            int e = ids.get(i);
            TopDownCamera topDown = world.get(e, TopDownCamera.class);
            OrbitCamera orbit = world.get(e, OrbitCamera.class);
            String name = world.name(e);
            String who = (e & 0xFFFFF) + (name == null ? "" : " " + name);
            ImGui.pushID(e);
            if (topDown != null) {
                if (ImGui.checkbox("Top-down rig on " + who, topDown.enabled)) {
                    topDown.enabled = !topDown.enabled;
                }
                shown++;
            }
            if (orbit != null) {
                if (ImGui.checkbox("Orbit rig on " + who, orbit.enabled)) {
                    orbit.enabled = !orbit.enabled;
                }
                shown++;
            }
            ImGui.popID();
        }
        if (shown == 0) {
            ImGui.textDisabled("No camera rigs: the game aims the camera itself");
        }
    }

    // ---- Lighting ----

    void lighting() {
        ImGui.setNextWindowPos(870, 300, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSize(400, 400, ImGuiCond.FirstUseEver);
        if (ImGui.begin("Lighting", state.lightingOpen)) {
            ImGui.pushItemWidth(FIELD_WIDTH);
            Renderer renderer = state.renderer;
            if (renderer == null) {
                ImGui.textDisabled("No renderer");
            } else {
                if (ImGui.collapsingHeader("Environment")) {
                    environment.draw(renderer.environment(), state.context.assets());
                }
                if (renderer.environment().current() != null) {
                    ImGui.textDisabled("The environment's file goes before these:");
                }
                Lighting l = renderer.lighting();
                colour("Ambient colour", l.ambientColor);
                f1[0] = l.ambientIntensity;
                if (ImGui.dragFloat("Ambient intensity", f1, 0.01f, 0f, 10f)) {
                    l.ambientIntensity = f1[0];
                }
                if (ImGui.checkbox("Default sun (when no DirectionalLight)", l.defaultSun)) {
                    l.defaultSun = !l.defaultSun;
                }
                ImGui.separator();
                if (ImGui.checkbox("Shadows", l.shadows)) {
                    l.shadows = !l.shadows;
                }
                f1[0] = l.shadowDistance;
                if (ImGui.dragFloat("Shadow distance (0: graphics level)", f1, 0.5f, 0f, 500f)) {
                    l.shadowDistance = f1[0];
                }
                intValue.set(l.shadowMapSize);
                if (ImGui.inputInt("Shadow map size (0: graphics level)", intValue, 256)) {
                    l.shadowMapSize = Math.max(0, intValue.get());
                }
                f1[0] = l.shadowBias;
                if (ImGui.dragFloat("Shadow bias (m)", f1, 0.001f, 0f, 0.5f, "%.3f")) {
                    l.shadowBias = f1[0];
                }
                intValue.set(l.shadowSoftness);
                if (ImGui.sliderInt("Shadow softness", intValue.getData(), 0, 2)) {
                    l.shadowSoftness = intValue.get();
                }
                f1[0] = l.shadowStrength;
                if (ImGui.dragFloat("Shadow strength", f1, 0.01f, 0f, 1f)) {
                    l.shadowStrength = f1[0];
                }
                ImGui.separator();
                if (ImGui.checkbox("Fog", l.fog)) {
                    l.fog = !l.fog;
                }
                colour("Fog colour (alpha 0: clear colour)", l.fogColor);
                f1[0] = l.fogStart;
                if (ImGui.dragFloat("Fog start", f1, 0.5f, 0f, 10_000f)) {
                    l.fogStart = f1[0];
                }
                f1[0] = l.fogEnd;
                if (ImGui.dragFloat("Fog end", f1, 0.5f, 0f, 10_000f)) {
                    l.fogEnd = f1[0];
                }
                f1[0] = l.fogExponent;
                if (ImGui.dragFloat("Fog exponent", f1, 0.01f, 0.1f, 10f)) {
                    l.fogExponent = f1[0];
                }
                if (ImGui.checkbox("Fog in the sky's colour", l.fogSky)) {
                    l.fogSky = !l.fogSky;
                }
                f1[0] = l.fogLowAmount;
                if (ImGui.dragFloat("Low fog", f1, 0.01f, 0f, 1f)) {
                    l.fogLowAmount = f1[0];
                }
                f1[0] = l.fogLowTop;
                if (ImGui.dragFloat("Low fog top", f1, 0.05f)) {
                    l.fogLowTop = f1[0];
                }
                f1[0] = l.fogLowBottom;
                if (ImGui.dragFloat("Low fog bottom", f1, 0.05f)) {
                    l.fogLowBottom = f1[0];
                }
                colour("Low fog colour (alpha 0: the fog's)", l.fogLowColor);
                String problem = l.problem();
                if (problem != null) {
                    ImGui.textColored(1f, 0.4f, 0.4f, 1f, problem);
                }
                seeThrough(renderer.seeThrough());
                ImGui.separator();
                lightCounts();
            }
            ImGui.popItemWidth();
        }
        ImGui.end();
    }

    /** The see-through window (F3-081): on or off, style, mask and radius while playing. */
    private void seeThrough(SeeThroughWindow window) {
        if (!ImGui.collapsingHeader("See-through window")) {
            return;
        }
        if (ImGui.checkbox("Open##seeThrough", window.isEnabled())) {
            window.setEnabled(!window.isEnabled());
        }
        if (!window.hasFocus()) {
            ImGui.textDisabled("The game sets no focus: nothing opens");
        }
        if (ImGui.beginCombo("Style##seeThrough", window.style().name())) {
            for (SeeThroughWindow.Style style : SeeThroughWindow.Style.values()) {
                if (ImGui.selectable(style.name(), style == window.style())) {
                    window.setStyle(style);
                }
            }
            ImGui.endCombo();
        }
        if (window.effectiveStyle() != window.style()) {
            ImGui.textDisabled("Drawn " + window.effectiveStyle() + " at this graphics level");
        }
        if (ImGui.beginCombo("Mask##seeThrough", window.mask())) {
            mask(window, SeeThroughWindow.SOFT_MASK);
            mask(window, SeeThroughWindow.LEAFY_MASK);
            for (String id : state.context.assets().ids()) {
                if ("texture".equals(state.context.assets().type(id)) && state.context.assets().isLoaded(id)) {
                    mask(window, id);
                }
            }
            ImGui.endCombo();
        }
        f1[0] = window.radius();
        if (ImGui.dragFloat("Radius (screen heights)##seeThrough", f1, 0.005f, 0.01f, 1f)) {
            window.setRadius(Math.max(0.01f, Math.min(2f, f1[0])));
        }
    }

    private static void mask(SeeThroughWindow window, String id) {
        if (ImGui.selectable(id, id.equals(window.mask()))) {
            window.setMask(id);
        }
    }

    private void lightCounts() {
        World world = state.world();
        if (world == null) {
            return;
        }
        int suns = 0;
        int points = 0;
        int spots = 0;
        ids.clear();
        world.entities(ids);
        for (int i = 0; i < ids.size; i++) {
            int e = ids.get(i);
            suns += world.get(e, DirectionalLight.class) != null ? 1 : 0;
            points += world.get(e, PointLight.class) != null ? 1 : 0;
            spots += world.get(e, SpotLight.class) != null ? 1 : 0;
        }
        ImGui.text("Lights: " + suns + " directional, " + points + " point, " + spots + " spot");
    }

    // ---- Shaders (ADR3-011) ----

    void shaders() {
        ImGui.setNextWindowPos(10, 400, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSize(440, 300, ImGuiCond.FirstUseEver);
        if (ImGui.begin("Shaders", state.shadersOpen)) {
            ImGui.pushItemWidth(FIELD_WIDTH);
            Renderer renderer = state.renderer;
            if (renderer == null) {
                ImGui.textDisabled("No renderer");
            } else {
                if (ImGui.collapsingHeader("Shaders drawn (" + renderer.shaderVariants() + " variants)")) {
                    lines.clear();
                    renderer.materials().shaderReport(lines);
                    if (lines.isEmpty()) {
                        ImGui.textDisabled("Nothing drawn yet");
                    }
                    for (String line : lines) {
                        if (line.contains("PROBLEM")) {
                            ImGui.textColored(1f, 0.4f, 0.4f, 1f, line);
                        } else {
                            ImGui.text(line);
                        }
                    }
                }
                if (ImGui.collapsingHeader("Post effects")) {
                    postEffects(renderer.postEffects());
                }
                if (ImGui.collapsingHeader("Selected entity's material")) {
                    selectedMaterial(renderer);
                }
            }
            ImGui.popItemWidth();
        }
        ImGui.end();
    }

    private void postEffects(PostEffects chain) {
        if (chain.size() == 0) {
            ImGui.textDisabled("No post effects");
            return;
        }
        for (int i = 0; i < chain.size(); i++) {
            PostEffect effect = chain.get(i);
            ImGui.pushID("post" + i);
            if (ImGui.checkbox(effect.shader(), effect.enabled)) {
                effect.enabled = !effect.enabled;
            }
            if (effect.enabled && ImGui.treeNode("parameters")) {
                for (int p = 0; p < effect.paramCount(); p++) {
                    param(effect.paramName(p), effect.paramType(p), null, effect);
                }
                ImGui.treePop();
            }
            ImGui.popID();
        }
    }

    private void selectedMaterial(Renderer renderer) {
        World world = state.world();
        int e = state.selection();
        Model model = e == World.NONE ? null : world.get(e, Model.class);
        if (model == null) {
            ImGui.textDisabled("Select an entity with a Model (Ctrl + click it)");
            return;
        }
        if (model.material == null) {
            ImGui.textWrapped("It uses the materials in its glTF file (" + model.asset + "); give it a material to "
                    + "tune it here");
            return;
        }
        Material material;
        try {
            material = renderer.materials().get(model.material);
        } catch (RuntimeException ex) {
            ImGui.textColored(1f, 0.4f, 0.4f, 1f, ex.getMessage());
            return;
        }
        ImGui.text(model.material + "  (shader " + material.shader() + ")");
        ImGui.textWrapped("Shared: every model using this material changes. Edits are not saved.");
        if (material.paramCount() == 0) {
            ImGui.textDisabled("Its shader has no parameters");
        }
        for (int p = 0; p < material.paramCount(); p++) {
            ImGui.pushID("mat" + p);
            param(material.paramName(p), material.paramType(p), material, null);
            ImGui.popID();
        }
    }

    /** One parameter of a material or a post effect (exactly one is non-null), edited by its type. */
    private void param(String name, String type, Material material, PostEffect effect) {
        if (type.equals("texture")) {
            ImGui.textDisabled(name + ": " + (material != null ? material.getTexture(name) : effect.getTexture(name)));
            return;
        }
        if (material != null) {
            material.getColor(name, color);
        } else {
            effect.getColor(name, color);
        }
        f4[0] = color.r;
        f4[1] = color.g;
        f4[2] = color.b;
        f4[3] = color.a;
        boolean changed;
        switch (type) {
            case "color" -> changed = ImGui.colorEdit4(name, f4);
            case "vec2" -> changed = ImGui.dragFloat2(name, f4, 0.01f);
            case "vec3" -> changed = ImGui.dragFloat3(name, f4, 0.01f);
            case "vec4" -> changed = ImGui.dragFloat4(name, f4, 0.01f);
            case "bool" -> {
                changed = ImGui.checkbox(name, f4[0] != 0f);
                if (changed) {
                    f4[0] = f4[0] != 0f ? 0f : 1f;
                }
            }
            case "int" -> {
                intValue.set(Math.round(f4[0]));
                changed = ImGui.inputInt(name, intValue);
                f4[0] = intValue.get();
            }
            default -> changed = ImGui.dragFloat(name, f4, 0.01f);
        }
        if (!changed) {
            return;
        }
        color.set(f4[0], f4[1], f4[2], f4[3]);
        if (material != null) {
            set(material, name, type);
        } else {
            set(effect, name, type);
        }
    }

    private void set(Material m, String name, String type) {
        switch (type) {
            case "color" -> m.set(name, color);
            case "vec2" -> m.set(name, f4[0], f4[1]);
            case "vec3" -> m.set(name, f4[0], f4[1], f4[2]);
            case "vec4" -> m.set(name, f4[0], f4[1], f4[2], f4[3]);
            default -> m.set(name, f4[0]);
        }
    }

    private void set(PostEffect m, String name, String type) {
        switch (type) {
            case "color" -> m.set(name, color);
            case "vec2" -> m.set(name, f4[0], f4[1]);
            case "vec3" -> m.set(name, f4[0], f4[1], f4[2]);
            case "vec4" -> m.set(name, f4[0], f4[1], f4[2], f4[3]);
            default -> m.set(name, f4[0]);
        }
    }

    private void colour(String label, Color c) {
        f4[0] = c.r;
        f4[1] = c.g;
        f4[2] = c.b;
        f4[3] = c.a;
        if (ImGui.colorEdit4(label, f4)) {
            c.set(f4[0], f4[1], f4[2], f4[3]);
        }
    }
}
