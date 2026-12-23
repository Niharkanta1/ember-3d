package dev.ember3d.demo.rpg;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.scenes.scene2d.actions.Actions;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import dev.ember3d.animation.AnimationLayer;
import dev.ember3d.animation.AnimationStates;
import dev.ember3d.animation.AnimationStatesSystem;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.app.Transition;
import dev.ember3d.camera.FollowCamera;
import dev.ember3d.camera.FollowCameraSystem;
import dev.ember3d.core.Log;
import dev.ember3d.ecs.Transform;
import dev.ember3d.input.Input;
import dev.ember3d.kit.character.CharacterAnimationSystem;
import dev.ember3d.kit.character.CharacterControls;
import dev.ember3d.kit.character.CharacterControlsSystem;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.kit.dialogue.TalkCamera;
import dev.ember3d.kit.dialogue.TalkView;
import dev.ember3d.kit.physics.PhysicsCameraProbe;
import dev.ember3d.kit.travel.MapExitSystem;
import dev.ember3d.particles.EffectSourceSystem;
import dev.ember3d.render.GraphicsLevel;
import dev.ember3d.save.LoadResult;
import dev.ember3d.save.SaveData;
import dev.ember3d.save.SaveResult;
import dev.ember3d.save.SlotMeta;
import dev.ember3d.save.SlotState;
import java.util.Locale;

/**
 * Plays a map of the RPG (F3-137): WASD or the stick walks, the mouse or a finger at the right looks, Space jumps,
 * E talks and uses, T waits an hour.
 */
final class RpgScene extends Scene {

    private static final Log LOG = Log.get("demo");

    private static final int SLOT = 0;
    private static final float LIES = 2.6f;
    private static final float COVER_FADE = 0.4f;
    /** How long a run leaves a screen open. */
    private static final float LOOKS = 1.5f;

    /** When the player went through a door, to say how long it took. */
    private static long left;

    private String map;
    private SaveData data;
    private final String arrival;
    private Place place;
    /** Null under the ground. */
    private Daylight daylight;
    private boolean ready;
    private Hud hud;
    private FollowCamera camera;
    private long begun;
    private Screens screens;
    /** Null when a person plays. */
    private Run run;
    private FrameTimes times;
    private float looked;
    private Table cover;
    private boolean caught;
    private boolean asked;
    /** Seconds since the player fell; below 0 while they stand. */
    private float fallen = -1f;
    private boolean leaving;

    /**
     * A map.
     *
     * @param map null for where the saved game is, or a new one if there is none
     * @param data what the player brings, or null for a new game
     */
    RpgScene(String map, SaveData data, String arrival) {
        this.map = map;
        this.data = data;
        this.arrival = arrival;
    }

    @Override
    protected void enter(EngineContext context) {
        begun = System.nanoTime();
        context.time().setPaused(false);
        if (map == null) {
            settle(context);
            data = saved(context);
            map = data == null ? RpgDemo.VILLAGE : data.getString("map", RpgDemo.VILLAGE);
        }
        cover(context);
        if (data == null) {
            context.flags().clear();
        }
        world().addSystem(new CharacterControlsSystem(world(), context.input(), context.renderer().camera()));
        place = new Place(Engine.of(world(), context), map);
        world().addSystem(new MapExitSystem(world(), context, this::leave));
        world().addSystem(new CharacterAnimationSystem(world(), context.events()));
        world().addSystem(new AnimationStatesSystem(world(), context.assets(), context.events()));
        world().addSystem(new EffectSourceSystem(world(), context.particles()));
        camera = world().add(world().create(), new FollowCamera());
        camera.distance = 5.5f;
        camera.focusOffset.set(0f, 1.5f, 0f);
        camera.probeMask = ~(1 << Place.PLAYER_LAYER | 1 << Place.PEOPLE_LAYER);
        PhysicsCameraProbe probe = new PhysicsCameraProbe(place.physics);
        world().addSystem(new FollowCameraSystem(world(), context.renderer().camera(), context.time(),
                context.input(), probe));
        TalkCamera talk = new TalkCamera(world(), place.story.talks, context.renderer().camera(), context.time(),
                probe).free(() -> camera.enabled = false, () -> camera.enabled = true);
        talk.probeMask = camera.probeMask;
        world().addSystem(talk);
        context.audio().listenFromCamera();
        hud = new Hud(world(), context, ui(), place);
        place.story.say = hud::say;
        new TalkView(ui(), place.story.talks, context.events());
        screens = new Screens(context, ui(), place, new Menu());
        place.story.trade = () -> screens.show(Screens.Screen.TRADE);
        turn(context.saves().settings().getInt(Screens.TURN, Screens.USUAL_TURN));
        ui().stage().addActor(cover);
    }

    /** What the player chose before. */
    private static void settle(EngineContext context) {
        String level = context.saves().settings().getString(Screens.QUALITY, "");
        for (GraphicsLevel each : GraphicsLevel.values()) {
            if (each.name().equals(level)) {
                context.renderer().setGraphicsLevel(each);
            }
        }
    }

    private void turn(int percent) {
        FollowCamera usual = new FollowCamera();
        camera.lookSpeed = usual.lookSpeed * percent / 100f;
        camera.dragSpeed = usual.dragSpeed * percent / 100f;
    }

    /** The name of the place, until it is there. */
    private void cover(EngineContext context) {
        cover = new Table(ui().skin());
        cover.setFillParent(true);
        cover.setBackground(ui().skin().newDrawable("white", 0.05f, 0.06f, 0.09f, 1f));
        cover.add(new Label(context.strings().get(map), ui().skin(), "title"));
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

    private void save(SaveData all, boolean tell) {
        SaveResult result = context().saves().save(SLOT, new SlotMeta(all.getString("map", map), 0f, ""), all);
        if (!result.ok()) {
            LOG.warn("Not saved: " + result.error());
        }
        if (tell || !result.ok()) {
            hud.say(context().strings().get(result.ok() ? "saved" : "notSaved"));
        }
    }

    private void go(Scene next) {
        screens.close();
        context().scenes().replace(next, Transition.fade(0.5f));
    }

    /** What the pause menu asks for. */
    private final class Menu implements Screens.Game {

        @Override
        public void save() {
            RpgScene.this.save(place.save(), true);
        }

        @Override
        public boolean canLoad() {
            return saved(context()) != null;
        }

        @Override
        public void load() {
            go(new RpgScene(null, null, "player"));
        }

        @Override
        public void begin() {
            go(new RpgScene(RpgDemo.VILLAGE, null, "player"));
        }

        @Override
        public void turning(int percent) {
            turn(percent);
        }
    }

    private Scene leave(String to, String where) {
        left = System.nanoTime();
        SaveData all = place.save();
        for (String each : new String[] {"x", "y", "z"}) {
            all.remove(each);
        }
        all.set("map", to).set("arrival", where);
        if (RpgDemo.run == null) {
            save(all, false);
        }
        return new RpgScene(to, all, where);
    }

    @Override
    protected void update(float delta) {
        if (!ready) {
            if (!place.load(data, arrival)) {
                return;
            }
            begin();
        }
        Input input = context().input();
        boolean talking = place.story.talks.current() != null;
        if (!talking && !screens.open() && fallen < 0f) {
            if (input.justPressed("pause")) {
                screens.show(Screens.Screen.PAUSE);
            } else if (input.justPressed("bag")) {
                screens.show(Screens.Screen.BAG);
            } else if (input.justPressed("wait")) {
                place.waitUntil((place.clock.hour() + 1f) % 24f);
            } else if (input.justPressed("eat")) {
                place.story.eat();
            }
        }
        boolean playing = !talking && !screens.open();
        ask(!playing);
        context().time().setPaused(screens.open());
        if (caught != playing) {
            caught = playing;
            input.setMouseCaught(playing);
        }
        if (playing && RpgDemo.run == null) {
            fight(input);
        }
        screens.update();
        if (run != null) {
            looked = screens.open() ? looked + context().time().unscaledDelta() : 0f;
            if (looked > LOOKS) {          // the smith's wares, after the talk
                screens.close();
            }
            run.update(delta);
            measure();
        }
        fallen(context().time().unscaledDelta());
        place.update();
        if (daylight != null) {
            daylight.update(delta);
        }
        hud.update(playing);
    }

    private void measure() {
        boolean enough = times.add(context().lastFrameWorkMillis());
        if (enough && run.played()) {
            RpgDemo.out.accept(times.window(RpgDemo.run));
            RpgDemo.out.accept(times.line(RpgDemo.run));
            RpgDemo.out.accept("done");
            run = null;
            Gdx.app.exit();
        }
    }

    /** Menus and conversations have the keys to themselves. */
    private void ask(boolean menus) {
        if (asked != menus) {
            asked = menus;
            if (menus) {
                context().input().pushContext("ui");
            } else {
                context().input().popContext();
            }
        }
    }

    private void fight(Input input) {
        Fighter f = world().get(place.player, Fighter.class);
        f.strike |= input.justPressed("strike");
        f.dodge |= input.justPressed("dodge");
        f.block = input.pressed("block") && place.story.worn().wears("shield");
    }

    /** Who falls wakes up in the village, with all that they had. */
    private void fallen(float delta) {
        if (fallen < 0f) {
            if (place.fell()) {
                fallen = 0f;
                world().remove(place.player, CharacterControls.class);
                Intent wish = world().get(place.player, Intent.class);
                wish.moveX = 0f;
                wish.moveZ = 0f;
                world().get(place.player, AnimationLayer.class).clip = null;
                world().get(place.player, AnimationStates.class).set("dead", true);
                hud.say(context().strings().get("fell"));
            }
            return;
        }
        fallen += delta;
        if (fallen > LIES && !leaving) {
            leaving = true;
            SaveData all = place.save();
            for (String each : new String[] {"x", "y", "z", "health"}) {
                all.remove(each);
            }
            all.set("map", RpgDemo.VILLAGE);
            go(new RpgScene(RpgDemo.VILLAGE, all, "player"));
        }
    }

    private void begin() {
        LOG.info(String.format(Locale.ROOT, "%s: ready after %.0f ms, navmesh %s", map,
                (System.nanoTime() - begun) / 1e6, place.baked ? "baked" : "built"));
        ready = true;
        if (RpgDemo.VILLAGE.equals(map)) {
            daylight = new Daylight(world(), context(), place.clock, place.level);
        } else {
            context().renderer().environment().show(place.level.environment());
        }
        world().add(place.player, new CharacterControls());
        camera.target = world().ref(place.player);
        stand();
        if (RpgDemo.run != null) {
            if (left != 0L) {
                RpgDemo.out.accept(String.format(Locale.ROOT, "%s: %.1f s after the door", map,
                        (System.nanoTime() - left) / 1e9));
            }
            run = new Run(world(), place, RpgDemo.run);
            context().time().setTimeScale(Float.parseFloat(System.getProperty("speed", "1")));
            times = new FrameTimes();
        }
        context().renderer().materials().warmUp(world());
        cover.addAction(Actions.sequence(Actions.fadeOut(COVER_FADE), Actions.removeActor()));
    }

    /** For pictures of a dev run: {@code -Dhour=20 -Dview=x,z,yaw,pitch,distance[,somebody to talk to]},
     * {@code -Dscreen=BAG}, {@code -Dlang=de}. */
    private void stand() {
        String hour = System.getProperty("hour");
        if (hour != null) {
            place.clock.set(1, Float.parseFloat(hour));
            place.schedules.settle();
        }
        String lang = System.getProperty("lang");
        if (lang != null) {
            context().strings().setLanguage(lang);
        }
        String asked = System.getProperty("screen");
        if (asked != null) {        // with something to show
            for (String each : new String[] {"coin", "sword", "shield", "cap", "coat"}) {
                place.story.give(each, "coin".equals(each) ? 40 : 1);
            }
            place.story.gear.equip(place.player, "shield");
            place.story.quests.start("lantern");
            place.story.quests.start("herbs");
            timers().after(1f, () -> screens.show(Screens.Screen.valueOf(asked)));
        }
        String view = System.getProperty("view");
        if (view == null) {
            return;
        }
        String[] v = view.split(",");
        float x = Float.parseFloat(v[0]);
        float z = Float.parseFloat(v[1]);
        world().get(place.player, Transform.class).teleport(x, place.level.terrain() == null ? 0.1f
                : place.level.terrain().heightAt(x, z) + 0.1f, z);
        camera.yaw = Float.parseFloat(v[2]);
        camera.pitch = Float.parseFloat(v[3]);
        camera.distance = Float.parseFloat(v[4]);
        camera.returnSpeed = 0f;
        if (v.length > 5) {
            place.story.use(place.level.find(v[5]));
        }
    }

    @Override
    protected void exit() {
        context().input().setMouseCaught(false);
        ask(false);
        context().time().setPaused(false);
        if (place != null) {
            place.dispose();
        }
    }
}
