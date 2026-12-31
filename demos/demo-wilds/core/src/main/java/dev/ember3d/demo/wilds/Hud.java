package dev.ember3d.demo.wilds;

import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.math.Interpolation;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.actions.Actions;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.Align;
import dev.ember3d.app.EngineContext;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.interaction.InteractionPrompt;
import dev.ember3d.kit.vehicle.Vehicle;
import dev.ember3d.ui.HudBar;
import dev.ember3d.ui.Ui;
import java.util.ArrayList;
import java.util.List;

/** What is on the screen while playing: health or speed, the beacons, the way to the nearest dark one, and news. */
final class Hud {

    private static final int LINES = 4;
    private static final float LINE_SECONDS = 4f;
    private static final float EDGE = 34f;
    private static final float ARRIVED = 6f;

    private final World world;
    private final EngineContext context;
    private final Ui ui;
    private final Wilds wilds;
    private final HudBar health;
    private final Label speed;
    private final List<Label> beacons = new ArrayList<>();
    private final Label chests;
    private final Label marker;
    private final Table news = new Table();
    private final Table all = new Table();
    private final InteractionPrompt prompt;
    private final Vector3 to = new Vector3();
    private int kmh = -1;
    private int lit = -1;
    private int opened = -1;
    private int metres = -1;
    private String language = "";

    Hud(World world, EngineContext context, Ui ui, Wilds wilds) {
        this.world = world;
        this.context = context;
        this.ui = ui;
        this.wilds = wilds;
        health = new HudBar(ui.skin());
        speed = new Label("", ui.skin());
        chests = new Label("", ui.skin());
        marker = new Label("", ui.skin());
        marker.setAlignment(Align.center);
        marker.setColor(1f, 0.85f, 0.4f, 1f);
        all.setFillParent(true);
        all.setTouchable(Touchable.disabled);
        all.top().left();
        all.add(health).width(150f).height(12f).left().row();
        all.add(speed).left().padTop(4f).row();
        for (int i = 0; i < wilds.places.beacons.size(); i++) {
            Label label = new Label("", ui.skin());
            beacons.add(label);
            all.add(label).left().row();
        }
        all.add(chests).left().padTop(4f);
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

    /** @param playing no menu is before the game */
    void update(boolean playing) {
        all.padLeft(10f + ui.safeInsets().left()).padTop(10f + ui.safeInsets().top());
        all.setVisible(playing);
        marker.setVisible(playing);
        if (playing && wilds.player != World.NONE) {
            prompt.update(world, context.renderer().camera(), wilds.player);
        } else {
            prompt.setVisible(false);
        }
        if (!playing) {
            return;
        }
        health.setVisible(wilds.player != World.NONE);
        if (wilds.player != World.NONE) {
            Health h = world.get(wilds.player, Health.class);
            health.setValue(h.current / (float) h.max);
        }
        int now = wilds.driving ? Math.round(Math.abs(world.get(wilds.car, Vehicle.class).speed) * 3.6f) : -1;
        boolean other = !language.equals(context.strings().language());
        if (now != kmh) {
            kmh = now;
            speed.setText(now < 0 ? "" : now + " km/h");
        }
        if (wilds.lit() != lit || wilds.chests() != opened || other) {
            language = context.strings().language();
            lit = wilds.lit();
            opened = wilds.chests();
            for (int i = 0; i < beacons.size(); i++) {
                String id = wilds.places.beacons.get(i).id();
                boolean burns = wilds.isLit(id);
                beacons.get(i).setText((burns ? "+ " : "- ") + context.strings().get("beacon." + id));
                beacons.get(i).setColor(1f, burns ? 0.8f : 1f, burns ? 0.35f : 1f, burns ? 1f : 0.75f);
            }
            chests.setText(context.strings().format("chests", opened, wilds.places.chests));
        }
        point();
    }

    /** To the nearest beacon that is dark, at the picture's edge when it is not in it. */
    private void point() {
        Places.Beacon next = null;
        float best = Float.MAX_VALUE;
        for (int i = 0; i < wilds.places.beacons.size(); i++) {
            Places.Beacon each = wilds.places.beacons.get(i);
            float far = Places.flat2(each.at(), wilds.here());
            if (far < best && !wilds.isLit(each.id())) {
                best = far;
                next = each;
            }
        }
        float far = (float) Math.sqrt(best);
        if (next == null || far < ARRIVED) {
            marker.setVisible(false);
            return;
        }
        if (Math.round(far) != metres) {
            metres = Math.round(far);
            marker.setText("v\n" + metres + " m");
        }
        Camera camera = context.renderer().camera();
        to.set(next.at()).add(0f, 3.2f, 0f).sub(camera.position);
        boolean behind = to.dot(camera.direction) < 0f;
        to.set(next.at()).add(0f, 3.2f, 0f);
        camera.project(to, 0f, 0f, ui.width(), ui.height());
        marker.pack();
        marker.setPosition(MathUtils.clamp(behind ? ui.width() - to.x : to.x, EDGE, ui.width() - EDGE),
                MathUtils.clamp(behind ? EDGE : to.y, EDGE, ui.height() - EDGE), Align.center);
    }
}
