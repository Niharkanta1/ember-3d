package dev.ember3d.demo.wilds;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.vehicle.Vehicle;
import dev.ember3d.kit.vehicle.VehicleControl;
import java.util.List;

/** Drives a car along a closed road without a race, for a run that measures. */
final class RoadDriver {

    private static final float FASTEST = 25f;
    /** What the tyres hold in a bend, m/s². */
    private static final float SIDEWAYS = 5.5f;
    private static final float BRAKES = 5f;

    private final List<Vector3> road;
    private int point;
    /** Points of the road passed since the start. */
    int passed;

    RoadDriver(List<Vector3> road, int first) {
        this.road = road;
        point = first;
    }

    float rounds() {
        return passed / (float) road.size();
    }

    private Vector3 at(int ahead) {
        return road.get((point + ahead) % road.size());
    }

    void drive(World world, int car) {
        Transform t = world.get(car, Transform.class);
        Vector3 here = t.position;
        while (Places.flat2(at(1), here) < Places.flat2(at(0), here)) {
            point = (point + 1) % road.size();
            passed++;
        }
        float speed = Math.max(0f, world.get(car, Vehicle.class).speed);
        float gap = (float) Math.sqrt(Places.flat2(at(0), at(1)));
        float may = FASTEST;
        for (int i = 1; i * gap < 12f + speed * speed / (2f * BRAKES); i++) {
            float bend = Math.abs(turn(at(i - 1), at(i), at(i + 1))) * MathUtils.degreesToRadians / gap;
            float there = (float) Math.sqrt(SIDEWAYS / Math.max(bend, 1e-4f));
            may = Math.min(may, (float) Math.sqrt(there * there + 2f * BRAKES * Math.max(0f, i * gap - 6f)));
        }
        Vector3 to = at(1 + Math.round((5f + speed * 0.45f) / gap));
        float yaw = world.get(car, Transform.class).rotation.getYaw();
        float off = wrap(MathUtils.atan2(to.x - here.x, to.z - here.z) * MathUtils.radiansToDegrees - yaw);
        VehicleControl c = world.get(car, VehicleControl.class);
        c.clear();
        c.steer = MathUtils.clamp(-off / MathUtils.lerp(26f, 11f, speed / FASTEST), -1f, 1f);   // the left is positive
        c.throttle = MathUtils.clamp((may - speed) * 0.5f, 0f, 1f);
        c.brake = speed > may + 1f ? MathUtils.clamp((speed - may) * 0.3f, 0f, 1f) : 0f;
    }

    private static float turn(Vector3 a, Vector3 b, Vector3 c) {
        return wrap((MathUtils.atan2(c.x - b.x, c.z - b.z) - MathUtils.atan2(b.x - a.x, b.z - a.z))
                * MathUtils.radiansToDegrees);
    }

    private static float wrap(float degrees) {
        return degrees - 360f * Math.round(degrees / 360f);
    }
}
