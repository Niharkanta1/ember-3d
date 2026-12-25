package dev.ember3d.demo.shooter;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.animation.Animator;
import dev.ember3d.animation.LimbIk;
import dev.ember3d.animation.Limbs;
import dev.ember3d.camera.ViewModel;
import dev.ember3d.camera.ViewSight;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.combat.Ammo;
import dev.ember3d.kit.combat.Recoil;
import dev.ember3d.kit.combat.ReloadStep;
import dev.ember3d.kit.combat.ReloadSteps;
import dev.ember3d.kit.combat.Weapon;
import dev.ember3d.render.Model;

/**
 * A weapon with the arms that hold it, seen by its holder (F3-163). The prefab has its numbers, for the eye
 * ({@link ViewModel}, {@link ViewSight}) and for the hits ({@link Weapon}, {@link Ammo}, {@link Recoil},
 * {@link ReloadSteps}); the latter are taken off it for whoever holds it. The model's clips move weapon, magazine, bolt
 * and the places of the hands; the arms follow those by {@link LimbIk}.
 */
public final class WeaponInHands {

    /** The clips as {@code make_weapons.py} makes them, in seconds; played faster or slower to fit the weapon's numbers. */
    private static final float OUT = 0.7f;
    private static final float IN = 0.9f;
    private static final float BOLT = 0.5f;
    private static final float DRAW = 0.45f;
    private static final float LOWER_SECONDS = 0.16f;
    private static final float AIM_SECONDS = 0.16f;

    public final int entity;
    public final ViewModel view;
    public final ViewSight sight;
    public final Weapon weapon;
    public final Ammo ammo;
    public final Recoil recoil;
    public final ReloadSteps steps;
    /** By a bolt pulled by hand after each shot. */
    public final boolean single;
    private final World world;
    private final Animator animator;
    private final Model model;
    private final float hipSpread;
    private boolean once;

    /**
     * @param prefab such as {@code prefab.held-rifle-dot}
     * @param layer the renderer's near layer
     */
    public WeaponInHands(World world, PrefabLibrary prefabs, String prefab, int layer) {
        this.world = world;
        entity = prefabs.spawn(world, prefab, 0f, -50f, 0f);
        view = world.get(entity, ViewModel.class);
        sight = world.get(entity, ViewSight.class);
        animator = world.get(entity, Animator.class);
        model = world.get(entity, Model.class);
        model.layer = layer;
        model.visible = false;
        weapon = off(Weapon.class);
        ammo = off(Ammo.class);
        recoil = off(Recoil.class);
        steps = off(ReloadSteps.class);
        single = weapon.rate < 1.5f;
        hipSpread = weapon.spread;
        view.lowered = 1f;
        Limbs limbs = world.add(entity, new Limbs());
        limbs.all.add(arm("r", -0.7f), arm("l", 0.7f));
    }

    private <T> T off(Class<T> part) {
        T out = world.get(entity, part);
        world.remove(entity, part);
        return out;
    }

    /** The hand is where the bone {@code hold} is, and turned as that. */
    private static LimbIk arm(String side, float out) {
        LimbIk arm = new LimbIk("upperarm." + side, "lowerarm." + side, "hand." + side);
        arm.of = "hold." + side;
        arm.turnWeight = 1f;
        arm.bend.setZero();
        return arm;
    }

    /** Gives the holder what hits; whatever weapon it had is taken away. */
    public void give(int holder) {
        world.add(holder, weapon);
        world.add(holder, ammo);
        world.add(holder, recoil);
        world.add(holder, steps);
        view.holder = world.ref(holder);
    }

    public void show(boolean shown) {
        if (shown && !model.visible) {
            view.lowered = 1f;
            view.aimed = 0f;
            play("draw", DRAW / 0.4f, true);
        }
        model.visible = shown;
    }

    public boolean shown() {
        return model.visible;
    }

    /** Plays a step of reloading so that it lasts as long as the step does. */
    public void step(ReloadStep s) {
        switch (s.step()) {
            case OUT -> play("out", OUT / Math.max(0.05f, s.seconds()), true);
            case IN -> play("in", IN / Math.max(0.05f, s.seconds()), true);
            case BOLT -> play("bolt", BOLT / Math.max(0.05f, s.seconds()), true);
            case NONE -> { }
        }
    }

    public void fired() {
        view.kick();
        play("fire", single ? weapon.rate * 1.08f : 1f, true);
    }

    /** Turns it to both sides before the eyes, if nothing else is going on. */
    public void look() {
        if (!once && steps.step == ReloadSteps.Step.NONE) {
            play("look", 1f, true);
        }
    }

    private void play(String clip, float speed, boolean once) {
        animator.clip = clip;
        animator.speed = speed;
        animator.loop = !once;
        animator.fade = once ? 0.06f : 0.15f;
        this.once = once;
        if (once) {
            animator.restart();
        }
    }

    /** Whether it may be aimed: not while it is loaded, drawn or, with a single shot, before the bolt is back. */
    public boolean ready() {
        return steps.step == ReloadSteps.Step.NONE;
    }

    /** Each frame of the one that is held. */
    public void update(float delta, boolean aims, boolean lowered, boolean walking) {
        view.lowered = toward(view.lowered, lowered ? 1f : 0f, delta / LOWER_SECONDS);
        view.aimed = toward(view.aimed, aims && ready() && !lowered ? 1f : 0f, delta / AIM_SECONDS);
        view.walking = walking;
        recoil.aimed = view.aimed > 0.5f;
        weapon.spread = MathUtils.lerp(hipSpread, 0.02f, view.aimed);
        boolean stopped = once && !animator.clip.equals("fire") && !animator.clip.equals("draw")
                && !animator.clip.equals("look") && steps.step == ReloadSteps.Step.NONE;
        if (once && (animator.finished && animator.clip.equals(animator.playing) || stopped)) {
            once = false;
        }
        if (!once) {
            String rest = steps.open && steps.step == ReloadSteps.Step.NONE ? "open" : "idle";
            if (!rest.equals(animator.clip)) {
                play(rest, 1f, false);
            }
        }
    }

    /** Where cases leave it, in metres from the model's origin. */
    public Vector3 port(Vector3 out) {
        return out.set(-0.03f, 0.05f, 0.04f);
    }

    private static float toward(float value, float to, float most) {
        return value < to ? Math.min(to, value + most) : Math.max(to, value - most);
    }
}
