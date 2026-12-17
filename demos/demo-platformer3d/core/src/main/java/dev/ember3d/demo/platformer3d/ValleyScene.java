package dev.ember3d.demo.platformer3d;

import dev.ember3d.app.EngineContext;
import dev.ember3d.camera.FollowCamera;
import dev.ember3d.camera.FollowCameraSystem;
import dev.ember3d.demo.platformer.scene.LevelScene;
import dev.ember3d.demo.platformer.scene.PlatformerGame;
import dev.ember3d.demo.platformer.ui.GameSettings;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.character.LedgeGrab;
import dev.ember3d.kit.physics.PhysicsCameraProbe;
import dev.ember3d.physics.Physics;

/** Plays a level from behind the hero, with a camera that the player turns. */
final class ValleyScene extends LevelScene {

    private static final String DROP_ACTION = "drop";
    private static final float CAMERA_DISTANCE = 6f;
    private static final float CAMERA_PITCH = 20f;

    private FollowCamera camera;

    ValleyScene(PlatformerGame game, String map) {
        super(game, map);
    }

    @Override
    protected void addCamera(EngineContext context, Physics physics) {
        camera = world().add(world().create(), new FollowCamera());
        camera.distance = CAMERA_DISTANCE;
        camera.pitch = CAMERA_PITCH;
        GameSettings.read(context.saves().settings()).apply(camera);
        world().addSystem(new FollowCameraSystem(world(), context.renderer().camera(), context.time(), context.input(),
                new PhysicsCameraProbe(physics)));
        world().addSystem(new BoardEasingSystem(world()));
        context.input().setMouseCaught(true);
    }

    @Override
    protected void followHero(int hero) {
        camera.target = world().ref(hero);
    }

    /** The on-screen button to let go is there while the hero hangs on a ledge. */
    @Override
    protected void updateLevel(float delta) {
        int hero = run().hero();
        LedgeGrab ledge = hero == World.NONE ? null : world().get(hero, LedgeGrab.class);
        context().input().setTouchButtonVisible(DROP_ACTION, ledge != null && ledge.hanging);
    }

    @Override
    protected void menuChanged(boolean open) {
        context().input().setMouseCaught(!open);
        if (!open) {
            GameSettings.read(context().saves().settings()).apply(camera);
        }
    }

    @Override
    protected void exit() {
        context().input().setMouseCaught(false);
        super.exit();
    }
}
