package dev.ember3d.spike.s302;

import com.badlogic.gdx.math.RandomXS128;
import java.util.Arrays;
import java.util.Locale;
import java.util.function.LongSupplier;
import jolt.JoltNew;
import jolt.RRayCast;
import jolt.enums.EBodyType;
import jolt.enums.EGroundState;
import jolt.enums.EMotionType;
import jolt.geometry.Plane;
import jolt.geometry.TriangleList;
import jolt.math.Mat44;
import jolt.math.Vec3;
import jolt.physics.body.Body;
import jolt.physics.body.BodyID;
import jolt.physics.character.CharacterVirtual;
import jolt.physics.character.CharacterVirtualSettings;
import jolt.physics.character.ExtendedUpdateSettings;
import jolt.physics.collision.CastShapeClosestHitCollisionCollector;
import jolt.physics.collision.ContactListenerEm;
import jolt.physics.collision.ContactManifold;
import jolt.physics.collision.ContactSettings;
import jolt.physics.collision.NarrowPhaseQuery;
import jolt.physics.collision.RShapeCast;
import jolt.physics.collision.RayCastResult;
import jolt.physics.collision.shape.BoxShape;
import jolt.physics.collision.shape.CapsuleShape;
import jolt.physics.collision.shape.MeshShapeSettings;
import jolt.physics.collision.shape.RotatedTranslatedShapeSettings;
import jolt.physics.collision.shape.Shape;
import jolt.physics.collision.shape.ShapeCastSettings;
import jolt.physics.collision.shape.SphereShape;
import jolt.physics.constraints.HingeConstraint;
import jolt.physics.constraints.HingeConstraintSettings;
import jolt.physics.constraints.TwoBodyConstraint;

/** The tests of spike S3-02, without graphics. Each returns one line for the log and the caption. */
final class SpikeTests {

    static final float STEP = 1f / 60f;
    static final int BODIES = 200;
    static final int STEPS = 600;
    private static final int FALLING = 120;
    private static final float HEIGHT = 1.8f;
    private static final float RADIUS = 0.4f;

    private SpikeTests() {
    }

    private static String f(String format, Object... args) {
        return String.format(Locale.ROOT, format, args);
    }

    private static double ms(double nanos) {
        return nanos / 1e6;
    }

    static String load() {
        return f("Natives loaded in %.1f ms, %d cores", ms(JoltWorld.load()),
                Runtime.getRuntime().availableProcessors());
    }

    // ---- the heap of bodies -----------------------------------------------------------------------------------

    /** The same ground as models/ground.gltf. */
    private static float height(float x, float z) {
        return 0.35f * (float) StrictMath.sin(x * 0.6f) * (float) StrictMath.cos(z * 0.5f);
    }

    private static float[] ground() {
        float[] out = new float[24 * 24 * 18];
        int n = 0;
        for (int i = 0; i < 24; i++) {
            for (int j = 0; j < 24; j++) {
                float x = i - 12f;
                float z = j - 12f;
                float[][] c = {{x, z}, {x, z + 1f}, {x + 1f, z + 1f}, {x, z}, {x + 1f, z + 1f}, {x + 1f, z}};
                for (float[] p : c) {
                    out[n++] = p[0];
                    out[n++] = height(p[0], p[1]);
                    out[n++] = p[1];
                }
            }
        }
        return out;
    }

    /** Body 0 is the ground; 1 to 200 are, in turn, boxes (0.6 m), spheres (r 0.3) and capsules (r 0.25, 1 m). */
    static JoltWorld heap(int threads) {
        JoltWorld world = new JoltWorld(threads);
        TriangleList triangles = JoltWorld.triangles(ground());
        // Not JoltNew.MeshShapeSettings: its result is marked as not owned, so it can never be freed.
        MeshShapeSettings mesh = new MeshShapeSettings(triangles);
        Shape ground = Shape.native_new();
        ground.native_copy(mesh.Create().Get());
        world.shape(ground);
        mesh.dispose();
        triangles.dispose();
        world.body(ground, 0f, 0f, 0f, EMotionType.Static, false);
        world.v.Set(0.3f, 0.3f, 0.3f);
        Shape[] kinds = {world.shape(new BoxShape(world.v)), world.shape(new SphereShape(0.3f)),
                world.shape(new CapsuleShape(0.25f, 0.25f))};
        RandomXS128 random = new RandomXS128(302L);
        for (int i = 0; i < BODIES; i++) {
            float x = (i % 5 - 2) * 0.9f + random.nextFloat() * 0.1f;
            float z = (i / 5 % 5 - 2) * 0.9f + random.nextFloat() * 0.1f;
            world.body(kinds[i % 3], x, 2f + (i / 25) * 1.1f, z, EMotionType.Dynamic, false);
        }
        world.system.OptimizeBroadPhase();
        return world;
    }

    private static long hash(float[] poses) {
        long h = 0xcbf29ce484222325L;
        for (float p : poses) {
            h = (h ^ Float.floatToIntBits(p)) * 0x100000001b3L;
        }
        return h;
    }

    private static String threads(int threads) {
        return threads == 0 ? "no workers" : threads < 0 ? "all cores" : threads + " workers";
    }

    static String bodies(int threads) {
        float[] poses = new float[(BODIES + 1) * 7];
        long[] step = new long[STEPS];
        long read = 0L;
        long garbage;
        int active;
        String early;
        boolean[] gone = new boolean[BODIES + 1];
        int rolledOff = 0;
        int fellThrough = 0;
        try (JoltWorld world = heap(threads)) {
            garbage = -SpikeDemo.allocatedBytes.getAsLong();
            world.poses(poses);
            StringBuilder hashes = new StringBuilder(f("%08x", (int) hash(poses)));
            for (int i = 0; i < STEPS; i++) {
                long t0 = System.nanoTime();
                world.step();
                long t1 = System.nanoTime();
                world.poses(poses);
                step[i] = t1 - t0;
                read += System.nanoTime() - t1;
                if (i == 0 || i == 19 || i == 39 || i == 59 || i == 119) {
                    hashes.append(f(" %08x", (int) hash(poses)));
                }
                for (int b = 1; b <= BODIES; b++) {
                    if (!gone[b] && poses[b * 7 + 1] < -1f) {
                        gone[b] = true;
                        if (Math.max(Math.abs(poses[b * 7]), Math.abs(poses[b * 7 + 2])) < 11.9f) {
                            fellThrough++;
                        } else {
                            rolledOff++;
                        }
                    }
                }
            }
            garbage += SpikeDemo.allocatedBytes.getAsLong();
            early = hashes.toString();
            active = world.system.GetNumActiveBodies(EBodyType.RigidBody);
        }
        long[] falling = Arrays.copyOfRange(step, 0, FALLING);
        long[] late = Arrays.copyOfRange(step, STEPS - 60, STEPS);
        Arrays.sort(falling);
        Arrays.sort(late);
        return f("%d bodies, %s: falling %.2f ms median, %.2f p95, %.2f worst; at 9-10 s %.2f (%d awake); reading "
                        + "poses %.3f ms; garbage %d B per step; rolled off %d, FELL THROUGH %d; hash %016x, "
                        + "at steps 0 1 20 40 60 120: %s",
                BODIES, threads(threads), ms(falling[FALLING / 2]), ms(falling[FALLING * 95 / 100]),
                ms(falling[FALLING - 1]), ms(late[30]), active, ms(read / (double) STEPS),
                garbage / STEPS, rolledOff, fellThrough, hash(poses), early);
    }

    // ---- queries ------------------------------------------------------------------------------------------------

    static String queries() {
        try (JoltWorld world = heap(0)) {
            for (int i = 0; i < 240; i++) {
                world.step();
            }
            NarrowPhaseQuery query = world.system.GetNarrowPhaseQuery();
            RRayCast ray = new RRayCast();
            CapsuleShape capsule = world.shape(new CapsuleShape(0.5f, RADIUS));
            ShapeCastSettings settings = new ShapeCastSettings();
            Vec3 one = JoltNew.Vec3(1f, 1f, 1f);
            Vec3 zero = JoltNew.Vec3(0f, 0f, 0f);
            RandomXS128 random = new RandomXS128(7L);
            long rays = 0L;
            long sweeps = 0L;
            int rayHits = 0;
            int sweepHits = 0;
            for (int s = 0; s < 120; s++) {
                long t0 = System.nanoTime();
                for (int i = 0; i < 100; i++) {
                    RayCastResult hit = new RayCastResult();
                    world.v.Set(random.nextFloat() * 10f - 5f, 10f, random.nextFloat() * 10f - 5f);
                    world.w.Set(0f, -20f, 0f);
                    ray.set_mOrigin(world.v);
                    ray.set_mDirection(world.w);
                    rayHits += query.CastRay(ray, hit) && hit.get_mFraction() < 1f ? 1 : 0;
                    hit.dispose();
                }
                long t1 = System.nanoTime();
                for (int i = 0; i < 20; i++) {
                    world.v.Set(random.nextFloat() * 10f - 5f, 10f, random.nextFloat() * 10f - 5f);
                    world.w.Set(0f, -20f, 0f);
                    Mat44 start = Mat44.sTranslation(world.v);
                    RShapeCast cast = new RShapeCast(capsule, one, start, world.w);
                    CastShapeClosestHitCollisionCollector closest = new CastShapeClosestHitCollisionCollector();
                    query.CastShape(cast, settings, zero, closest, world.broadFilter, world.layerFilter,
                            world.bodyFilter, world.shapeFilter);
                    sweepHits += closest.HadHit() ? 1 : 0;
                    closest.dispose();
                    cast.dispose();
                }
                rays += t1 - t0;
                sweeps += System.nanoTime() - t1;
            }
            ray.dispose();
            settings.dispose();
            one.dispose();
            zero.dispose();
            return f("Queries per step: 100 rays %.3f ms (%d of 12000 hit), 20 capsule sweeps %.3f ms (%d of 2400 hit)",
                    ms(rays / 120d), rayHits, ms(sweeps / 120d), sweepHits);
        }
    }

    // ---- the character ------------------------------------------------------------------------------------------

    /** A capsule on Jolt's CharacterVirtual. Its position is at its feet. */
    private static final class Walker implements AutoCloseable {
        final JoltWorld world;
        final CharacterVirtual character;
        final ExtendedUpdateSettings update = new ExtendedUpdateSettings();
        final Vec3 gravity = JoltNew.Vec3(0f, -9.81f, 0f);
        final Vec3 velocity = JoltNew.Vec3(0f, 0f, 0f);
        float x;
        float y;
        float z;
        /** The ground's speed, kept in the air: a platform that starts down leaves the character there for a step. */
        float carriedX;
        float carriedZ;
        long nanos;
        int steps;

        Walker(JoltWorld world, float x, float y, float z) {
            this.world = world;
            CapsuleShape capsule = world.shape(new CapsuleShape(HEIGHT / 2f - RADIUS, RADIUS));
            world.v.Set(0f, HEIGHT / 2f, 0f);
            RotatedTranslatedShapeSettings raised = JoltNew.RotatedTranslatedShapeSettings(world.v, world.q, capsule);
            Shape standing = Shape.native_new();
            standing.native_copy(raised.Create().Get());
            world.shape(standing);
            raised.dispose();
            CharacterVirtualSettings settings = new CharacterVirtualSettings();
            settings.set_mShape(standing);
            settings.set_mMaxSlopeAngle((float) Math.toRadians(50));
            world.v.Set(0f, 1f, 0f);
            Plane lower = new Plane(world.v, -RADIUS);
            settings.set_mSupportingVolume(lower);
            world.v.Set(x, y, z);
            character = new CharacterVirtual(settings, world.v, world.q, world.system);
            lower.dispose();
            settings.dispose();
            world.v.Set(0f, 0.45f, 0f);
            update.set_mWalkStairsStepUp(world.v);
            read();
        }

        /** One step with a wanted speed along X and Z, as Jolt's own sample moves its character. */
        void step(float wantedX, float wantedZ) {
            long t0 = System.nanoTime();
            character.UpdateGroundVelocity();
            Vec3 ground = character.GetGroundVelocity();
            float gy = ground.GetY();
            if (character.GetGroundState() == EGroundState.OnGround) {
                carriedX = ground.GetX();
                carriedZ = ground.GetZ();
            }
            float vy = character.GetLinearVelocity().GetY();
            if (character.GetGroundState() == EGroundState.OnGround && vy - gy < 0.1f) {
                velocity.Set(carriedX + wantedX, gy, carriedZ + wantedZ);
            } else {
                velocity.Set(carriedX + wantedX, vy - 9.81f * STEP, carriedZ + wantedZ);
            }
            character.SetLinearVelocity(velocity);
            character.ExtendedUpdate(STEP, gravity, update, world.broadFilter, world.layerFilter, world.bodyFilter,
                    world.shapeFilter, world.temp);
            read();
            nanos += System.nanoTime() - t0;
            steps++;
        }

        private void read() {
            Vec3 p = character.GetPosition();
            x = p.GetX();
            y = p.GetY();
            z = p.GetZ();
        }

        @Override
        public void close() {
            character.dispose();
            update.dispose();
            gravity.dispose();
            velocity.dispose();
        }
    }

    private static int box(JoltWorld world, float hx, float hy, float hz, float x, float y, float z,
            EMotionType motion) {
        world.v.Set(hx, hy, hz);
        return world.body(world.shape(new BoxShape(world.v)), x, y, z, motion, false);
    }

    /** An 8 m long ramp that starts at the floor at z = 4 and rises along +Z. */
    private static void ramp(JoltWorld world, float degrees) {
        double a = Math.toRadians(degrees);
        float cos = (float) Math.cos(a);
        float sin = (float) Math.sin(a);
        world.q.Set((float) Math.sin(-a / 2), 0f, 0f, (float) Math.cos(-a / 2));
        box(world, 1.5f, 0.25f, 4f, 0f, 4f * sin - 0.25f * cos, 4f + 4f * cos + 0.25f * sin, EMotionType.Static);
        world.noRotation();
    }

    static String character() {
        StringBuilder out = new StringBuilder("Character:");
        long nanos = 0L;
        int steps = 0;
        boolean all = true;
        float[] slopes = {30f, 45f, 60f};
        float[] stairs = {0.2f, 0.4f, 0.8f};
        for (int i = 0; i < 6; i++) {
            try (JoltWorld world = new JoltWorld(0)) {
                box(world, 10f, 0.5f, 20f, 0f, -0.5f, 10f, EMotionType.Static);
                float goal;
                if (i < 3) {
                    ramp(world, slopes[i]);
                    goal = 6f * (float) Math.sin(Math.toRadians(slopes[i]));
                } else {
                    box(world, 1.5f, stairs[i - 3] / 2f, 3f, 0f, stairs[i - 3] / 2f, 7f, EMotionType.Static);
                    goal = stairs[i - 3] - 0.05f;
                }
                world.step();
                try (Walker walker = new Walker(world, 0f, 0.1f, 0f)) {
                    float top = 0f;
                    float low = 0f;
                    for (int s = 0; s < 300; s++) {
                        walker.step(0f, 4f);
                        if (walker.z < 12f) {
                            top = Math.max(top, walker.y);
                            low = Math.min(low, walker.y);
                        }
                    }
                    boolean up = top > goal;
                    boolean right = up == (i != 2 && i != 5) && low > -0.1f;
                    all &= right;
                    out.append(i < 3 ? f(" %.0f deg", slopes[i]) : f(" step %.1f", stairs[i - 3]))
                            .append(up ? " up" : " stopped").append(f(" (top %.2f)", top))
                            .append(right ? "," : " WRONG,");
                    nanos += walker.nanos;
                    steps += walker.steps;
                }
            }
        }
        try (JoltWorld world = new JoltWorld(0)) {   // standing on 30 degrees
            box(world, 10f, 0.5f, 20f, 0f, -0.5f, 10f, EMotionType.Static);
            ramp(world, 30f);
            world.step();
            try (Walker walker = new Walker(world, 0f, 2.4f, 7f)) {
                for (int s = 0; s < 60; s++) {
                    walker.step(0f, 0f);
                }
                float y = walker.y;
                float z = walker.z;
                for (int s = 0; s < 300; s++) {
                    walker.step(0f, 0f);
                }
                float slid = (float) Math.hypot(walker.y - y, walker.z - z);
                boolean right = slid < 0.02f && y > 1f;
                out.append(f(" on 30 deg at y %.2f slid %.3f m in 5 s%s,", y, slid, right ? "" : " WRONG"));
                all &= right;
            }
        }
        String platform = platform();
        all &= !platform.contains("WRONG");
        return out + platform + f(" | %.3f ms per step | %s", ms(nanos / (double) steps),
                all ? "ALL RIGHT" : "NOT ALL RIGHT");
    }

    /** Stands on a platform that moves 2 m sideways and up and down for 10 seconds. */
    private static String platform() {
        try (JoltWorld world = new JoltWorld(0)) {
            box(world, 10f, 0.5f, 10f, 0f, -0.5f, 0f, EMotionType.Static);
            BodyID platform = world.ids.get(box(world, 2f, 0.25f, 2f, 0f, 1f, 0f, EMotionType.Kinematic));
            world.step();
            try (Walker walker = new Walker(world, 0f, 1.3f, 0f)) {
                float away = 0f;
                float gap = 0f;
                float landed = 0f;
                for (int s = 1; s <= 600; s++) {
                    float t = s * STEP;
                    float px = 2f * (float) Math.sin(t);
                    float py = 2f - (float) Math.cos(t * 1.3f);
                    world.v.Set(px, py, 0f);
                    world.bodies.MoveKinematic(platform, world.v, world.q, STEP);
                    world.step();
                    walker.step(0f, 0f);
                    if (s == 60) {
                        landed = walker.x - px;   // it falls the first 5 cm while the platform moves on
                    }
                    if (s > 60) {
                        away = Math.max(away, Math.abs(walker.x - px - landed));
                        gap = Math.max(gap, Math.abs(walker.y - (py + 0.25f)));
                    }
                }
                boolean right = away < 0.05f && gap < 0.05f;
                return f(" platform: at most %.3f m of drift sideways, %.3f m in height%s", away, gap,
                        right ? "" : " WRONG");
            }
        }
    }

    // ---- trigger, joint, callbacks ------------------------------------------------------------------------------

    static String triggerAndJoint() {
        try (JoltWorld world = new JoltWorld(0)) {
            box(world, 10f, 0.5f, 10f, 0f, -0.5f, 0f, EMotionType.Static);
            world.v.Set(1f, 0.5f, 1f);
            BodyID sensor = world.ids.get(world.body(world.shape(new BoxShape(world.v)), 0f, 3f, 0f,
                    EMotionType.Static, true));
            BodyID ball = world.ids.get(world.body(world.shape(new SphereShape(0.3f)), 0f, 6f, 0f,
                    EMotionType.Dynamic, false));
            BodyID frame = world.ids.get(box(world, 0.05f, 1f, 0.05f, 4f, 1.05f, 0f, EMotionType.Static));
            BodyID door = world.ids.get(box(world, 0.05f, 1f, 0.5f, 4f, 1.05f, 0.6f, EMotionType.Dynamic));
            HingeConstraintSettings hinge = new HingeConstraintSettings();
            world.v.Set(4f, 1.05f, 0.07f);
            hinge.set_mPoint1(world.v);
            hinge.set_mPoint2(world.v);
            world.v.Set(0f, 1f, 0f);
            hinge.set_mHingeAxis1(world.v);
            hinge.set_mHingeAxis2(world.v);
            world.v.Set(0f, 0f, 1f);
            hinge.set_mNormalAxis1(world.v);
            hinge.set_mNormalAxis2(world.v);
            hinge.set_mLimitsMin((float) Math.toRadians(-90));
            hinge.set_mLimitsMax((float) Math.toRadians(90));
            TwoBodyConstraint made = TwoBodyConstraint.native_new();
            made.native_copy(world.bodies.CreateConstraint(hinge, frame, door));
            world.system.AddConstraint(made);
            hinge.dispose();
            HingeConstraint joint = HingeConstraint.native_new();
            joint.native_copy(made);
            world.v.Set(3f, 0f, 0f);
            world.bodies.SetLinearVelocity(door, world.v);
            int entered = -1;
            int left = -1;
            float widest = 0f;
            for (int s = 0; s < 180; s++) {
                world.step();
                boolean in = world.system.WereBodiesInContact(sensor, ball);
                if (in && entered < 0) {
                    entered = s;
                } else if (!in && entered >= 0 && left < 0) {
                    left = s;
                }
                widest = Math.max(widest, Math.abs(joint.GetCurrentAngle()));
            }
            float ballY = world.bodies.GetPosition(ball).GetY();
            world.system.RemoveConstraint(made);
            boolean right = entered > 0 && left > entered && Math.abs(ballY - 0.3f) < 0.05f && widest > 1.4f
                    && widest < 1.7f;
            return f("Trigger: in at step %d, out at %d, ball ends at y %.2f. "
                            + "Hinge: opened %.0f degrees (limit 90). %s",
                    entered, left, ballY, Math.toDegrees(widest), right ? "RIGHT" : "WRONG");
        }
    }

    static String contacts(int threads) {
        int[] calls = new int[2];
        boolean[] other = new boolean[1];
        Thread mine = Thread.currentThread();
        try (JoltWorld world = heap(threads)) {
            ContactListenerEm listener = new ContactListenerEm() {
                @Override
                protected void OnContactAdded(Body a, Body b, ContactManifold manifold, ContactSettings settings) {
                    calls[0]++;
                    other[0] |= Thread.currentThread() != mine;
                }

                @Override
                protected void OnContactPersisted(Body a, Body b, ContactManifold manifold, ContactSettings settings) {
                    calls[1]++;
                }
            };
            world.system.SetContactListener(listener);
            long t0 = System.nanoTime();
            for (int i = 0; i < 300; i++) {
                world.step();
            }
            double perStep = ms((System.nanoTime() - t0) / 300d);
            world.system.SetContactListener(ContactListenerEm.NULL);
            listener.dispose();
            return f("Contact callbacks, %s: %d added, %d persisted, %.2f ms per step, other Java thread seen: %s",
                    threads(threads), calls[0], calls[1], perStep, other[0]);
        }
    }

    // ---- memory -------------------------------------------------------------------------------------------------

    /** Scenes made and destroyed in batches of 500; then 500 that each lose a mesh's settings, as a control. */
    static String memory(LongSupplier processBytes) {
        long[] at = new long[5];
        for (int round = 0; round < 5; round++) {
            for (int i = 0; i < (round == 0 ? 100 : 500); i++) {
                try (JoltWorld world = heap(0); Walker walker = new Walker(world, 8f, 2f, 8f)) {
                    for (int s = 0; s < 5; s++) {
                        world.step();
                        walker.step(1f, 0f);
                    }
                }
                if (round == 4) {
                    TriangleList triangles = JoltWorld.triangles(ground());
                    JoltNew.MeshShapeSettings(triangles);   // cannot be freed
                    triangles.dispose();
                }
            }
            System.gc();
            at[round] = processBytes.getAsLong();
        }
        return f("Memory after 100, 600, 1100, 1600 scenes: %.1f, %.1f, %.1f, %.1f MB (%.1f KB per scene); "
                        + "control with a leak, 500 more: %.1f MB (%.1f KB per scene)",
                at[0] / 1048576d, at[1] / 1048576d,
                at[2] / 1048576d, at[3] / 1048576d, (at[3] - at[0]) / 1024d / 1500d, at[4] / 1048576d,
                (at[4] - at[3]) / 1024d / 500d);
    }
}
