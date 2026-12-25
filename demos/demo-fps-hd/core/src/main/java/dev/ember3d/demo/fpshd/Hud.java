package dev.ember3d.demo.fpshd;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable;
import dev.ember3d.app.EngineContext;
import dev.ember3d.demo.shooter.Gun;
import dev.ember3d.demo.shooter.LevelPlay;
import dev.ember3d.i18n.Strings;
import dev.ember3d.kit.combat.HitscanHit;
import dev.ember3d.kit.common.Damaged;
import dev.ember3d.kit.common.Health;
import dev.ember3d.ui.Ui;

/** The cross while not aiming, the ammunition, what happened, and red at the edges when hurt (F3-165). */
final class Hud {

    private static final Color HIT = new Color(1f, 1f, 1f, 1f);
    private static final Color HEAD = new Color(1f, 0.35f, 0.25f, 1f);
    private static final Color HURT = new Color(0.62f, 0.03f, 0.02f, 1f);
    private static final float HIT_SECONDS = 0.22f;
    private static final float HURT_SECONDS = 1.3f;
    private static final int EDGE_STEPS = 14;

    private final EngineContext context;
    private final Ui ui;
    private final LevelPlay play;
    private final PlayerView view;
    private final Table all;
    private final Label told;
    private final Label rounds;
    private final StringBuilder text = new StringBuilder();
    private final Vector3 from = new Vector3();
    private String lastTold = "";
    private float toldLeft;
    private float hitLeft;
    private float hurtLeft;
    private float red;
    private boolean head;
    private int shown = Integer.MIN_VALUE;

    Hud(Ui ui, EngineContext context, LevelPlay play, PlayerView view) {
        this.ui = ui;
        this.context = context;
        this.play = play;
        this.view = view;
        told = new Label("", ui.skin());
        rounds = new Label("", ui.skin());
        all = new Table();
        all.setFillParent(true);
        all.setTouchable(Touchable.disabled);
        all.setVisible(false);
        all.pad(ui.dp(18f));
        all.add(told).expand().top().padTop(ui.dp(46f)).row();
        all.add(rounds).right();
        ui.stage().addActor(new Marks(((TextureRegionDrawable) ui.skin().getDrawable("white")).getRegion()));
        ui.stage().addActor(all);
        context.events().on(HitscanHit.class, h -> {
            if (h.shooter() == play.player && h.damage() > 0 && play.world.isAlive(h.target())
                    && play.world.has(h.target(), Health.class)) {
                hitLeft = HIT_SECONDS;
                head = "head".equals(h.part());
            }
        });
        context.events().on(Damaged.class, d -> {
            if (d.target() == play.player) {
                red = Math.min(1f, red + d.amount() / 40f);
                if (d.source() != d.target() && play.world.isAlive(d.source())) {
                    from.set(play.at(d.source()));
                    hurtLeft = HURT_SECONDS;
                }
            }
        });
    }

    /** Shows a text by its key, or a text of the level as it is. */
    void say(String key, float seconds) {
        Strings strings = context.strings();
        told.setText(strings.has(key) ? strings.get(key) : key);
        toldLeft = seconds;
    }

    void visible(boolean on) {
        all.setVisible(on);
    }

    void update(float delta) {
        hitLeft -= delta;
        hurtLeft -= delta;
        Health h = play.world.get(play.player, Health.class);
        float missing = 1f - Math.max(0f, h.current / (float) h.max);
        red += (missing - red) * Math.min(1f, delta * 3f);
        Gun g = view.gun();
        boolean loads = g.ammo.reloadLeft > 0f;
        int code = ((play.gun * 100 + g.ammo.loaded) * 1000 + Math.max(-1, g.ammo.reserve) + 1) * 2 + (loads ? 1 : 0);
        if (code != shown) {
            shown = code;
            rounds(g, loads);
        }
        if (!play.locks.told.equals(lastTold)) {
            lastTold = play.locks.told;
            say(lastTold, 5f);
        }
        if (toldLeft > 0f) {
            toldLeft -= delta;
            if (toldLeft <= 0f) {
                told.setText("");
            }
        }
    }

    private void rounds(Gun g, boolean loads) {
        Strings strings = context.strings();
        text.setLength(0);
        text.append(strings.get("weapon." + g.name)).append("   ");
        if (loads) {
            text.append(strings.get("hud.loading"));
        } else {
            text.append(g.ammo.loaded).append(" / ");
            if (g.ammo.reserve < 0) {
                text.append('-');
            } else {
                text.append(g.ammo.reserve);
            }
        }
        rounds.setText(text);
    }

    /** Drawn under the texts. */
    private final class Marks extends Actor {

        private final TextureRegion white;

        Marks(TextureRegion white) {
            this.white = white;
            setTouchable(Touchable.disabled);
        }

        @Override
        public void draw(Batch batch, float parentAlpha) {
            if (!all.isVisible()) {
                return;
            }
            float width = getStage().getWidth();
            float height = getStage().getHeight();
            float cx = width / 2f;
            float cy = height / 2f;
            float dp = ui.dp(1f);
            edges(batch, width, height);
            float cross = view.held() == null ? 0f : 1f - 2f * view.held().view.aimed;   // the sight takes its place
            if (cross > 0f && !play.lost && !play.won) {
                batch.setColor(1f, 1f, 1f, 0.85f * cross);
                float gap = 3f * dp + view.spread() / view.camera.fieldOfView * height;
                for (int i = 0; i < 4; i++) {
                    bar(batch, cx, cy, i * 90f, gap, 7f * dp, 2f * dp);
                }
            }
            if (hitLeft > 0f) {
                batch.setColor(head ? HEAD : HIT);
                for (int i = 0; i < 4; i++) {
                    bar(batch, cx, cy, 45f + i * 90f, 7f * dp, 9f * dp, 2.5f * dp);
                }
            }
            if (hurtLeft > 0f) {
                Vector3 here = play.at(play.player);
                float way = MathUtils.atan2(from.x - here.x, from.z - here.z) * MathUtils.radiansToDegrees;
                batch.setColor(1f, 0.2f, 0.15f, Math.min(1f, hurtLeft));
                for (int part = -2; part <= 2; part++) {
                    bar(batch, cx, cy, way - view.camera.yaw + part * 6f, 74f * dp, 6f * dp, 9f * dp);
                }
            }
            batch.setColor(Color.WHITE);
        }

        /** Thin frames that get weaker inwards. */
        private void edges(Batch batch, float width, float height) {
            if (red < 0.03f) {
                return;
            }
            float step = height * (0.1f + 0.12f * red) / EDGE_STEPS;
            for (int i = 0; i < EDGE_STEPS; i++) {
                float share = 1f - i / (float) EDGE_STEPS;
                batch.setColor(HURT.r, HURT.g, HURT.b, share * share * red * 0.75f);
                float in = i * step;
                batch.draw(white, in, in, width - 2f * in, step);
                batch.draw(white, in, height - in - step, width - 2f * in, step);
                batch.draw(white, in, in + step, step, height - 2f * (in + step));
                batch.draw(white, width - in - step, in + step, step, height - 2f * (in + step));
            }
        }

        /** A bar that begins so far from the middle, up at 0 degrees and to the left at 90. */
        private void bar(Batch batch, float cx, float cy, float degrees, float gap, float length, float thick) {
            batch.draw(white, cx - thick / 2f, cy + gap, thick / 2f, -gap, thick, length, 1f, 1f, degrees);
        }
    }
}
