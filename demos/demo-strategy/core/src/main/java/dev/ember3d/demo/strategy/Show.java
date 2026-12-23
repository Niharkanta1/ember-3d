package dev.ember3d.demo.strategy;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.animation.BakedAnimator;
import dev.ember3d.audio.Audio;
import dev.ember3d.core.Phase;
import dev.ember3d.core.Time;
import dev.ember3d.ecs.EntityRef;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Died;
import dev.ember3d.kit.common.Team;
import dev.ember3d.kit.selection.OrderQueue;
import dev.ember3d.kit.strategy.BuildSystem;
import dev.ember3d.kit.strategy.Building;
import dev.ember3d.kit.strategy.BuildingGone;
import dev.ember3d.kit.strategy.FogOfWar;
import dev.ember3d.kit.strategy.Gatherer;
import dev.ember3d.kit.strategy.ShotFlies;
import dev.ember3d.kit.strategy.Unit;
import dev.ember3d.kit.strategy.UnitFighter;
import dev.ember3d.render.DetailLevels;
import dev.ember3d.render.Model;

/** What one sees and hears of the units: their clips and colours, arrows, the fallen. */
final class Show extends EntitySystem {

    static final Color[] COLOURS = {new Color(0.30f, 0.50f, 1f, 1f), new Color(0.95f, 0.26f, 0.20f, 1f),
        new Color(0.30f, 0.75f, 0.32f, 1f), new Color(0.98f, 0.75f, 0.20f, 1f)};
    private static final Color NOBODY = new Color(1f, 1f, 1f, 1f);
    private static final String IDLE = "Idle";
    private static final String RUN = "Running_A";
    private static final String CHOP = "1H_Melee_Attack_Chop";
    private static final String SLICE = "1H_Melee_Attack_Slice_Diagonal";
    private static final String SHOOT = "2H_Ranged_Shoot";
    private static final String DIE = "Death_A";
    private static final float LIES = 2.2f;
    private static final float SINKS = 0.8f;
    private static final float RUNS = 3.6f;    // metres a second of the clip as it is

    /** Somebody who has fallen, for a while. */
    private static final class Fallen {
        int entity;
        float age;
    }

    private static final class Shot {
        int entity;
        EntityRef target;
        final Vector3 from = new Vector3();
        final Vector3 to = new Vector3();
        float age;
        float lasts;
    }

    private final Field field;
    private final FogOfWar eyes;
    private final Audio audio;
    private final Time time;
    private final Color[] colours;
    private final Array<Fallen> fallen = new Array<>();
    private final Array<Shot> shots = new Array<>();
    private final IntArray idleShots = new IntArray();
    private final Vector3 at = new Vector3();
    private final int[] struck = new int[4096];
    private float quiet;

    /** @param audio null for silence */
    Show(Field field, FogOfWar eyes, Time time, Audio audio, Setup setup) {
        super(Phase.UPDATE, field.world.family(Team.class, Model.class, Transform.class));
        this.field = field;
        this.eyes = eyes;
        this.audio = audio;
        this.time = time;
        colours = new Color[] {NOBODY, COLOURS[setup.colour()], COLOURS[setup.other()]};
        field.events.on(Died.class, this::died);
        field.events.on(ShotFlies.class, this::shot);
        field.events.on(BuildingGone.class, e -> {
            if (field.news()) {
                sound("sound.fall", e.x(), e.z(), 1f);
            }
        });
    }

    Color colour(int team) {
        return colours[team < 0 || team > 2 ? 0 : team];
    }

    @Override
    protected void begin() {
        quiet -= time.delta();
    }

    @Override
    protected void process(int e, float delta) {
        Model m = world().get(e, Model.class);
        m.tint.set(colour(world().get(e, Team.class).id));
        BakedAnimator a = world().get(e, BakedAnimator.class);
        Unit u = world().get(e, Unit.class);
        if (a == null || u == null) {
            return;
        }
        UnitFighter f = world().get(e, UnitFighter.class);
        int slot = e & 0xfff;
        if (f != null && f.strikes != struck[slot]) {
            if (f.strikes > 0) {
                a.play(strike(u.type), false);
                a.speed = 1.2f;
                sound(f, e);
            }
            struck[slot] = f.strikes;
        }
        float speed = (float) Math.sqrt(u.velocityX * u.velocityX + u.velocityZ * u.velocityZ);
        if (speed > 0.4f) {
            loop(a, RUN, MathUtils.clamp(speed / RUNS, 0.5f, 1.6f));
        } else if (works(e)) {
            if (loop(a, CHOP, 1.3f) || a.time > 0.45f && a.time - delta * a.speed <= 0.45f) {
                Transform t = world().get(e, Transform.class);
                sound("sound.chop", t.position.x, t.position.z, 0.35f);
            }
        } else if (a.loop || a.finished) {
            loop(a, IDLE, 1f);
        }
    }

    private static boolean loop(BakedAnimator a, String clip, float speed) {
        boolean other = !clip.equals(a.clip) || !a.loop;
        if (other) {
            a.play(clip, true);
            a.time = clip.equals(IDLE) ? MathUtils.random(1f) : 0f;
        }
        a.speed = speed;
        return other;
    }

    private boolean works(int e) {
        Gatherer g = world().get(e, Gatherer.class);
        OrderQueue q = world().get(e, OrderQueue.class);
        return g != null && g.state == Gatherer.State.WORKING
                || q != null && q.is(BuildSystem.BUILD) && world().get(e, Unit.class).state == Unit.State.STANDING;
    }

    private static String strike(String type) {
        return switch (type) {
            case "archer" -> SHOOT;
            case "ram" -> CHOP;
            default -> SLICE;
        };
    }

    // ---- The fallen ------------------------------------------------------------------------------------------------

    private void died(Died e) {
        if (!world().isAlive(e.entity()) || !world().has(e.entity(), Unit.class)
                || !world().has(e.entity(), BakedAnimator.class)) {
            return;
        }
        Transform t = world().get(e.entity(), Transform.class);
        if (!eyes.sees(t.position.x, t.position.z)) {
            return;
        }
        Model was = world().get(e.entity(), Model.class);
        DetailLevels levels = world().get(e.entity(), DetailLevels.class);
        Fallen f = new Fallen();
        f.entity = world().create();
        Transform mine = world().add(f.entity, new Transform());
        mine.scale.set(t.scale);
        mine.rotation.set(t.rotation);
        mine.teleport(t.position.x, t.position.y, t.position.z);
        Model m = world().add(f.entity, new Model(was.asset));
        m.material = was.material;
        m.instanced = true;
        m.tint.set(colour(world().get(e.entity(), Team.class).id)).lerp(Color.GRAY, 0.35f);
        world().add(f.entity, new BakedAnimator()).play(DIE, false);
        if (levels != null) {
            world().add(f.entity, new DetailLevels(levels.middle, levels.far));
        }
        fallen.add(f);
    }

    // ---- Arrows ----------------------------------------------------------------------------------------------------

    private void shot(ShotFlies e) {
        if (!world().isAlive(e.unit()) || !world().isAlive(e.target())) {
            return;
        }
        Transform a = world().get(e.unit(), Transform.class);
        Transform b = world().get(e.target(), Transform.class);
        if (!eyes.sees(a.position.x, a.position.z) && !eyes.sees(b.position.x, b.position.z)) {
            return;
        }
        Shot s = new Shot();
        s.from.set(a.position).add(0f, world().has(e.unit(), Building.class) ? 4.2f : 1.2f, 0f);
        s.to.set(b.position).add(0f, 0.9f, 0f);
        s.target = world().ref(e.target());
        s.lasts = Math.max(0.05f, e.seconds());
        if (idleShots.isEmpty()) {
            s.entity = world().create();
            world().add(s.entity, new Transform()).teleport(s.from.x, s.from.y, s.from.z);
            Model m = world().add(s.entity, new Model("model.arrow"));
            m.material = "material.team";
            m.instanced = true;
        } else {
            s.entity = idleShots.pop();
            world().get(s.entity, Transform.class).teleport(s.from.x, s.from.y, s.from.z);
            world().get(s.entity, Model.class).visible = true;
        }
        shots.add(s);
        sound("sound.arrow", s.from.x, s.from.z, 0.4f);
    }

    @Override
    protected void end() {
        float delta = time.delta();
        for (int i = shots.size - 1; i >= 0; i--) {
            Shot s = shots.get(i);
            s.age += delta;
            Transform t = world().get(s.entity, Transform.class);
            if (s.age >= s.lasts || t == null) {
                shots.removeIndex(i);
                if (t != null) {
                    world().get(s.entity, Model.class).visible = false;
                    idleShots.add(s.entity);
                }
                continue;
            }
            int target = s.target.entity(world());
            if (target != World.NONE) {
                s.to.set(world().get(target, Transform.class).position).add(0f, 0.9f, 0f);
            }
            float part = s.age / s.lasts;
            float high = s.from.dst(s.to) * 0.12f;
            at.set(s.from).lerp(s.to, part).add(0f, high * 4f * part * (1f - part), 0f);
            float dx = s.to.x - s.from.x;
            float dz = s.to.z - s.from.z;
            float climb = s.to.y - s.from.y + high * 4f * (1f - 2f * part);
            t.setRotation(MathUtils.atan2(dx, dz) * MathUtils.radiansToDegrees,
                    -MathUtils.atan2(climb, (float) Math.sqrt(dx * dx + dz * dz)) * MathUtils.radiansToDegrees, 0f);
            t.position.set(at);
            t.settle();
        }
        for (int i = fallen.size - 1; i >= 0; i--) {
            Fallen f = fallen.get(i);
            f.age += delta;
            if (f.age > LIES + SINKS) {
                world().destroy(f.entity);
                fallen.removeIndex(i);
            } else if (f.age > LIES && world().has(f.entity, Transform.class)) {
                world().get(f.entity, Transform.class).position.y -= delta * 0.9f / SINKS;
                world().get(f.entity, Transform.class).settle();
            }
        }
    }

    // ---- Sounds ----------------------------------------------------------------------------------------------------

    private void sound(UnitFighter f, int e) {
        Transform t = world().get(e, Transform.class);
        if (f.shotSpeed <= 0f) {
            sound("ram".equals(f.weapon) ? "sound.ram" : "sound.sword", t.position.x, t.position.z, 0.5f);
        }
    }

    /** Not more than some at a time, and only where one sees. */
    private void sound(String id, float x, float z, float loud) {
        if (audio == null || quiet > 0.12f || !eyes.sees(x, z)) {
            return;
        }
        quiet = Math.max(0f, quiet) + 0.03f;
        audio.playAt(id, x, 1f, z, loud, MathUtils.random(0.88f, 1.12f));
    }
}
