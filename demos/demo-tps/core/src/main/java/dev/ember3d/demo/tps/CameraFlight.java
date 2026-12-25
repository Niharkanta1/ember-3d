package dev.ember3d.demo.tps;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.CatmullRomSpline;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelNode;

/** The run {@code tour}: the camera goes along the map's spawn points {@code flight}, looking to where they say. */
final class CameraFlight {

    private final CatmullRomSpline<Vector3> way;
    private final CatmullRomSpline<Vector3> looks;
    private final float seconds;
    private final Vector3 at = new Vector3();
    private final Vector3 to = new Vector3();
    private float gone;

    CameraFlight(World world, Level level, float seconds) {
        this.seconds = seconds;
        IntArray points = level.spawnPoints("flight", new IntArray());
        if (points.size < 2) {
            throw new IllegalArgumentException("The map needs at least two spawn points \"flight\"");
        }
        Vector3[] places = new Vector3[points.size + 2];   // the first and the last only steer
        Vector3[] views = new Vector3[points.size + 2];
        for (int i = 0; i < places.length; i++) {
            int e = points.get(Math.max(0, Math.min(points.size - 1, i - 1)));
            places[i] = new Vector3(world.get(e, Transform.class).position);
            JsonValue words = new JsonReader().parse(world.get(e, LevelNode.class).properties);
            views[i] = new Vector3(words.getFloat("lookX"), words.getFloat("lookY"), words.getFloat("lookZ"));
        }
        way = new CatmullRomSpline<>(places, false);
        looks = new CatmullRomSpline<>(views, false);
    }

    /** Stands still: for pictures. The six numbers are its place and what it looks at. */
    CameraFlight(String sixNumbers, float seconds) {
        this.seconds = seconds;
        String[] n = sixNumbers.split(",");
        Vector3 place = new Vector3(Float.parseFloat(n[0]), Float.parseFloat(n[1]), Float.parseFloat(n[2]));
        Vector3 view = new Vector3(Float.parseFloat(n[3]), Float.parseFloat(n[4]), Float.parseFloat(n[5]));
        way = new CatmullRomSpline<>(new Vector3[] {place, place, place, place}, false);
        looks = new CatmullRomSpline<>(new Vector3[] {view, view, view, view}, false);
    }

    boolean done() {
        return gone >= seconds;
    }

    /** Puts the camera to where it is after so long. */
    void update(PerspectiveCamera camera, float delta) {
        gone += delta;
        float t = Math.min(0.9999f, gone / seconds);
        way.valueAt(at, t);
        looks.valueAt(to, t);
        camera.position.set(at);
        camera.up.set(Vector3.Y);
        camera.lookAt(to);
        camera.fieldOfView = 60f;
        camera.update();
    }
}
