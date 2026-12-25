package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.camera.ViewModel;
import dev.ember3d.camera.ViewSight;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.ecs.World;
import java.util.ArrayList;
import java.util.List;

/**
 * The two places of the eye beside a prefab that is held before it (F3-163), a {@link ViewModel}: at the hip and at the
 * sight, with a dot on each axis. The prefab stands at the origin, so its own axes are the world's.
 */
final class HeldShapes {

    /** What the renderer's near layer has in most games, degrees. */
    static final float FIELD_OF_VIEW = 55f;
    private static final Color HIP = new Color(0.4f, 0.8f, 1f, 1f);
    private static final Color SIGHT = new Color(0.5f, 1f, 0.5f, 1f);
    /** A dot is so far beside what it moves, so that the three do not cover each other. */
    private static final float ASIDE = 0.04f;

    private HeldShapes() {
    }

    static boolean has(World world, int entity) {
        return entity != World.NONE && world.isAlive(entity) && world.has(entity, ViewModel.class);
    }

    /** Where the eye is, in metres of the model: x to its left, y up, z to its front. */
    static Vector3 eye(World world, int entity, boolean aimed) {
        ViewModel m = world.get(entity, ViewModel.class);
        ViewSight s = world.get(entity, ViewSight.class);
        if (aimed && s != null) {
            return new Vector3(s.place.x, s.place.y, s.place.z - s.eyeDistance);
        }
        Vector3 at = aimed ? m.sight : m.hip;   // from the eye, x to its right
        return new Vector3(at.x, -at.y, -at.z);
    }

    static List<ShapeHandles.Dot> dots(World world, int entity) {
        List<ShapeHandles.Dot> out = new ArrayList<>();
        if (!has(world, entity)) {
            return out;
        }
        ViewModel m = world.get(entity, ViewModel.class);
        ViewSight s = world.get(entity, ViewSight.class);
        held(out, "hip", m.hip);
        if (s == null) {
            held(out, "sight", m.sight);
        } else {
            three(out, "ViewSight", "place", s.place, s.place, 1f);
            if (s.kind == ViewSight.Kind.IRON) {
                three(out, "ViewSight", "front", s.front, s.front, 1f);
            }
            out.add(new ShapeHandles.Dot("ViewSight", "eyeDistance", new Vector3(s.place), new Vector3(0f, 0f, -1f),
                    s.eyeDistance, d -> number(Math.max(0.01f, d))));
        }
        three(out, "ViewModel", "muzzle", m.muzzle, m.muzzle, 1f);
        return out;
    }

    private static void held(List<ShapeHandles.Dot> out, String field, Vector3 offset) {
        three(out, "ViewModel", field, new Vector3(offset.x, -offset.y, -offset.z), offset, -1f);
    }

    /** @param sign of y and z of the value where the place has them the other way round */
    private static void three(List<ShapeHandles.Dot> out, String component, String field, Vector3 place, Vector3 value,
            float sign) {
        float[] now = {value.x, value.y, value.z};
        for (int i = 0; i < 3; i++) {
            int axis = i;
            Vector3 along = new Vector3(i == 0 ? 1f : 0f, i == 1 ? 1f : 0f, i == 2 ? 1f : 0f);
            float at = place.dot(along);
            Vector3 from = new Vector3(place).mulAdd(along, ASIDE - at);
            float turned = i == 0 ? 1f : sign;
            out.add(new ShapeHandles.Dot(component, field, from, along, at, d -> {
                JsonValue all = new JsonValue(JsonValue.ValueType.array);
                for (int k = 0; k < 3; k++) {
                    all.addChild(number(k == axis ? d * turned : now[k]));
                }
                return all;
            }));
        }
    }

    private static JsonValue number(float value) {
        return new JsonValue(Math.round(value * 10000f) / 10000.0);
    }

    /** An eye with the edges of what it sees, at both places. */
    static void draw(World world, int entity, DebugOverlay debug) {
        if (!has(world, entity)) {
            return;
        }
        for (int i = 0; i < 2; i++) {
            Vector3 e = eye(world, entity, i == 1);
            Color color = i == 1 ? SIGHT : HIP;
            float high = 0.12f * (float) Math.tan(Math.toRadians(FIELD_OF_VIEW / 2f));
            float wide = high * 16f / 9f;
            float z = e.z + 0.12f;
            for (int k = 0; k < 4; k++) {
                float x = k == 0 || k == 3 ? wide : -wide;
                float y = k < 2 ? high : -high;
                float x2 = k == 0 || k == 1 ? -wide : wide;
                float y2 = k == 0 || k == 3 ? high : -high;
                debug.line(e.x, e.y, e.z, e.x + x, e.y + y, z, color);
                debug.line(e.x + x, e.y + y, z, e.x + (k == 1 || k == 3 ? x : x2), e.y + (k == 1 || k == 3 ? -y : y2), z,
                        color);
            }
        }
    }
}
