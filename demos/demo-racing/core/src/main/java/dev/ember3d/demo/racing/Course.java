package dev.ember3d.demo.racing;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.assets.Assets;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.input.Input;
import dev.ember3d.kit.physics.VehicleSystem;
import dev.ember3d.kit.vehicle.Driver;
import dev.ember3d.kit.vehicle.DriverSystem;
import dev.ember3d.kit.vehicle.PlayerDriver;
import dev.ember3d.kit.vehicle.PlayerDriverSystem;
import dev.ember3d.kit.vehicle.RaceSystem;
import dev.ember3d.kit.vehicle.Racer;
import dev.ember3d.kit.vehicle.Track;
import dev.ember3d.kit.vehicle.Vehicle;
import dev.ember3d.kit.vehicle.Wheel;
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.PhysicsSystem;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelLoader;

/** A track with its cars and the systems that make them race; a test makes one without a window. */
final class Course implements Disposable {

    static final int CARS = 6;
    static final int PLAYER_COLOUR = 0;
    /** The colours of the prefabs, the player's first. */
    static final String[] COLOURS = {"red", "blue", "yellow", "green", "white", "orange"};
    static final int CAR_LAYER = 1;
    private static final int GROUND = 1;
    private static final float FIRST = 5f;
    private static final float ROW = 6f;

    final Level level;
    final Physics physics;
    final Track track;
    final RaceSystem race;
    final VehicleSystem wheels;
    /** In the order of {@link #COLOURS}. */
    final IntArray cars = new IntArray();
    private final World world;
    private final IntArray children = new IntArray();

    Course(World world, Assets assets, PrefabLibrary prefabs, EventBus events, Input input, String map) {
        this.world = world;
        level = new LevelLoader(assets, prefabs).load(world, map);
        physics = new Physics(world, assets, events);
        track = Track.read(world, "track");
        race = new RaceSystem(world, track, events);
        wheels = new VehicleSystem(world, physics);
        wheels.mask = GROUND;
        if (input != null) {
            world.addSystem(new PlayerDriverSystem(world, input));
        }
        world.addSystem(race);
        world.addSystem(new DriverSystem(world, race));
        world.addSystem(wheels);
        world.addSystem(new PhysicsSystem(world, physics));
    }

    /** Puts a car of the next colour behind the others. */
    int add(PrefabLibrary prefabs, int kind) {
        return add(prefabs, kind, cars.size);
    }

    /** @param row 0 is the first behind the line */
    int add(PrefabLibrary prefabs, int kind, int row) {
        float along = -FIRST - ROW * row;
        Vector3 at = track.at(along, row % 2 == 0 ? 2f : -2f, new Vector3());
        int car = prefabs.spawn(world, "prefab.car-" + COLOURS[cars.size], at.x, at.y + 0.05f, at.z);
        world.get(car, Transform.class).setRotation(track.yaw(along), 0f, 0f);
        world.get(car, Transform.class).skipInterpolation();
        tune(car, kind);
        cars.add(car);
        return car;
    }

    /** 0 as the prefab says, 1 faster with less grip, 2 the other way round. */
    private void tune(int car, int kind) {
        Vehicle v = world.get(car, Vehicle.class);
        float grip = 1f;
        if (kind == 1) {
            v.power *= 1.1f;
            v.topSpeed += 4f;
            grip = 0.92f;
        } else if (kind == 2) {
            v.topSpeed -= 3f;
            grip = 1.12f;
        }
        children.clear();
        world.transforms().getChildren(car, children);
        for (int i = 0; i < children.size; i++) {
            Wheel w = world.get(children.get(i), Wheel.class);
            if (w != null) {
                w.grip *= grip;
            }
        }
    }

    Driver drive(int car, float skill) {
        Driver d = new Driver();
        d.skill = skill;
        d.side = (cars.indexOf(car) % 3 - 1) * 0.5f;
        world.remove(car, PlayerDriver.class);
        return world.add(car, d);
    }

    Racer racer(int car) {
        return world.get(car, Racer.class);
    }

    @Override
    public void dispose() {
        level.unload();
    }
}
