package dev.ember3d.demo.fps;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.GdxNativesLoader;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.kit.ai.Brain;
import dev.ember3d.kit.ai.BrainSystem;
import dev.ember3d.kit.ai.Brains;
import dev.ember3d.kit.ai.Schedule;
import dev.ember3d.kit.ai.Schedules;
import dev.ember3d.kit.ai.Walker;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.character.CharacterControllerSystem;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.kit.common.WorldClock;
import dev.ember3d.kit.nav.NavKitBridge;
import dev.ember3d.kit.nav.NavMeshBackend;
import dev.ember3d.kit.physics.PhysicsCharacters;
import dev.ember3d.nav.CrowdAgent;
import dev.ember3d.nav.NavCrowd;
import dev.ember3d.nav.NavMesh;
import dev.ember3d.physics.CapsuleBody;
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.PhysicsSystem;
import dev.ember3d.physics.RigidBody;
import dev.ember3d.save.WorldFlags;
import dev.ember3d.scene3d.LevelNode;
import dev.ember3d.scene3d.SpawnPoint;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * Twelve people live ten days in a village of two houses with doors, on a navmesh with physics (F3-136, criteria
 * 1 and 4). The demo of F3-137 is to have a village of its own; until then it stands here.
 */
class VillageDayTest {

    private static final float STEP = 1f / 60f;
    private static final int PEOPLE = 12;
    private static final float RADIUS = 0.35f;
    /** The hours at which the day changes; the middle entries end at the table, where only four can sit. */
    private static final float[] FROM = {6.5f, 12f, 13f, 18f, 22f};

    static {
        GdxNativesLoader.load();
    }

    private final World world = new World(true);
    private final DefaultEventBus events = new DefaultEventBus(true);
    private final Map<String, JsonValue> json = new TreeMap<>();
    private final Assets assets = (Assets) Proxy.newProxyInstance(Assets.class.getClassLoader(),
            new Class<?>[] {Assets.class}, (proxy, method, args) -> switch (method.getName()) {
                case "ids" -> List.copyOf(json.keySet());
                case "isLoaded" -> true;
                case "type" -> "json";
                case "get" -> json.get((String) args[0]);
                default -> method.getReturnType() == int.class ? (Object) 0
                        : method.getReturnType() == long.class ? (Object) 0L : null;
            });
    private final Physics physics = new Physics(world, assets, events);
    private final MeshLevel level = new MeshLevel().floor(-25f, 0f, -25f, 25f, 25f);
    private final TimeState time = new TimeState(STEP);
    private final WorldClock clock = new WorldClock(world, time, events);
    private final Schedules schedules = new Schedules(world, assets, clock, new WorldFlags(events));
    private final Map<String, Vector3> places = new TreeMap<>();
    private final int[] people = new int[PEOPLE];

    @AfterEach
    void dispose() {
        physics.dispose();
    }

    private void solid(float x0, float y0, float z0, float x1, float y1, float z1) {
        int e = world.create();
        world.add(e, new Transform()).teleport((x0 + x1) / 2f, (y0 + y1) / 2f, (z0 + z1) / 2f);
        RigidBody body = world.add(e, new RigidBody());
        body.type = RigidBody.Type.STATIC;
        body.halfExtents.set((x1 - x0) / 2f, (y1 - y0) / 2f, (z1 - z0) / 2f);
    }

    private void wall(float x0, float z0, float x1, float z1) {
        level.box(x0, 0f, z0, x1, 3f, z1);
        solid(x0, 0f, z0, x1, 3f, z1);
    }

    /** Four walls, with a door of 2.4 m in the middle of the one to the square. */
    private void house(float x0, float z0, float x1, float z1, float doorZ) {
        float middle = (x0 + x1) / 2f;
        wall(x0, z0, x0 + 0.4f, z1);
        wall(x1 - 0.4f, z0, x1, z1);
        float back = doorZ == z0 ? z1 - 0.4f : z0;
        wall(x0, back, x1, back + 0.4f);
        float front = doorZ == z0 ? z0 : z1 - 0.4f;
        wall(x0, front, middle - 1.2f, front + 0.4f);
        wall(middle + 1.2f, front, x1, front + 0.4f);
    }

    private void place(String tag, float x, float z, int seats) {
        int e = world.create();
        world.add(e, new Transform()).teleport(x, 0f, z);
        world.add(e, new SpawnPoint(tag));
        world.add(e, new LevelNode("map.village", tag, "{\"seats\": " + seats + "}"));
        places.put(tag, new Vector3(x, 0f, z));
    }

    private void build(boolean crowd) {
        solid(-25f, -0.5f, -25f, 25f, 0f, 25f);
        house(-20f, -20f, -4f, -8f, -8f);   // the inn
        house(4f, -20f, 20f, -8f, -8f);     // where they sleep
        place("table", -12f, -15f, 4);
        place("well", 0f, 4f, 1);
        place("gate", 0f, 24f, 1);
        for (int i = 0; i < PEOPLE; i++) {
            place("work" + i, -20f + i % 6 * 8f, 8f + i / 6 * 8f, 1);
            place("bed" + i, 6f + i % 6 * 2.3f, -18f + i / 6 * 3f, 1);
            json.put("schedule." + i, new JsonReader().parse("{ \"version\": 1, \"id\": \"p" + i + "\", \"day\": ["
                    + "{ \"from\": \"06:30\", \"place\": \"work" + i + "\" },"
                    + "{ \"from\": \"12:00\", \"place\": \"" + (i < 3 ? "field" : "well") + "\", \"by\": \"gate\" },"
                    + "{ \"from\": \"13:00\", \"place\": \"work" + (i + 5) % PEOPLE + "\" },"
                    + "{ \"from\": \"18:00\", \"place\": \"table\" },"
                    + "{ \"from\": \"22:00\", \"place\": \"bed" + i + "\" } ] }"));
        }
        NavMesh mesh = level.build();
        NavMeshBackend nav = new NavMeshBackend(mesh, 2048, new NavCrowd(mesh));
        BrainSystem brains = new BrainSystem(world).state("day", Brains.schedule(schedules.nav(nav), null));
        world.addSystem(clock);
        world.addSystem(schedules);
        world.addSystem(brains);
        NavKitBridge.addSystems(world, events, nav);
        world.addSystem(new CharacterControllerSystem(world, events, new PhysicsCharacters(physics)));
        world.addSystem(new PhysicsSystem(world, physics));
        for (int i = 0; i < PEOPLE; i++) {
            int e = world.create();
            people[i] = e;
            world.setName(e, "p" + i);
            world.add(e, new Transform()).teleport(-10f + 1.5f * i, 0f, 0f);
            CapsuleBody body = world.add(e, new CapsuleBody());
            body.height = 1.7f;
            body.radius = RADIUS;
            world.add(e, new CharacterController()).speed = 3f;
            world.add(e, new Intent());
            world.add(e, new Walker());
            if (crowd) {
                world.add(e, new CrowdAgent()).mode = CrowdAgent.Mode.DESIRED_VELOCITY;
            }
            world.add(e, new Brain()).state = "day";
            world.add(e, new Schedule()).id = "p" + i;
        }
        clock.set(1, 5.5f);
        schedules.settle();
    }

    private void step() {
        world.runPhase(Phase.FIXED, time);
        events.beginFrame();
        events.flush();
    }

    @Test
    void twelvePeopleLiveTenDays() {
        live(false, 10);
    }

    @Test
    void andInACrowd() {
        live(true, 3);
    }

    private void live(boolean crowd, int days) {
        build(crowd);
        var threads = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long[] bytes = new long[86_400];
        List<String> wrong = new ArrayList<>();
        List<String> late = new ArrayList<>();
        float[] latest = new float[FROM.length];
        boolean[][] there = new boolean[PEOPLE][FROM.length];
        double[] nanos = new double[86_400];
        int steps = 0;
        while (clock.day() <= days) {
            if (clock.day() == 2) {
                clock.minutesPerSecond = 4f;
            }
            int day = clock.day();
            long before = threads.getThreadAllocatedBytes(id);
            long begun = System.nanoTime();
            step();
            if (steps < nanos.length) {
                nanos[steps] = System.nanoTime() - begun;
                bytes[steps] = threads.getThreadAllocatedBytes(id) - before;
            }
            steps++;
            if (clock.day() != day) {
                there = new boolean[PEOPLE][FROM.length];
                there(there, FROM.length - 1);
            }
            int part = part(clock.hour());
            if (part >= 0) {
                watch(part, there, latest, late);
            }
            if (steps % 10 == 0) {
                overlaps(wrong);
            }
        }
        Arrays.sort(nanos);
        Arrays.sort(bytes);
        System.out.printf("F3-136, " + (crowd ? "in a crowd" : "alone") + ": hours until all are there, at worst: %s;"
                + " a step with physics: median %.3f ms,"
                + " 99 of 100 under %.3f ms%n", Arrays.toString(latest), nanos[43_200] / 1e6, nanos[85_536] / 1e6);
        assertThat(late).isEmpty();
        if (!crowd) {   // recast4j's crowds make garbage in every step (S3-04)
            assertThat(bytes[43_200]).as("bytes of an ordinary step").isLessThan(64L);
        }
        assertThat(wrong).as("one in another").isEmpty();
    }

    private static int part(float hour) {
        int part = -1;
        for (int i = 0; i < FROM.length; i++) {
            part = hour >= FROM[i] ? i : part;
        }
        return part;
    }

    private static void there(boolean[][] there, int part) {
        for (boolean[] each : there) {
            each[part] = true;
        }
    }

    private void watch(int part, boolean[][] there, float[] latest, List<String> late) {
        float since = clock.hour() - FROM[part];
        for (int i = 0; i < PEOPLE; i++) {
            if (there[i][part]) {
                continue;
            }
            boolean gone = !world.has(people[i], Transform.class);
            boolean field = part == 1 && i < 3;
            String place = new String[] {"work" + i, "well", "work" + (i + 5) % PEOPLE, "table", "bed" + i}[part];
            float near = part == 1 || part == 3 ? 4.5f : 0.6f;   // most of them stand round the table and the well
            boolean right = gone ? field : !field
                    && world.get(people[i], Transform.class).position.dst(places.get(place)) < near;
            if (right) {
                there[i][part] = true;
                latest[part] = Math.max(latest[part], since);
            } else if (since > Math.min(2f, (part + 1 < FROM.length ? FROM[part + 1] : 24f) - FROM[part] - 0.1f)) {
                there[i][part] = true;
                late.add("day " + clock.day() + ", p" + i + " to " + (field ? "field" : place) + ": "
                        + (gone ? "away" : world.get(people[i], Transform.class).position + " "
                        + world.get(people[i], Walker.class).state));
            }
        }
    }

    private void overlaps(List<String> wrong) {
        for (int i = 0; i < PEOPLE && wrong.size() < 10; i++) {
            Transform a = world.get(people[i], Transform.class);
            for (int k = i + 1; k < PEOPLE && a != null; k++) {
                Transform b = world.get(people[k], Transform.class);
                if (b != null && a.position.dst(b.position) < 2f * RADIUS - 0.1f) {
                    wrong.add("day " + clock.day() + ", " + clock.hour() + ": p" + i + " and p" + k + " at "
                            + a.position + " and " + b.position);
                }
            }
        }
    }
}
