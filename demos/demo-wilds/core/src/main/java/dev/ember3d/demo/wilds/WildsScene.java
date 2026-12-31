package dev.ember3d.demo.wilds;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.scenes.scene2d.actions.Actions;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.FloatArray;
import dev.ember3d.animation.AnimationLayer;
import dev.ember3d.animation.AnimationStates;
import dev.ember3d.animation.AnimationStatesSystem;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.app.Transition;
import dev.ember3d.audio.SoundEmitterSystem;
import dev.ember3d.camera.FollowCamera;
import dev.ember3d.camera.FollowCameraSystem;
import dev.ember3d.core.Log;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.input.Input;
import dev.ember3d.kit.character.CharacterAnimationSystem;
import dev.ember3d.kit.character.CharacterControls;
import dev.ember3d.kit.character.CharacterControlsSystem;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.kit.interaction.InteractionSystem;
import dev.ember3d.kit.physics.PhysicsCameraProbe;
import dev.ember3d.kit.vehicle.PlayerDriver;
import dev.ember3d.kit.vehicle.PlayerDriverSystem;
import dev.ember3d.kit.vehicle.VehicleCamera;
import dev.ember3d.kit.vehicle.VehicleCameraSystem;
import dev.ember3d.land.LandSettings;
import dev.ember3d.particles.EffectSourceSystem;
import dev.ember3d.render.GraphicsLevel;
import dev.ember3d.save.LoadResult;
import dev.ember3d.save.SaveData;
import dev.ember3d.save.SaveResult;
import dev.ember3d.save.SlotMeta;
import dev.ember3d.save.SlotState;
import dev.ember3d.terrain.TerrainPlantSystem;
import java.util.Locale;

/**
 * Plays the Wilds (F3-185): WASD or the stick walks and drives, the mouse or a finger at the right looks, Space jumps
 * and is the hand brake, E uses and gets in and out, R puts the car on its wheels.
 */
final class WildsScene extends Scene {

    private static final Log LOG = Log.get("demo");
    private static final int SLOT = 0;
    private static final float LIES = 2.6f;
    private static final float COVER_FADE = 0.4f;

    private final String map;
    private final boolean anew;
    private Wilds wilds;
    private Hud hud;
    private Menus menus;
    private FollowCamera walks;
    private VehicleCamera drives;
    private Table cover;
    private int shown = World.NONE;
    private boolean caught;
    private boolean asked;
    /** Seconds since the player fell; below 0 while they stand. */
    private float fallen = -1f;
    /** Null when a person plays. */
    private Run run;
    private FrameTimes times;
    private boolean measured;
    private final FloatArray loading = new FloatArray();
    private final FloatArray finding = new FloatArray();
    /** NONE unless the watcher of a run is followed. */
    private int eye = World.NONE;

    /** @param map a piece to begin in, or null @param anew does not go on with the saved game */
    WildsScene(String map, boolean anew) {
        this.map = map;
        this.anew = anew;
    }

    @Override
    protected void enter(EngineContext context) {
        final long begun = System.nanoTime();
        context.time().setPaused(false);
        LandSettings settings = LandSettings.defaults();
        Menus.settle(context, settings);
        world().addSystem(new CharacterControlsSystem(world(), context.input(), context.renderer().camera()));
        world().addSystem(new PlayerDriverSystem(world(), context.input()));
        wilds = new Wilds(Engine.of(world(), context), settings);
        world().addSystem(new InteractionSystem(world(), context.events(), context.input()));
        world().addSystem(new CharacterAnimationSystem(world(), context.events()));
        world().addSystem(new AnimationStatesSystem(world(), context.assets(), context.events()));
        world().addSystem(new EffectSourceSystem(world(), context.particles()));
        world().addSystem(new TerrainPlantSystem(world(), context.renderer()));
        world().addSystem(new CarNoise(world(), context.particles(), context.renderer().camera().position, 1f));
        world().addSystem(new SoundEmitterSystem(world(), context.audio()));
        context.audio().setDefaultDistances(7f, 60f);
        context.audio().listenFromCamera();
        cameras(context);
        context.renderer().environment().show("env.wilds");
        context.renderer().camera().far = 1500f;
        hud = new Hud(world(), context, ui(), wilds);
        wilds.says = (word, more) -> {
            hud.say(context.strings().format(word, "lit".equals(word)
                    ? context.strings().get("beacon." + more) : more));
            context.audio().play("sound.go");
            if (WildsDemo.run == null) {
                save(false);
            }
        };
        menus = new Menus(context, ui(), settings, new Asked());
        SaveData data = anew ? null : saved(context);
        wilds.begin(data, map);
        follow();
        view();
        if (WildsDemo.run != null) {
            run = new Run(world(), wilds, WildsDemo.run);
            follow();
        }
        context.renderer().materials().warmUp(world());
        cover = new Table(ui().skin());
        cover.setFillParent(true);
        cover.setBackground(ui().skin().newDrawable("white", 0.05f, 0.06f, 0.09f, 1f));
        cover.add(new Label(context.strings().get("title"), ui().skin(), "title"));
        cover.addAction(Actions.sequence(Actions.delay(0.2f), Actions.fadeOut(COVER_FADE), Actions.removeActor()));
        ui().stage().addActor(cover);
        String line = String.format(Locale.ROOT, "ready after %.0f ms, %d pieces, %s", (System.nanoTime() - begun)
                / 1e6, wilds.pieces.loaded(), context.renderer().graphicsLevel());
        LOG.info(line);
        if (run != null) {
            WildsDemo.out.accept(line);
            WildsDemo.out.accept(String.format(Locale.ROOT, "memory at the start: %.0f MB",
                    WildsDemo.memory.getAsLong() / 1e6));
            context.time().setTimeScale(Float.parseFloat(System.getProperty("speed", "1")));
            times = new FrameTimes();
        }
    }

    private void cameras(EngineContext context) {
        PhysicsCameraProbe probe = new PhysicsCameraProbe(wilds.physics);
        walks = world().add(world().create(), new FollowCamera());
        walks.distance = 5.5f;
        walks.focusOffset.set(0f, 1.5f, 0f);
        walks.probeMask = 1;
        world().addSystem(new FollowCameraSystem(world(), context.renderer().camera(), context.time(),
                context.input(), probe));
        drives = world().add(world().create(), new VehicleCamera());
        drives.distance = 6.2f;
        drives.height = 2.3f;
        drives.probeMask = 1;
        drives.enabled = false;
        world().addSystem(new VehicleCameraSystem(world(), context.renderer().camera(), context.time(), probe));
    }

    /** The camera and the input go with who the player is now. */
    private void follow() {
        int who = wilds.watcher != null ? eye() : wilds.driving ? wilds.car : wilds.player;
        if (who == shown) {
            return;
        }
        shown = who;
        walks.enabled = !wilds.driving;
        drives.enabled = wilds.driving;
        if (wilds.driving) {
            drives.target = world().ref(who);
            if (WildsDemo.run == null) {
                PlayerDriver d = world().add(who, new PlayerDriver());
                d.pedalsOnAxis = true;
                d.handBrake = "jump";
            }
        } else {
            if (wilds.car != World.NONE) {
                walks.yaw = world().has(wilds.car, PlayerDriver.class) ? wilds.yaw(wilds.car) + 180f : walks.yaw;
                world().remove(wilds.car, PlayerDriver.class);
            }
            walks.target = world().ref(who);
            if (WildsDemo.run == null) {
                world().add(who, new CharacterControls());
            }
        }
    }

    private int eye() {
        if (eye == World.NONE) {
            eye = world().create();
            world().add(eye, new Transform());
            walks.pitch = 12f;
        }
        return eye;
    }

    // ---- Saving --------------------------------------------------------------------------------------------------

    /** The saved game, or the one before it if that is damaged; null if there is none. */
    private static SaveData saved(EngineContext context) {
        LoadResult last = context.saves().load(SLOT);
        if (!last.ok() && last.state() != SlotState.EMPTY) {
            last = context.saves().loadBackup(SLOT);
        }
        return last.ok() ? last.data() : null;
    }

    private void save(boolean tell) {
        SaveResult result = context().saves().save(SLOT, new SlotMeta("wilds", 0f, ""), wilds.save());
        if (!result.ok()) {
            LOG.warn("Not saved: " + result.error());
        }
        if (tell || !result.ok()) {
            hud.say(context().strings().get(result.ok() ? "saved" : "notSaved"));
        }
    }

    /** What the pause menu asks for. */
    private final class Asked implements Menus.Game {

        @Override
        public void save() {
            WildsScene.this.save(true);
        }

        @Override
        public boolean canLoad() {
            return saved(context()) != null;
        }

        @Override
        public void begin(boolean anew) {
            menus.close();
            context().scenes().replace(new WildsScene(null, anew), Transition.fade(0.5f));
        }
    }

    // ---- Each frame ----------------------------------------------------------------------------------------------

    private static String took(String what, FloatArray times) {
        times.sort();
        int over = 0;
        while (over < times.size && times.get(times.size - 1 - over) > 4f) {
            over++;
        }
        return String.format(Locale.ROOT, "%s, in a frame: half below %.2f ms, 99%% below %.2f ms, longest %.2f, "
                + "%.2f and %.2f ms, %d of %d over 4 ms", what, times.get(times.size / 2), times.get(times.size * 99 / 100),
                times.peek(), times.get(times.size - 2), times.get(times.size - 3), over, times.size);
    }

    @Override
    protected void update(float delta) {
        wilds.update();
        if (run != null) {
            loading.add(wilds.loading);
            finding.add(wilds.finding);
        }
        Input input = context().input();
        boolean playing = !menus.open() && fallen < 0f;
        if (playing && run == null) {
            play(input);
        }
        menus(menus.open());
        context().time().setPaused(menus.open());
        if (caught != (playing && !menus.open())) {
            caught = !caught;
            input.setMouseCaught(caught);
        }
        fallen(delta);
        if (run != null) {
            boolean over = run.update(delta);
            if (wilds.watcher != null) {
                world().get(eye(), Transform.class).position.set(wilds.watcher);
            }
            measure(over);
        }
        follow();
        hud.update(!menus.open());
    }

    private void play(Input input) {
        if (input.justPressed("pause")) {
            menus.pause(0);
        } else if (wilds.driving) {
            if (input.justPressed("interact") && !wilds.getOut()) {
                hud.say(context().strings().get("noroom"));
            } else if (wilds.driving && input.justPressed("reset")) {
                wilds.right();
            }
        } else {
            world().get(wilds.player, Fighter.class).strike |= input.justPressed("strike");
        }
    }

    /** Menus have the keys to themselves. */
    private void menus(boolean open) {
        if (asked != open) {
            asked = open;
            if (open) {
                context().input().pushContext("ui");
            } else {
                context().input().popContext();
            }
        }
    }

    /** Who falls wakes up in the village, with all that was done. */
    private void fallen(float delta) {
        if (fallen < 0f) {
            if (wilds.fell() && run == null) {
                fallen = 0f;
                world().remove(wilds.player, CharacterControls.class);
                Intent wish = world().get(wilds.player, Intent.class);
                wish.moveX = 0f;
                wish.moveZ = 0f;
                world().get(wilds.player, AnimationLayer.class).clip = null;
                world().get(wilds.player, AnimationStates.class).set("dead", true);
                hud.say(context().strings().get("fell"));
            }
            return;
        }
        fallen += delta;
        if (fallen > LIES) {
            fallen = -1f;
            wilds.wake();
        }
    }

    private void measure(boolean over) {
        if (!measured && (times.add(context().lastFrameWorkMillis()) || over)) {
            measured = true;
            WildsDemo.out.accept(times.window(run.kind));
            WildsDemo.out.accept(times.line(run.kind));
        }
        if (over) {
            WildsDemo.out.accept(run.line());
            WildsDemo.out.accept(took("loading pieces", loading));
            WildsDemo.out.accept(took("navmesh and car", finding));
            WildsDemo.out.accept(String.format(Locale.ROOT, "memory at the end: %.0f MB",
                    WildsDemo.memory.getAsLong() / 1e6));
            WildsDemo.out.accept("done");
            run = null;
            Gdx.app.exit();
        }
    }

    /** For pictures of a dev run: {@code -Dview=x,z,yaw,pitch,distance[,drive|lit]}. */
    private void view() {
        String view = System.getProperty("view");
        if (view == null) {
            return;
        }
        String[] v = view.split(",");
        float x = Float.parseFloat(v[0]);
        float z = Float.parseFloat(v[1]);
        wilds.pieces.prime(x, z);
        world().get(wilds.player, Transform.class).teleport(x, wilds.land.heightAt(x, z) + 0.1f, z);
        wilds.physics.makeBodies();
        walks.yaw = Float.parseFloat(v[2]);
        walks.pitch = Float.parseFloat(v[3]);
        walks.distance = Float.parseFloat(v[4]);
        walks.returnSpeed = 0f;
        if (v.length > 5 && v[5].equals("lit")) {
            wilds.places.beacons.forEach(b -> wilds.light(b.id()));
        } else if (v.length > 5) {
            wilds.getIn();
            follow();
        }
    }

    @Override
    protected void exit() {
        context().input().setMouseCaught(false);
        menus(false);
        context().time().setPaused(false);
        if (wilds != null) {
            wilds.dispose();
        }
    }
}
