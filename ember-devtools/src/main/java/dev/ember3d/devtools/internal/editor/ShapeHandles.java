package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.EnvironmentArea;
import dev.ember3d.render.FogVolume;
import dev.ember3d.render.PointLight;
import dev.ember3d.render.ReflectionProbe;
import dev.ember3d.render.SpotLight;
import imgui.ImGui;
import java.util.ArrayList;
import java.util.List;

/**
 * Dots in the view that change how far a light reaches, how wide its cone is and how large an area is (F3-124): each
 * is on a line that it is dragged along.
 */
final class ShapeHandles {

    /** Pixels round a dot in which it is taken. */
    private static final float NEAR = 9f;
    private static final Color DOT = new Color(1f, 0.6f, 0.1f, 1f);
    private static final Color TAKEN = new Color(1f, 1f, 1f, 1f);

    /** What a dot's distance from the start of its line is as a component's value. */
    interface Value {
        JsonValue of(float distance);
    }

    /** @param along of length 1 */
    record Dot(String component, String field, Vector3 from, Vector3 along, float distance, Value value) {

        Vector3 at() {
            return new Vector3(from).mulAdd(along, distance);
        }
    }

    /** Takes a dot's new value. */
    interface Change {
        void accept(String component, String field, JsonValue value);
    }

    private List<Dot> dots = List.of();
    private int taken = -1;
    private int over = -1;

    /** Whether a dot is held now. */
    boolean isHeld() {
        return taken >= 0;
    }

    /** The dots of an object, from the values it has now. */
    static List<Dot> of(World world, int entity) {
        List<Dot> out = new ArrayList<>();
        if (entity == World.NONE || !world.isAlive(entity) || !world.has(entity, Transform.class)) {
            return out;
        }
        Matrix4 place = world.transforms().getWorldMatrix(entity, new Matrix4());
        Vector3 at = place.getTranslation(new Vector3());
        PointLight point = world.get(entity, PointLight.class);
        if (point != null) {
            for (Vector3 way : new Vector3[] {Vector3.X, Vector3.Z}) {
                out.add(new Dot("PointLight", "range", at, new Vector3(way), point.range, ShapeHandles::metres));
            }
        }
        SpotLight spot = world.get(entity, SpotLight.class);
        if (spot != null) {
            Vector3 forward = world.transforms().getWorldForward(entity, new Vector3());
            Vector3 side = new Vector3(forward).crs(Math.abs(forward.y) > 0.99f ? Vector3.X : Vector3.Y).nor();
            Vector3 end = new Vector3(at).mulAdd(forward, spot.range);
            float range = spot.range;
            out.add(new Dot("SpotLight", "range", at, forward, range, ShapeHandles::metres));
            float inner = spot.innerAngle;
            out.add(new Dot("SpotLight", "outerAngle", end, side, across(spot.outerAngle, range),
                    d -> degrees(d, range, Math.max(1f, inner), 89f)));
            float outer = spot.outerAngle;
            out.add(new Dot("SpotLight", "innerAngle", end, new Vector3(side).scl(-1f),
                    across(inner, range),
                    d -> degrees(d, range, 0f, outer)));
        }
        EnvironmentArea area = world.get(entity, EnvironmentArea.class);
        if (area != null) {
            sides(out, place, at, "EnvironmentArea", "halfSize", area.halfSize, 1f);
        }
        ReflectionProbe probe = world.get(entity, ReflectionProbe.class);
        if (probe != null) {
            sides(out, place, at, "ReflectionProbe", "size", probe.size, 0.5f);
        }
        FogVolume fog = world.get(entity, FogVolume.class);
        if (fog != null) {
            sides(out, place, at, "FogVolume", "size", fog.size, 0.5f);
        }
        return out;
    }

    /** A dot on each side of a box; {@code half} times a value is how far its sides are from the middle. */
    private static void sides(List<Dot> out, Matrix4 place, Vector3 at, String component, String field, Vector3 values,
            float half) {
        for (int side = 0; side < 6; side++) {
            int axis = side / 2;
            Vector3 along = new Vector3(place.val[axis * 4], place.val[axis * 4 + 1], place.val[axis * 4 + 2]);
            float scale = along.len() * half;
            if (scale == 0f) {
                continue;
            }
            along.nor().scl(side % 2 == 0 ? 1f : -1f);
            float[] before = {values.x, values.y, values.z};
            out.add(new Dot(component, field, at, along, before[axis] * scale, d -> {
                float[] now = before.clone();
                now[axis] = Math.max(0.1f, d / scale);
                JsonValue all = new JsonValue(JsonValue.ValueType.array);
                for (float n : now) {
                    all.addChild(new JsonValue(EnvironmentEditor.shortened(n)));
                }
                return all;
            }));
        }
    }

    private static JsonValue metres(float d) {
        return new JsonValue(EnvironmentEditor.shortened(Math.max(0.1f, d)));
    }

    private static float across(float angle, float range) {
        return range * (float) Math.tan(Math.toRadians(Math.min(89f, angle)));
    }

    private static JsonValue degrees(float across, float range, float least, float most) {
        float angle = MathUtils.atan2(Math.max(0f, across), range) * MathUtils.radiansToDegrees;
        return new JsonValue(Math.round(MathUtils.clamp(angle, least, most) * 10f) / 10.0);
    }

    /** How far along a line the point is that a ray comes nearest to. */
    static float nearest(Vector3 from, Vector3 along, Ray ray) {
        float b = along.dot(ray.direction);
        float x = from.x - ray.origin.x;
        float y = from.y - ray.origin.y;
        float z = from.z - ray.origin.z;
        float d = along.dot(x, y, z);
        float e = ray.direction.dot(x, y, z);
        float square = 1f - b * b;
        return square < 1e-4f ? 0f : (b * e - d) / square;
    }

    /**
     * The pointer, once per frame: takes a dot, drags it and lets it go.
     *
     * @param all the dots there are now
     * @param free whether a press in the view is for this
     * @param step in metres, or 0
     * @return whether the pointer is this one's
     */
    boolean pointer(List<Dot> all, Change change, TransformTool.View tools, ViewArea view, boolean free, float step) {
        if (taken < 0) {
            dots = all;
        }
        float x = ImGui.getMousePosX() - view.x();
        float y = ImGui.getMousePosY() - view.y();
        if (taken >= 0 && !ImGui.isMouseDown(0)) {
            taken = -1;
        }
        if (taken < 0) {
            over = free ? under(tools, x, y) : -1;
            if (over >= 0 && ImGui.isMouseClicked(0)) {
                taken = over;
            }
            return over >= 0;
        }
        Dot dot = dots.get(taken);
        if (ImGui.getIO().getMouseDeltaX() != 0f || ImGui.getIO().getMouseDeltaY() != 0f) {
            float to = nearest(dot.from, dot.along, tools.ray(x, y));
            to = step > 0f ? Math.round(to / step) * step : to;
            change.accept(dot.component, dot.field, dot.value.of(to));
        }
        return true;
    }

    private int under(TransformTool.View tools, float x, float y) {
        int best = -1;
        float least = NEAR;
        for (int i = 0; i < dots.size(); i++) {
            Vector3 at = dots.get(i).at();
            Vector2 seen = tools.onScreen(at);
            float far = seen.dst(x, y);
            if (far < least && tools.direction().dot(new Vector3(at).sub(tools.ray(x, y).origin)) > 0f) {
                least = far;
                best = i;
            }
        }
        return best;
    }

    /** Draws the dots and what they belong to. */
    void shapes(World world, int entity, PerspectiveCamera camera, DebugOverlay debug) {
        dots(of(world, entity), camera, debug);
        LightShapes.draw(world, entity, debug);
    }

    void dots(List<Dot> now, PerspectiveCamera camera, DebugOverlay debug) {
        for (int i = 0; i < now.size(); i++) {
            Vector3 at = now.get(i).at();
            debug.sphere(at.x, at.y, at.z, camera.position.dst(at) * 0.008f, i == taken || i == over ? TAKEN : DOT);
        }
    }
}
