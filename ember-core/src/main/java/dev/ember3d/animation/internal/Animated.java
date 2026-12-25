package dev.ember3d.animation.internal;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.animation.AnimationEvent;
import dev.ember3d.animation.AnimationFinished;
import dev.ember3d.animation.AnimationLayer;
import dev.ember3d.animation.Animator;
import dev.ember3d.animation.RootMotion;
import dev.ember3d.assets.internal.ClipSet;
import dev.ember3d.assets.internal.ClipSet.Clip;
import dev.ember3d.ecs.World;
import java.util.Objects;

/**
 * One animated entity (F3-067, F3-068): brings what plays in line with its components, moves the clocks, sends events,
 * collects root motion, and makes the pose. Either the frame moves its clocks or, with {@link RootMotion}, the fixed
 * step.
 */
final class Animated implements Playback.Passing {

    /** A change of the pair that moves no more than this share of the pose needs no fade. */
    private static final float SMALL_CHANGE = 0.25f;

    private final Characters all;
    private final int entity;
    Skeleton skeleton;
    private String asset;
    private ClipFile file;
    private int filesRead;
    private Playback base;
    // what was applied of the Animator
    private String clip;
    private String blendClip;
    private boolean loop;
    private int restarts;
    // the layer
    private Playback layer;
    private AnimationLayer layerSeen;
    private String layerClip;
    private int layerPlays;
    private String maskName;
    private float[] mask;
    private float presence;
    private float presenceMoved;
    private float layerWeight;
    /** The fixed step moves the clocks. */
    boolean fixed;
    int framesWithoutStep;
    /** Nothing moves and the pose is shown already. */
    private boolean settled;
    private boolean moving;
    // root motion
    private RootBone root;
    private boolean vertical;
    private boolean hasNow;
    private boolean hasOld;
    private final Vector3 motionNow = new Vector3();
    private final Vector3 motionOld = new Vector3();
    private float turnNow;
    private float turnOld;
    private final Vector3 p0 = new Vector3();
    private final Vector3 p1 = new Vector3();

    Animated(Characters all, int entity) {
        this.all = all;
        this.entity = entity;
    }

    ClipSet set() {
        return base == null ? null : base.set;
    }

    /** Takes a model: the first time, another one, or the same one loaded again, whose clip then goes on. */
    void bind(ClipSet set, String asset, Animator a, boolean again) {
        if (base != null && base.set == set && !again) {
            return;
        }
        Playback goesOn = base != null && base.set != set && asset != null && asset.equals(this.asset)
                ? base.with(set) : null;
        this.asset = asset;
        file = null;
        layer = null;
        layerSeen = null;
        mask = null;
        maskName = null;
        presence = 0f;
        settled = false;
        if (goesOn != null) {
            base = goesOn;
            return;
        }
        base = new Playback(set, this);
        clip = null;
        blendClip = null;
        restarts = a.restartCount();
        loop = a.loop;
    }

    /** One frame or fixed step: reads the components, writes their state back and moves the clocks. */
    void update(World world, Animator a, AnimationLayer l, RootMotion motion, float delta) {
        if (file == null || filesRead != all.files.generation()) {
            file = all.files.of(base.set, asset);
            filesRead = all.files.generation();
            mask = null;
        }
        root = null;
        if (motion != null) {
            root = file.root(motion.bone);
            vertical = motion.vertical;
            if (root == null) {
                all.report(world, entity, "root/" + asset + "/" + motion.bone, "RootMotion", motion.bone == null
                        ? "the model has no skin to take the topmost bone of"
                        : "the model has no bone '" + motion.bone + "'");
            }
        }
        choose(world, a);
        Playback.Track now = base.now;
        now.speed = a.speed;
        if (now.a != null) {
            a.playing = now.a.name;
            a.duration = now.length();
            a.time = now.placeA * a.duration;
        } else {
            a.playing = null;
            a.time = 0f;
            a.duration = 0f;
        }
        hasNow = false;
        hasOld = false;
        motionNow.setZero();
        motionOld.setZero();
        turnNow = 0f;
        turnOld = 0f;
        boolean changed = false;
        if (a.paused) {
            base.pause();
        } else {
            boolean before = now.ended;
            changed = base.advance(delta);
            if (now.ended && !before) {
                a.finished = true;
                all.events.queue(new AnimationFinished(entity, now.a.name));
            }
        }
        changed |= layer(world, l, delta);
        moving = changed;
        settled &= !changed;
    }

    // ---- the Animator ----------------------------------------------------------------------------------------------

    /** Brings what plays in line with the component's fields. */
    private void choose(World world, Animator a) {
        Playback p = base;
        Playback.Track now = p.now;
        now.sync = a.syncBlend;
        float weight = a.blend > 0f ? Math.min(a.blend, 1f) : 0f;   // NaN is 0
        boolean again = a.restartCount() != restarts || a.loop != loop;
        boolean sameClip = Objects.equals(a.clip, clip);
        if (!again && sameClip && Objects.equals(a.blendClip, blendClip)) {
            if (now.b != null && now.weight != weight) {
                now.weight = weight;
                p.touch();
            }
            return;
        }
        clip = a.clip;
        blendClip = a.blendClip;
        restarts = a.restartCount();
        loop = a.loop;
        Clip first = all.find(world, entity, "Animator", p.set, a.clip);
        Clip blend = first == null ? null : all.find(world, entity, "Animator", p.set, a.blendClip);
        weight = blend == null ? 0f : weight;
        if (first == null) {
            a.finished = false;
            p.hold(all.scratch);
            return;
        }
        float start = a.speed < 0f ? 1f : 0f;
        if (again || now.ended || !(now.has(first) || now.has(blend))) {
            a.finished = false;
            p.play(first, blend, weight, start, start, a.fade, all.scratch);
            settings(p, a);
            return;
        }
        // a pair that shares a clip with the one before goes on from where it is
        float same = Math.min(now.weightOf(first), 1f - weight) + Math.min(now.weightOf(blend), weight);
        float placeA = now.has(first) ? place(now, first) : a.syncBlend ? now.placeA : start;
        float placeB = blend == null ? 0f : now.has(blend) ? place(now, blend) : a.syncBlend ? now.placeA : start;
        if (1f - same <= SMALL_CHANGE) {
            now.a = first;
            now.placeA = placeA;
            p.pair(blend, weight, placeB);
        } else {
            p.play(first, blend, weight, placeA, placeB, a.fade, all.scratch);
            settings(p, a);
        }
    }

    private static void settings(Playback p, Animator a) {
        p.now.loop = a.loop;
        p.now.sync = a.syncBlend;
        p.now.speed = a.speed;
    }

    private static float place(Playback.Track track, Clip clip) {
        return clip == track.a ? track.placeA : track.placeB;
    }

    // ---- the layer -------------------------------------------------------------------------------------------------

    /** Moves the layer's clock and fades it in and out; true when something about it changed. */
    private boolean layer(World world, AnimationLayer l, float delta) {
        float before = presence;
        presenceMoved = 0f;
        if (l == null) {
            presence = 0f;
            layerSeen = null;
            return before > 0f;
        }
        if (layer == null) {
            layer = new Playback(base.set, this);
        }
        if (l != layerSeen) {
            layerSeen = l;
            layerClip = null;
            layerPlays = 0;
        }
        if (!Objects.equals(l.clip, layerClip) || l.playCount() != layerPlays) {
            layerClip = l.clip;
            layerPlays = l.playCount();
            Clip wanted = all.find(world, entity, "AnimationLayer", layer.set, l.clip);
            if (wanted != null) {
                float start = l.speed < 0f ? 1f : 0f;
                layer.play(wanted, null, 0f, start, start, presence > 0f ? l.fadeIn : 0f, all.layerScratch);
            }
        }
        Playback.Track now = layer.now;
        if (now.a == null) {
            return before > 0f;
        }
        mask(world, l);
        now.loop = l.loop;
        now.speed = l.speed;
        boolean changed = layer.advance(delta);
        l.finished = now.ended;
        boolean wanted = now.a.name.equals(l.clip) && !now.ended;
        float seconds = wanted ? l.fadeIn : l.fadeOut;
        float most = seconds > 0f ? delta / seconds : 1f;
        presence = wanted ? Math.min(1f, presence + most) : Math.max(0f, presence - most);
        presenceMoved = presence - before;
        float weight = l.weight > 0f ? Math.min(1f, l.weight) : 0f;
        changed |= presence != before || weight != layerWeight;
        layerWeight = weight;
        if (!wanted && presence == 0f && before == 0f) {
            layer.stop();
        }
        return changed;
    }

    private void mask(World world, AnimationLayer l) {
        if (mask != null && Objects.equals(l.mask, maskName)) {
            return;
        }
        maskName = l.mask;
        mask = l.mask == null ? all.files.wholeBody(base.set) : file.mask(l.mask);
        if (mask == null) {
            all.report(world, entity, "mask/" + asset + "/" + l.mask, "AnimationLayer", "the model has no mask or bone '"
                    + l.mask + "' (masks: " + (file.maskNames().isEmpty() ? "none"
                    : String.join(", ", file.maskNames())) + "; bones: " + Characters.bones(base.set) + ")");
            mask = new float[base.set.nodes];
        }
        layer.touch();
    }

    // ---- what went by ----------------------------------------------------------------------------------------------

    @Override
    public void passed(Playback.Track track, Clip clip, float from, float to, boolean last) {
        ClipFile.Info info = file.info(clip);
        if (info == null) {
            return;
        }
        boolean isBase = track == base.now;
        boolean isLayer = layer != null && track == layer.now;
        if (root != null && info.rootMotion && base.owns(track)) {
            move(clip, from, to, track.weightOf(clip), isBase);
        }
        if ((isBase || isLayer) && (clip == track.a ? track.weight <= 0.5f : track.weight > 0.5f)) {
            send(clip, info, from, to, track.loop, last);
        }
    }

    /** The start of a stretch belongs to it and its end to the next one; at a clip's last end there is no next. */
    private void send(Clip clip, ClipFile.Info info, float from, float to, boolean loop, boolean last) {
        float[] at = info.at;
        if (to >= from) {
            for (int i = 0; i < at.length; i++) {
                float m = at[i] == 1f && loop ? 0f : at[i];   // a loop's end is the start of the next pass
                if (m >= from && (m < to || last && m <= to)) {
                    all.events.queue(new AnimationEvent(entity, clip.name, info.names[i]));
                }
            }
            return;
        }
        for (int i = at.length - 1; i >= 0; i--) {
            float m = at[i] == 0f && loop ? 1f : at[i];
            if (m <= from && (m > to || last && m >= to)) {
                all.events.queue(new AnimationEvent(entity, clip.name, info.names[i]));
            }
        }
    }

    /** Adds what the root bone does on this stretch, seen from where the entity faces at the step's start. */
    private void move(Clip clip, float from, float to, float weight, boolean isNow) {
        root.place(clip, from * clip.duration, p0);
        root.place(clip, to * clip.duration, p1);
        float yaw = root.yaw(clip, from * clip.duration);
        float turned = isNow ? turnNow : turnOld;
        p1.sub(p0);
        turn(p1, turned - yaw);
        (isNow ? motionNow : motionOld).mulAdd(p1, weight);
        float turn = turned + RootBone.wrap(root.yaw(clip, to * clip.duration) - yaw) * weight;
        if (isNow) {
            turnNow = turn;
            hasNow = true;
        } else {
            turnOld = turn;
            hasOld = true;
        }
    }

    private static void turn(Vector3 v, float degrees) {
        if (degrees != 0f) {
            float sin = (float) Math.sin(Math.toRadians(degrees));
            float cos = (float) Math.cos(Math.toRadians(degrees));
            v.set(cos * v.x + sin * v.z, v.y, cos * v.z - sin * v.x);
        }
    }

    /** Writes the last step's movement. */
    void writeMotion(RootMotion motion, Vector3 scale) {
        motion.active = hasNow;
        motion.step.setZero();
        motion.turn = 0f;
        if (!hasNow) {
            return;
        }
        float f = hasOld ? base.fadeShare() : 0f;   // a fade from a clip that moves nothing takes nothing away
        motion.step.set(motionNow).lerp(motionOld, f);
        motion.turn = turnNow + (turnOld - turnNow) * f;
        turn(motion.step, -motion.turn);
        motion.step.scl(scale);
        if (!motion.vertical) {
            motion.step.y = 0f;
        }
    }

    @Override
    public void adjust(Clip clip, float time, Pose pose) {
        if (root != null) {
            ClipFile.Info info = file.info(clip);
            if (info != null && info.rootMotion) {
                root.keepInPlace(clip, time, vertical, pose);
            }
        }
    }

    // ---- the picture -----------------------------------------------------------------------------------------------

    /** The pose has to be shown again, in another instance. */
    void unsettle() {
        settled = false;
    }

    /** Poses the model, at {@code alpha} between the last two steps; false when it keeps the pose it has. */
    boolean show(float alpha) {
        boolean layered = layer != null && layer.now.a != null && presence - presenceMoved + presence > 0f;
        if (settled || base == null || skeleton.set != base.set || !base.started() && !layered) {
            return false;
        }
        Pose pose = all.scratch.shown;
        if (base.started()) {
            base.pose(alpha, all.scratch);
        } else {
            pose.rest(base.set);
        }
        if (layered) {
            float weight = (presence - presenceMoved * (1f - alpha)) * layerWeight;
            layer.pose(alpha, all.layerScratch);
            pose.mix(all.layerScratch.shown, weight, mask, base.set.nodes);
        }
        skeleton.show(pose);
        settled = !moving;
        return true;
    }
}
