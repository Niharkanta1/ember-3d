package dev.ember3d.demo.platformer.ui;

import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import dev.ember3d.demo.platformer.rules.LevelRun;
import dev.ember3d.ui.HudCounter;
import dev.ember3d.ui.Ui;

/** Hearts, coins and time over the game, and a line that comes and goes. */
public final class LevelHud {

    private static final float MESSAGE_SECONDS = 3f;

    private final HudCounter hearts;
    private final HudCounter coins;
    private final HudCounter time;
    private final HudCounter crystals;
    private final Label message;
    private final Table messagePanel;
    private float messageLeft;

    /** @param withCrystals whether the level has crystals to count */
    public LevelHud(Ui ui, boolean withCrystals) {
        hearts = new HudCounter(ui.skin(), "Hearts", null);
        coins = new HudCounter(ui.skin(), "Coins", null);
        time = new HudCounter(ui.skin(), "Time", null);
        crystals = withCrystals ? new HudCounter(ui.skin(), "Crystals", null) : null;
        Table counters = new Table();
        counters.setBackground(ui.skin().getDrawable("panel"));
        counters.pad(ui.dp(6f), ui.dp(12f), ui.dp(6f), ui.dp(12f));
        counters.add(hearts).padRight(ui.dp(16f));
        if (withCrystals) {
            counters.add(crystals).padRight(ui.dp(16f));
        }
        counters.add(coins).padRight(ui.dp(16f));
        counters.add(time);
        message = new Label("", ui.skin());
        messagePanel = new Table();
        messagePanel.setBackground(ui.skin().getDrawable("panel"));
        messagePanel.add(message).pad(ui.dp(4f), ui.dp(12f), ui.dp(4f), ui.dp(12f));
        messagePanel.setVisible(false);
        Table top = new Table();
        top.setFillParent(true);
        top.setTouchable(Touchable.disabled);
        top.top().padTop(ui.dp(10f));
        top.add(counters).row();
        top.add(messagePanel).padTop(ui.dp(6f));
        ui.stage().addActor(top);
    }

    /** Shows a line for a few seconds. */
    public void show(String text) {
        message.setText(text);
        messagePanel.setVisible(true);
        messageLeft = MESSAGE_SECONDS;
    }

    public void update(LevelRun run, float delta) {
        hearts.setValue(run.hearts());
        coins.setValue(run.coins());
        time.setSeconds(run.seconds());
        if (crystals != null) {
            crystals.setValue(run.crystals());
        }
        messageLeft -= delta;
        if (messageLeft <= 0f) {
            messagePanel.setVisible(false);
        }
    }
}
