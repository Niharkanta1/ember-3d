package dev.ember3d.demo.tps;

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
import dev.ember3d.ecs.World;
import dev.ember3d.i18n.Strings;
import dev.ember3d.kit.combat.HitscanHit;
import dev.ember3d.kit.common.Damaged;
import dev.ember3d.kit.common.Health;
import dev.ember3d.ui.Ui;

/** The cross, the ammunition, what to do, hints, and red at the edges when hurt (F3-164). */
final class Hud {

    private static final Color HIT = new Color(1f, 1f, 1f, 1f);
    private static final Color HEAD = new Color(1f, 0.35f, 0.25f, 1f);
    private static final Color BLOCKED = new Color(1f, 0.45f, 0.3f, 0.95f);
    private static final Color HURT = new Color(0.62f, 0.03f, 0.02f, 1f);
    private static final float HIT_SECONDS = 0.22f;
    private static final float HURT_SECONDS = 1.3f;
    private static final int HURTS = 4;
    private static final int EDGE_STEPS = 14;
    private static final String[] HINTS = {"hint.cover", "hint.aim", "hint.grenade"};
    private static final float HINT_SECONDS = 7f;

    private final EngineContext context;
    private final Ui ui;
    private final World world;
    private final DockPlay play;
    private final Hero hero;
    private final Table all;
    private final Label goal;
    private final Label told;
    private final Label rounds;
    private final Label hint;
    private final StringBuilder text = new StringBuilder();
    private final Vector3 v = new Vector3();
    private final Vector3[] from = new Vector3[HURTS];
    private final float[] hurtLeft = new float[HURTS];
    private int nextHurt;
    private int shown = Integer.MIN_VALUE;
    private int shownGoal = Integer.MIN_VALUE;
    private String lastTold = "";
    private float toldLeft;
    private float hitLeft;
    private boolean head;
    private float played;
    private float red;
    private boolean shieldTold;
    boolean hints = true;

    Hud(Ui ui, EngineContext context, World world, DockPlay play, Hero hero) {
        this.ui = ui;
        this.context = context;
        this.world = world;
        this.play = play;
        this.hero = hero;
        for (int i = 0; i < HURTS; i++) {
            from[i] = new Vector3();
        }
        goal = new Label("", ui.skin());
        told = new Label("", ui.skin());
        rounds = new Label("", ui.skin());
        hint = new Label("", ui.skin());
        all = new Table();
        all.setFillParent(true);
        all.setTouchable(Touchable.disabled);
        all.pad(ui.dp(18f));
        all.add(goal).left().colspan(2).row();
        all.add(told).colspan(2).expand().top().padTop(ui.dp(46f)).row();
        all.add(hint).left().expandX();
        all.add(rounds).right();
        ui.stage().addActor(new Marks(((TextureRegionDrawable) ui.skin().getDrawable("white")).getRegion()));
        ui.stage().addActor(all);
        context.events().on(HitscanHit.class, this::hit);
        context.events().on(Damaged.class, d -> {
            if (d.target() == play.level.player) {
                red = Math.min(1f, red + d.amount() / 40f);
                if (d.source() != d.target() && world.isAlive(d.source())) {
                    from[nextHurt].set(play.level.at(d.source()));
                    hurtLeft[nextHurt] = HURT_SECONDS;
                    nextHurt = (nextHurt + 1) % HURTS;
                }
            }
        });
    }

    private void hit(HitscanHit h) {
        if (h.shooter() != play.level.player) {
            return;
        }
        if (h.damage() > 0 && play.level.soldiers.lives(h.target()) || h.damage() > 0 && world.isAlive(h.target())
                && world.has(h.target(), Health.class)) {
            hitLeft = HIT_SECONDS;
            head = "head".equals(h.part());
        } else if (!shieldTold && play.shields.isShield(h.target())) {
            shieldTold = true;
            say("told.shield", 5f);
        }
    }

    /** Shows a text by its key. */
    void say(String key, float seconds) {
        Strings strings = context.strings();
        told.setText(strings.has(key) ? strings.get(key) : key);
        toldLeft = seconds;
    }

    /** The language is another. */
    void renew() {
        shown = Integer.MIN_VALUE;
        shownGoal = Integer.MIN_VALUE;
    }

    void visible(boolean on) {
        all.setVisible(on);
    }

    void update(float delta) {
        Strings strings = context.strings();
        played += delta;
        hitLeft -= delta;
        for (int i = 0; i < HURTS; i++) {
            hurtLeft[i] -= delta;
        }
        Health h = world.get(play.level.player, Health.class);
        float missing = 1f - Math.max(0f, h.current / (float) h.max);
        red += (missing - red) * Math.min(1f, delta * 3f);
        int left = (int) Math.ceil(play.holdLeft());
        int now = play.stage().ordinal() * 1000 + (play.stage() == Stage.HOLD ? left : 0);
        if (now != shownGoal) {
            shownGoal = now;
            goal.setText(strings.format(play.stage().text, left));
        }
        Gun g = hero.gun();
        boolean loads = g.ammo.reloadLeft > 0f;
        int code = ((play.level.gun * 100 + g.ammo.loaded) * 1000 + Math.max(-1, g.ammo.reserve) + 1) * 20
                + play.grenadesLeft * 2 + (loads ? 1 : 0);
        if (code != shown) {
            shown = code;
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
            text.append("    G ").append(play.grenadesLeft);
            rounds.setText(text);
        }
        if (!play.level.locks.told.equals(lastTold)) {
            lastTold = play.level.locks.told;
            say(lastTold, 5f);
        }
        if (toldLeft > 0f) {
            toldLeft -= delta;
            if (toldLeft <= 0f) {
                told.setText("");
            }
        }
        int index = (int) (played / HINT_SECONDS);
        String wanted = hints && index < HINTS.length ? strings.get(HINTS[index]) : "";
        if (!hint.textEquals(wanted)) {
            hint.setText(wanted);
        }
    }

    /** Drawn under the texts: the red edges, the cross and where hits came from. */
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
            if (!play.level.lost && !play.level.won) {
                batch.setColor(1f, 1f, 1f, 0.5f + 0.45f * hero.rig.aim);
                float gap = 3f * dp + hero.spread() / hero.rig.fieldOfView * height * 0.6f;
                for (int i = 0; i < 4; i++) {
                    bar(batch, cx, cy, i * 90f, gap, 7f * dp, 2f * dp);
                }
                batch.draw(white, cx - dp, cy - dp, 2f * dp, 2f * dp);
                if (hero.aim.blocked && hero.rig.aim > 0.5f) {   // the barrel meets something else than the cross
                    v.set(hero.aim.place);
                    context.renderer().camera().project(v, 0f, 0f, width, height);
                    batch.setColor(BLOCKED);
                    bar(batch, v.x, v.y, 45f, -5f * dp, 10f * dp, 2f * dp);
                    bar(batch, v.x, v.y, -45f, -5f * dp, 10f * dp, 2f * dp);
                }
            }
            if (hitLeft > 0f) {
                batch.setColor(head ? HEAD : HIT);
                for (int i = 0; i < 4; i++) {
                    bar(batch, cx, cy, 45f + i * 90f, 7f * dp, 9f * dp, 2.5f * dp);
                }
            }
            Vector3 here = play.level.at(play.level.player);
            for (int i = 0; i < HURTS; i++) {
                if (hurtLeft[i] > 0f) {
                    float way = MathUtils.atan2(from[i].x - here.x, from[i].z - here.z) * MathUtils.radiansToDegrees;
                    batch.setColor(1f, 0.2f, 0.15f, Math.min(1f, hurtLeft[i]));
                    for (int part = -2; part <= 2; part++) {
                        bar(batch, cx, cy, way - hero.rig.yaw + part * 6f, 74f * dp, 6f * dp, 9f * dp);
                    }
                }
            }
            batch.setColor(Color.WHITE);
        }

        /** Thin frames that get weaker inwards: one image less than a texture for it. */
        private void edges(Batch batch, float width, float height) {
            if (red < 0.03f) {
                return;
            }
            float deep = height * (0.1f + 0.12f * red);
            float step = deep / EDGE_STEPS;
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
