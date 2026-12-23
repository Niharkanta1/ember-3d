package dev.ember3d.demo.strategy;

import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.camera.StrategyCamera;
import dev.ember3d.camera.StrategyCameraSystem;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelLoader;

/** The menu before a match, over the map that was chosen last. */
final class TitleScene extends Scene {

    private StrategyCamera camera;

    @Override
    protected void enter(EngineContext context) {
        context.time().setPaused(false);
        Menus.settle(context);
        context.renderer().groundShade().clear();
        Level level = new LevelLoader(context.assets(), context.prefabs()).load(world(),
                Menus.chosen(context).map());
        context.renderer().environment().show(level.environment());
        camera = world().add(world().create(), new StrategyCamera());
        camera.pointerInput = false;
        camera.zoom = 0.45f;
        float at = -level.terrain().sizeX() * 0.32f;
        camera.jumpTo(at, at);
        world().addSystem(new StrategyCameraSystem(world(), context.renderer().camera(), context.time(),
                context.input()).setGround(level.terrain()::heightAt));
        context.input().pushContext("ui");
        new Menus(context, ui()).title(0);
    }

    @Override
    protected void update(float delta) {
        camera.yaw += 3f * delta;
    }

    @Override
    protected void exit() {
        context().input().popContext();
    }
}
