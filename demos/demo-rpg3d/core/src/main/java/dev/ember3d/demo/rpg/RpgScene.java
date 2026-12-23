package dev.ember3d.demo.rpg;

import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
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
import dev.ember3d.kit.physics.PhysicsCameraProbe;
import dev.ember3d.particles.EffectSourceSystem;
import dev.ember3d.save.WorldFlags;
import java.util.Locale;

/**
 * Plays a map of the RPG (F3-137): WASD or the stick walks, the mouse or a finger at the right looks, Space jumps,
 * T waits an hour.
 */
final class RpgScene extends Scene {

    private static final Log LOG = Log.get("demo");
    private static final float MORNING = 7.6f;

    private final String map;
    private Place place;
    private Daylight daylight;
    private FollowCamera camera;
    private Label hour;
    private int shownMinute = -1;
    private long begun;

    RpgScene(String map) {
        this.map = map;
    }

    @Override
    protected void enter(EngineContext context) {
        begun = System.nanoTime();
        world().addSystem(new CharacterControlsSystem(world(), context.input(), context.renderer().camera()));
        place = new Place(world(), context.assets(), context.prefabs(), context.events(), context.time(),
                new WorldFlags(context.events()), map);
        world().addSystem(new CharacterAnimationSystem(world(), context.events()));
        world().addSystem(new AnimationStatesSystem(world(), context.assets(), context.events()));
        world().addSystem(new EffectSourceSystem(world(), context.particles()));
        camera = world().add(world().create(), new FollowCamera());
        camera.distance = 5.5f;
        camera.focusOffset.set(0f, 1.5f, 0f);
        camera.probeMask = ~(1 << Place.PLAYER_LAYER | 1 << Place.PEOPLE_LAYER);
        world().addSystem(new FollowCameraSystem(world(), context.renderer().camera(), context.time(),
                context.input(), new PhysicsCameraProbe(place.physics)));
        context.audio().listenFromCamera();
        Table top = new Table();
        top.setFillParent(true);
        hour = new Label("", ui().skin());
        top.top().left().add(hour).pad(ui().dp(12f));
        ui().stage().addActor(top);
        context.input().setMouseCaught(true);
    }

    @Override
    protected void update(float delta) {
        if (daylight == null) {
            if (!place.load(1, Float.parseFloat(System.getProperty("hour", String.valueOf(MORNING))))) {
                return;
            }
            begin();
        }
        if (context().input().justPressed("wait")) {
            place.waitUntil((place.clock.hour() + 1f) % 24f);
        }
        place.update();
        daylight.update(delta);
        if (place.clock.minute() != shownMinute) {
            shownMinute = place.clock.minute();
            hour.setText(String.format(Locale.ROOT, "Day %d, %02d:%02d", place.clock.day(), shownMinute / 60,
                    shownMinute % 60));
        }
    }

    private void begin() {
        LOG.info(String.format(Locale.ROOT, "%s: ready after %.0f ms, navmesh %s", map,
                (System.nanoTime() - begun) / 1e6, place.baked ? "baked" : "built"));
        daylight = new Daylight(world(), context(), place.clock, place.level);
        world().add(place.player, new CharacterControls());
        camera.target = world().ref(place.player);
        stand();
        context().renderer().materials().warmUp(world());
    }

    /** For pictures of a dev run: {@code -Dhour=20 -Dview=x,z,yaw,pitch,distance}. */
    private void stand() {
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
    }

    @Override
    protected void exit() {
        context().input().setMouseCaught(false);
        if (place != null) {
            place.dispose();
        }
    }
}
