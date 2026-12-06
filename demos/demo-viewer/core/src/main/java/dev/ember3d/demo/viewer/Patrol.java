package dev.ember3d.demo.viewer;

import dev.ember3d.ecs.Transform;

/**
 * Walks a transform round a closed loop of points on the ground at a steady speed, facing where it goes (F3-022: the
 * pawn the camera follows). Plain code, no component: the scene calls {@link #update} once per frame. Allocates
 * nothing per frame.
 */
final class Patrol {

    private final float[] points;   // x, z pairs
    private final float speed;
    private int next;

    /** {@code points} are x, z pairs (at least two points); {@code speed} in metres per second. */
    Patrol(float[] points, float speed) {
        if (points.length < 4 || points.length % 2 != 0) {
            throw new IllegalArgumentException("A patrol needs at least two x, z points");
        }
        this.points = points.clone();
        this.speed = speed;
    }

    /** The index of the point being walked to. */
    int next() {
        return next;
    }

    /** Moves {@code walker} towards the next point by {@code speed * delta}, going on to later points as needed. */
    void update(float delta, Transform walker) {
        float left = speed * delta;
        float x = walker.position.x;
        float z = walker.position.z;
        float dirX = 0f;
        float dirZ = 0f;
        for (int guard = 0; guard < points.length && left > 0f; guard++) {
            float tx = points[next * 2];
            float tz = points[next * 2 + 1];
            float dx = tx - x;
            float dz = tz - z;
            float distance = (float) Math.sqrt(dx * dx + dz * dz);
            if (distance > 1e-6f) {
                dirX = dx / distance;
                dirZ = dz / distance;
            }
            if (distance > left) {
                x += dirX * left;
                z += dirZ * left;
                left = 0f;
            } else {
                x = tx;
                z = tz;
                left -= distance;
                next = (next + 1) % (points.length / 2);
            }
        }
        walker.position.x = x;
        walker.position.z = z;
        if (dirX != 0f || dirZ != 0f) {
            walker.lookAt(x + dirX, walker.position.y, z + dirZ);
        }
    }
}
