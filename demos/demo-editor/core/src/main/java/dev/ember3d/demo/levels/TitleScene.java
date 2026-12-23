package dev.ember3d.demo.levels;

import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;

/** The three levels to choose from. */
final class TitleScene extends Scene {

    @Override
    protected void enter(EngineContext context) {
        context.renderer().environment().show("env.valley-evening");
        Table all = new Table();
        all.setFillParent(true);
        all.add(new Label("Made in the editor", ui().skin())).padBottom(ui().dp(24f)).row();
        entry(all, "The House", LevelsDemo.HOUSE, null);
        entry(all, "The Crypt", LevelsDemo.CRYPT, null);
        entry(all, "Another crypt", LevelsDemo.DUNGEON, 1L);
        entry(all, "The Valley", LevelsDemo.VALLEY, null);
        ui().stage().addActor(all);
    }

    private void entry(Table all, String title, String level, Long seed) {
        all.add(LevelScene.button(ui(), title, () -> context().scenes().replace(new LevelScene(level, seed))))
                .width(ui().dp(240f)).height(ui().dp(48f)).padBottom(ui().dp(10f)).row();
    }

    @Override
    protected void update(float delta) {
    }
}
