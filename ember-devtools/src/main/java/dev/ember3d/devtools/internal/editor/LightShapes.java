package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.DirectionalLight;
import dev.ember3d.render.PointLight;
import dev.ember3d.render.SpotLight;

/** Draws how far a light reaches: a ball, a cone or an arrow. */
public final class LightShapes {

    private static final Color LIGHT = new Color(1f, 0.8f, 0.4f, 1f);

    private LightShapes() {
    }

    /** Draws the lights of one entity; nothing for one without. */
    public static void draw(World world, int entity, DebugOverlay debug) {
        if (entity == World.NONE || world.get(entity, Transform.class) == null) {
            return;
        }
        PointLight point = world.get(entity, PointLight.class);
        SpotLight spot = world.get(entity, SpotLight.class);
        DirectionalLight sun = world.get(entity, DirectionalLight.class);
        if (point == null && spot == null && sun == null) {
            return;
        }
        Vector3 position = world.transforms().getWorldPosition(entity, new Vector3());
        Vector3 direction = world.transforms().getWorldForward(entity, new Vector3());
        if (point != null) {
            debug.sphere(position.x, position.y, position.z, point.range, LIGHT);
        }
        if (spot != null) {
            cone(debug, position, direction, spot);
        }
        if (sun != null) {
            debug.line(position.x, position.y, position.z, position.x + direction.x * 3f,
                    position.y + direction.y * 3f, position.z + direction.z * 3f, LIGHT);
            debug.cross(position.x, position.y, position.z, 0.5f, LIGHT);
        }
    }

    /** Four lines from the light to the rim of its cone at its range, and the rim as a 16-sided ring. */
    private static void cone(DebugOverlay debug, Vector3 position, Vector3 direction, SpotLight spot) {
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
}
