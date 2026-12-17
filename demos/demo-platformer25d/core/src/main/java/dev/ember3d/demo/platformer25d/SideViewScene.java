package dev.ember3d.demo.platformer25d;

import com.badlogic.gdx.math.Rectangle;
import dev.ember3d.app.EngineContext;
import dev.ember3d.camera.SideCamera;
import dev.ember3d.camera.SideCameraSystem;
import dev.ember3d.demo.platformer.scene.LevelScene;
import dev.ember3d.demo.platformer.scene.PlatformerGame;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.character.CharacterControls;
import dev.ember3d.physics.Physics;

/** Plays a level from the side: the hero runs along X and stays on the line z = 0. */
final class SideViewScene extends LevelScene {

    private static final float CAMERA_DISTANCE = 12f;
    private static final float FACING_RIGHT = 90f;
    /** The level's outline, which the camera never looks beyond; in metres along X and up. */
    private static final Rectangle LEVEL_BOUNDS = new Rectangle(-17.5f, -6f, 249f, 55f);
    /** How quickly the hero is brought back to the line when something pushed it off, per second. */
    private static final float LINE_PULL = 8f;

    private SideCamera camera;

    SideViewScene(PlatformerGame game, String map) {
        super(game, map);
    }

    @Override
    protected void addCamera(EngineContext context, Physics physics) {
        camera = world().add(world().create(), new SideCamera());
        camera.distance = CAMERA_DISTANCE;
        camera.bounds = LEVEL_BOUNDS;
        world().addSystem(new SideCameraSystem(world(), context.renderer().camera(), context.time()));
    }

    @Override
    protected void followHero(int hero) {
        camera.target = world().ref(hero);
        world().get(hero, CharacterControls.class).sideAxis.set(camera.axis);
        world().get(hero, Transform.class).setRotation(FACING_RIGHT, 0f, 0f);
    }

    @Override
    protected void updateLevel(float delta) {
        int hero = run().hero();
        if (hero != World.NONE) {
            float off = world().get(hero, Transform.class).position.z;
            world().get(hero, CharacterController.class).addMotion(0f, 0f, -off * Math.min(1f, LINE_PULL * delta));
        }
    }
}
