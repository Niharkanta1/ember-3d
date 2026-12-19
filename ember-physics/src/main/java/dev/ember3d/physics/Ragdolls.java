package dev.ember3d.physics;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.ObjectMap;
import dev.ember3d.animation.Bones;
import dev.ember3d.animation.PoseOverride;
import dev.ember3d.animation.PoseSource;
import dev.ember3d.assets.Assets;
import dev.ember3d.core.Log;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.render.Model;
import java.util.Objects;

/**
 * Makes and runs {@link Ragdoll}s (F3-089). A ragdoll is made in the render pass, from the pose the model shows: the
 * frame after the component is added, the bones are read once more, so each part starts as fast as its bone moved,
 * and nothing jumps. Each part is an entity of its own with a capsule {@link RigidBody} and a {@code SWING_TWIST}
 * {@link Joint} to its parent part; parent and child pass through each other, and so do the pairs the data names. In
 * every frame after, the parts' poses are written to the bones through a {@link PoseOverride}. At most
 * {@link #maxRagdolls} are active; a new one ends the oldest.
 *
 * <pre>{@code
 * world().addSystem(new PhysicsSystem(world(), physics));
 * world().addSystem(new Ragdolls(physics, assets, events));
 * }</pre>
 */
@PublicApi
public final class Ragdolls extends EntitySystem implements PoseSource {

    private static final Log LOG = Log.get("physics");
    /** A ragdoll younger than this is not checked for sleep: its bodies are being made. */
    private static final float SETTLING = 0.5f;
    /** Frames to wait for the render pass to read a pose before giving up. */
    private static final int PATIENCE = 30;

    /** Ragdolls at once; starts at {@link PhysicsConfig#maxRagdolls}. */
    public int maxRagdolls;

    private final Physics physics;
    private final Assets assets;
    private final EventBus events;
    private final ObjectMap<String, RagdollData> data = new ObjectMap<>();
    /** Active ragdolls, oldest first. */
    private final IntArray active = new IntArray(true, 8);
    private final Matrix4 m = new Matrix4();
    private final Vector3 p = new Vector3();
    private final Vector3 s = new Vector3();
    private final Vector3 a = new Vector3();
    private final Quaternion r = new Quaternion();
    private long made;
    private long writeNanos;

    public Ragdolls(Physics physics, Assets assets, EventBus events) {
        super(Phase.UPDATE, physics.world().family(Ragdoll.class, Transform.class));
        this.physics = Objects.requireNonNull(physics, "physics");
        this.assets = Objects.requireNonNull(assets, "assets");
        this.events = Objects.requireNonNull(events, "events");
        maxRagdolls = physics.maxRagdolls;
    }

    /** Ragdolls whose parts move now. */
    public int activeCount() {
        return active.size;
    }

    /** Milliseconds spent writing bones since the last call, and resets it. */
    public float takeWriteMillis() {
        float ms = writeNanos / 1e6f;
        writeNanos = 0L;
        return ms;
    }

    // ---- the update ----

    @Override
    protected void process(int entity, float delta) {
        Ragdoll r = world().get(entity, Ragdoll.class);
        switch (r.state) {
            case Ragdoll.NEW -> start(entity, r);
            case Ragdoll.WAITING, Ragdoll.MEASURING -> {
                if (++r.age > PATIENCE) {   // counts frames here
                    fail(entity, r, "its model is not drawn with a skeleton, so the ragdoll was not made");
                }
            }
            case Ragdoll.ACTIVE -> run(entity, r, delta);
            default -> { }
        }
    }

    private void start(int entity, Ragdoll r) {
        if (!world().has(entity, Model.class)) {
            throw new IllegalStateException(physics.name(entity) + ": a Ragdoll needs an animated Model");
        }
        r.spec = spec(entity, r.data);
        PoseOverride o = world().get(entity, PoseOverride.class);
        if (o == null) {
            o = world().add(entity, new PoseOverride());
        }
        o.source = this;
        r.state = Ragdoll.WAITING;
        r.age = 0f;
    }

    private RagdollData spec(int entity, String id) {
        if (id == null) {
            throw new IllegalStateException(physics.name(entity) + ": Ragdoll.data names no ragdoll");
        }
        RagdollData d = data.get(id);
        if (d == null) {
            if (!assets.contains(id)) {
                throw new IllegalStateException(physics.name(entity) + ": Ragdoll.data \"" + id
                        + "\" is not in the manifest");
            }
            String where = assets.path(id) != null ? assets.path(id) : id;
            d = RagdollData.parse(id, assets.get(id, JsonValue.class), where);
            data.put(id, d);
        }
        return d;
    }

    private void run(int entity, Ragdoll r, float delta) {
        r.age += delta;
        if (!r.apartDone && r.spec.apart.length > 0 && physics.hasBody(r.parts[0])) {
            for (int i = 0; i < r.spec.apart.length; i += 2) {
                physics.keepApart(r.parts[r.spec.apart[i]], r.parts[r.spec.apart[i + 1]]);
            }
            r.apartDone = true;
        }
        Transform root = world().get(r.parts[0], Transform.class);
        world().get(entity, Transform.class).position.set(root.position).add(r.rootOffset);
        if (r.age >= r.life || r.age > SETTLING && asleep(r)) {
            end(entity, r);
        }
    }

    private boolean asleep(Ragdoll r) {
        for (int part : r.parts) {
            if (!physics.hasBody(part) || physics.isAwake(part)) {
                return false;
            }
        }
        return true;
    }

    // ---- the render pass ----

    @Override
    public boolean pose(int entity, Bones bones, float delta) {
        Ragdoll r = world().isAlive(entity) ? world().get(entity, Ragdoll.class) : null;
        if (r == null) {
            return false;
        }
        switch (r.state) {
            case Ragdoll.WAITING -> {
                if (!find(entity, r, bones)) {
                    return false;
                }
                RagdollData.Part[] spec = r.spec.parts;
                r.before = new float[spec.length * 3];
                for (int i = 0; i < spec.length; i++) {
                    bones.world(r.bones[i], m).getTranslation(p);
                    r.before[i * 3] = p.x;
                    r.before[i * 3 + 1] = p.y;
                    r.before[i * 3 + 2] = p.z;
                }
                r.state = Ragdoll.MEASURING;
                return false;   // the animation poses this frame once more
            }
            case Ragdoll.MEASURING -> {
                build(entity, r, bones, delta);
                return true;
            }
            case Ragdoll.ACTIVE -> {
                long start = System.nanoTime();
                write(r, bones);
                writeNanos += System.nanoTime() - start;
                return true;
            }
            case Ragdoll.FROZEN -> {
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    private boolean find(int entity, Ragdoll r, Bones bones) {
        RagdollData.Part[] spec = r.spec.parts;
        r.bones = new int[spec.length];
        for (int i = 0; i < spec.length; i++) {
            r.bones[i] = bones.find(spec[i].bone);
            if (r.bones[i] < 0) {
                Model model = world().get(entity, Model.class);
                fail(entity, r, "the bone \"" + spec[i].bone + "\" of " + r.spec.id + " is not in "
                        + (model == null ? "the model" : model.asset));
                return false;
            }
        }
        return true;
    }

    /** Makes the parts where the bones are now, each moving as its bone moved since the last frame. */
    private void build(int entity, Ragdoll r, Bones bones, float delta) {
        RagdollData.Part[] spec = r.spec.parts;
        int n = spec.length;
        r.parts = new int[n];
        r.scale = new float[n * 3];
        r.half = new float[n];
        float dt = Math.max(delta, 1e-3f);
        int pushed = nearest(r, bones);
        float total = 0f;
        for (RagdollData.Part part : spec) {
            total += part.mass;
        }
        world().remove(entity, CapsuleBody.class);
        world().remove(entity, RigidBody.class);
        for (int i = 0; i < n; i++) {
            RagdollData.Part part = spec[i];
            bones.world(r.bones[i], m);
            m.getTranslation(p);
            m.getRotation(this.r, true);
            m.getScale(s);
            r.scale[i * 3] = s.x;
            r.scale[i * 3 + 1] = s.y;
            r.scale[i * 3 + 2] = s.z;
            float size = s.y;
            float radius = part.radius * Math.max(s.x, s.z);
            float half = (part.offset + part.length / 2f) * size;
            r.half[i] = half;
            int e = world().create();
            Transform t = world().add(e, new Transform());
            t.rotation.set(this.r);
            t.teleport(a.set(0f, half, 0f).mul(this.r).add(p));
            RigidBody body = world().add(e, new RigidBody());
            body.type = RigidBody.Type.DYNAMIC;
            body.shape = RigidBody.Shape.CAPSULE;
            body.radius = radius;
            body.height = Math.max(part.length * size, 2f * radius + 0.02f);
            body.mass = r.mass * part.mass / total;
            body.friction = 0.7f;
            body.angularDamping = 0.4f;
            body.fast = part.fast;
            body.layer = r.layer;
            body.mask = r.mask;
            body.startVelocity.set((p.x - r.before[i * 3]) / dt, (p.y - r.before[i * 3 + 1]) / dt,
                    (p.z - r.before[i * 3 + 2]) / dt);
            // half the push moves the whole body, half the part it hit: thrown, and turned by where it hit
            body.startVelocity.mulAdd(r.push, 0.5f / r.mass);
            if (i == pushed) {
                body.startVelocity.mulAdd(r.push, 0.5f / body.mass);
            }
            if (part.parent >= 0) {
                Joint joint = world().add(e, new Joint());
                joint.type = Joint.Type.SWING_TWIST;
                joint.other = world().ref(r.parts[part.parent]);
                joint.anchor.set(0f, -half, 0f);   // the bone's origin
                joint.axis.set(0f, 1f, 0f);
                joint.swing = part.swing;
                joint.min = part.twistMin;
                joint.max = part.twistMax;
            }
            r.parts[i] = e;
        }
        Transform own = world().get(entity, Transform.class);
        r.rootOffset.set(own.position).sub(world().get(r.parts[0], Transform.class).position);
        r.state = Ragdoll.ACTIVE;
        r.age = 0f;
        r.apartDone = false;
        r.started = made++;
        active.add(entity);
        while (active.size > Math.max(1, maxRagdolls)) {
            int oldest = active.first();
            end(oldest, world().get(oldest, Ragdoll.class));
        }
        write(r, bones);
    }

    /** The part nearest {@link Ragdoll#pushAt}, or the root part for zero. */
    private int nearest(Ragdoll r, Bones bones) {
        if (r.pushAt.isZero()) {
            return 0;
        }
        int best = 0;
        float least = Float.MAX_VALUE;
        for (int i = 0; i < r.bones.length; i++) {
            float d = bones.world(r.bones[i], m).getTranslation(p).dst2(r.pushAt);
            if (d < least) {
                least = d;
                best = i;
            }
        }
        return best;
    }

    /** Writes the parts' poses to their bones: one matrix each, then the skin. */
    private void write(Ragdoll r, Bones bones) {
        for (int i = 0; i < r.parts.length; i++) {
            Transform t = world().get(r.parts[i], Transform.class);
            a.set(0f, -r.half[i], 0f).mul(t.rotation).add(t.position);
            m.set(a, t.rotation, s.set(r.scale[i * 3], r.scale[i * 3 + 1], r.scale[i * 3 + 2]));
            bones.setWorld(r.bones[i], m);
        }
        bones.apply();
    }

    // ---- ending ----

    private void end(int entity, Ragdoll r) {
        active.removeValue(entity);
        if (r.parts != null) {
            if (r.apartDone) {
                for (int i = 0; i < r.spec.apart.length; i += 2) {
                    physics.letMeet(r.parts[r.spec.apart[i]], r.parts[r.spec.apart[i + 1]]);
                }
            }
            for (int part : r.parts) {
                if (world().isAlive(part)) {
                    world().destroy(part);
                }
            }
        }
        if (r.freezeWhenAsleep) {
            r.state = Ragdoll.FROZEN;
            events.queue(new RagdollEnded(entity, true));
        } else {
            r.state = Ragdoll.FAILED;
            world().destroy(entity);
            events.queue(new RagdollEnded(entity, false));
        }
    }

    private void fail(int entity, Ragdoll r, String why) {
        LOG.error(physics.name(entity) + ": " + why);
        r.state = Ragdoll.FAILED;
        PoseOverride o = world().get(entity, PoseOverride.class);
        if (o != null && o.source == this) {
            o.source = null;
        }
        events.queue(new RagdollEnded(entity, false));
    }

    @Override
    protected void removed() {
        active.clear();
    }
}
