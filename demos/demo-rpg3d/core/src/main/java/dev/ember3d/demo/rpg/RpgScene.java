package dev.ember3d.demo.rpg;

import dev.ember3d.animation.AnimationStatesSystem;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.camera.FollowCamera;
import dev.ember3d.camera.FollowCameraSystem;
import dev.ember3d.core.Log;
import dev.ember3d.ecs.Transform;
import dev.ember3d.kit.character.CharacterAnimationSystem;
import dev.ember3d.kit.character.CharacterControls;
import dev.ember3d.kit.character.CharacterControlsSystem;
import dev.ember3d.kit.dialogue.TalkCamera;
import dev.ember3d.kit.dialogue.TalkView;
import dev.ember3d.kit.physics.PhysicsCameraProbe;
import dev.ember3d.kit.travel.MapExitSystem;
import dev.ember3d.particles.EffectSourceSystem;
import dev.ember3d.save.SaveData;
import java.util.Locale;

/**
 * Plays a map of the RPG (F3-137): WASD or the stick walks, the mouse or a finger at the right looks, Space jumps,
 * E talks and uses, T waits an hour.
 */
final class RpgScene extends Scene {

    private static final Log LOG = Log.get("demo");

    private final String map;
    private final SaveData data;
    private final String arrival;
    private Place place;
    /** Null under the ground. */
    private Daylight daylight;
    private boolean ready;
    private Hud hud;
    private FollowCamera camera;
    private long begun;
    private boolean caught;

    /** @param data what the player brings, or null for a new game */
    RpgScene(String map, SaveData data, String arrival) {
        this.map = map;
        this.data = data;
        this.arrival = arrival;
    }

    @Override
    protected void enter(EngineContext context) {
        begun = System.nanoTime();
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
    }

    private Scene leave(String to, String where) {
        SaveData all = place.save();
        for (String each : new String[] {"x", "y", "z"}) {
            all.remove(each);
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
        boolean playing = place.story.talks.current() == null;
        if (caught != playing) {
            caught = playing;
            context().input().setMouseCaught(playing);
        }
        if (playing && context().input().justPressed("wait")) {
            place.waitUntil((place.clock.hour() + 1f) % 24f);
        }
        place.update();
        if (daylight != null) {
            daylight.update(delta);
        }
        hud.update(playing);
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
        context().renderer().materials().warmUp(world());
    }

    /** For pictures of a dev run: {@code -Dhour=20 -Dview=x,z,yaw,pitch,distance[,somebody to talk to]}. */
    private void stand() {
        String hour = System.getProperty("hour");
        if (hour != null) {
            place.clock.set(1, Float.parseFloat(hour));
            place.schedules.settle();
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
        if (place != null) {
            place.dispose();
        }
    }
}
