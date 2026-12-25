package dev.ember3d.demo.shooter;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Vector3;

/** Looks from given places one after another, for pictures of a level: {@code x,y,z,x,y,z;x,y,z,x,y,z} (F3-165). */
public final class StillViews {

    /** From a place to the next. */
    public static final float SECONDS = 2f;
    private final String[] places;
    private float played;

    public StillViews(String places) {
        this.places = places.split(";");
    }

    /** After the camera's own systems, or with them switched off. Stays at the last place. */
    public void update(PerspectiveCamera camera, float delta) {
        String[] p = places[Math.min(places.length - 1, (int) (played / SECONDS))].split(",");
        played += delta;
        camera.position.set(Float.parseFloat(p[0]), Float.parseFloat(p[1]), Float.parseFloat(p[2]));
        camera.up.set(Vector3.Y);
        camera.lookAt(Float.parseFloat(p[3]), Float.parseFloat(p[4]), Float.parseFloat(p[5]));
        camera.fieldOfView = 70f;
        camera.update();
    }
}
