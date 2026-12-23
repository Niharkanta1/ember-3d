package dev.ember3d.demo.rpg;

import com.badlogic.gdx.math.Interpolation;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.actions.Actions;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.app.EngineContext;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.interaction.InteractionPrompt;
import dev.ember3d.kit.quests.Objective;
import dev.ember3d.kit.quests.Quest;
import dev.ember3d.ui.HudBar;
import dev.ember3d.ui.Ui;
import java.util.Locale;

/** What is on the screen while playing: health, the hour, the followed quest with its marker, and news. */
final class Hud {

    private static final int LINES = 4;
    private static final float LINE_SECONDS = 4f;
    /** Nearer than this one has arrived, and the marker goes. */
    private static final float ARRIVED = 3f;
    private static final float EDGE = 34f;

    private final World world;
    private final EngineContext context;
    private final Ui ui;
    private final Place place;
    private final HudBar health;
    private final Label hour;
    private final Label quest;
    private final Label arrows;
    private final Label marker;
    private final Table news = new Table();
    private final Table all = new Table();
    private final InteractionPrompt prompt;
    private final Vector3 at = new Vector3();
    private final Vector3 to = new Vector3();
    private final IntArray spots = new IntArray();
    private int minute = -1;
    private int shownArrows = -1;
    private String shownQuest = "";
    private String language = "";
    private int metres = -1;

    Hud(World world, EngineContext context, Ui ui, Place place) {
        this.world = world;
        this.context = context;
        this.ui = ui;
        this.place = place;
        health = new HudBar(ui.skin());
        hour = new Label("", ui.skin());
        quest = new Label("", ui.skin());
        arrows = new Label("", ui.skin());
        marker = new Label("", ui.skin());
        quest.setWrap(true);
        marker.setAlignment(Align.center);
        marker.setColor(1f, 0.85f, 0.4f, 1f);
        all.setFillParent(true);
        all.setTouchable(Touchable.disabled);
        all.top().left().pad(10f);
        all.add(health).width(150f).height(12f).left().row();
        all.add(hour).left().padTop(4f).row();
        all.add(quest).width(220f).left().padTop(4f).row();
        all.add(arrows).left().padTop(4f);
        news.setFillParent(true);
        news.setTouchable(Touchable.disabled);
        news.top().padTop(8f);
        prompt = new InteractionPrompt(ui.skin(), context.input(), context.strings());
        ui.stage().addActor(all);
        ui.stage().addActor(marker);
        ui.stage().addActor(news);
        ui.stage().addActor(prompt);
    }

    void say(String line) {
        if (news.getChildren().size >= LINES) {
            news.getChildren().first().remove();
        }
        Label label = new Label(line, ui.skin());
        label.addAction(Actions.sequence(Actions.delay(LINE_SECONDS), Actions.fadeOut(0.4f, Interpolation.fade),
                Actions.run(() -> news.removeActor(label, false)), Actions.removeActor()));
        news.add(label).padBottom(2f).row();
        news.toFront();
    }

    /** @param playing nothing is before the game, no conversation and no screen */
    void update(boolean playing) {
        float x = 10f + ui.safeInsets().left();
        all.padLeft(x).padTop(10f + ui.safeInsets().top());
        all.setVisible(playing);
        marker.setVisible(playing);
        if (playing) {
            prompt.update(world, context.renderer().camera(), place.player);
        } else {
            prompt.setVisible(false);
            return;
        }
        Health h = world.get(place.player, Health.class);
        health.setValue(h.current / (float) h.max);
        boolean other = !language.equals(context.strings().language());
        language = context.strings().language();
        if (place.clock.minute() != minute || other) {
            minute = place.clock.minute();
            hour.setText(context.strings().format("day", place.clock.day(),
                    String.format(Locale.ROOT, "%02d:%02d", minute / 60, minute % 60)));
        }
        Quest followed = place.story.quests.followed();
        Objective next = followed == null ? null : followed.next();
        follow(followed, next);
        point(next);
        int left = place.story.worn().wears("bow") ? place.story.bag().count("arrow") : -1;
        if (left != shownArrows || other) {
            shownArrows = left;
            arrows.setText(left < 0 ? "" : context.strings().get("item.arrow") + ": " + left);
        }
    }

    private void follow(Quest followed, Objective next) {
        String text = "";
        if (followed != null) {
            text = context.strings().get(followed.title());
            if (next != null) {
                text += "\n- " + context.strings().get(next.text())
                        + (next.need() > 1 ? " " + Math.min(next.have(), next.need()) + "/" + next.need() : "");
            }
        }
        if (!text.equals(shownQuest)) {
            shownQuest = text;
            quest.setText(text);
        }
    }

    /** Points to the nearest place of the objective, or to the way out of this map to it. */
    private void point(Objective next) {
        if (next == null || !place.towards(next.place(), at)) {
            marker.setVisible(false);
            return;
        }
        float far = at.dst(place.at(place.player));
        if (far < ARRIVED) {
            marker.setVisible(false);
            return;
        }
        if (Math.round(far) != metres) {
            metres = Math.round(far);
            marker.setText("v\n" + metres + " m");
        }
        to.set(at).add(0f, 2.6f, 0f);
        boolean behind = to.sub(context.renderer().camera().position).dot(context.renderer().camera().direction) < 0f;
        to.set(at).add(0f, 2.6f, 0f);
        context.renderer().camera().project(to, 0f, 0f, ui.width(), ui.height());
        float x = behind ? ui.width() - to.x : to.x;
        float y = behind ? EDGE : to.y;
        marker.pack();
        marker.setPosition(MathUtils.clamp(x, EDGE, ui.width() - EDGE), MathUtils.clamp(y, EDGE, ui.height() - EDGE),
                Align.center);
    }
}
