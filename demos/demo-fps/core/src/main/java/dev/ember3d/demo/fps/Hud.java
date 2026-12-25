package dev.ember3d.demo.fps;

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
import dev.ember3d.demo.shooter.Gun;
import dev.ember3d.demo.shooter.LevelPlay;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.combat.HitscanHit;
import dev.ember3d.kit.common.Damaged;
import dev.ember3d.kit.common.Health;
import dev.ember3d.ui.HudBar;
import dev.ember3d.ui.Ui;

/** The cross, marks for hits and for where damage comes from, health, rounds and what the player is told. */
final class Hud {

    private static final Color CROSS = new Color(1f, 1f, 1f, 0.9f);
    private static final Color HIT = new Color(1f, 1f, 1f, 1f);
    private static final Color HEAD = new Color(1f, 0.35f, 0.25f, 1f);
    private static final Color HURT = new Color(1f, 0.2f, 0.15f, 1f);
    private static final float HIT_SECONDS = 0.22f;
    private static final float HURT_SECONDS = 1.3f;
    private static final int HURTS = 4;

    private final LevelPlay play;
    private final Eyes eyes;
    private final Ui ui;
    private final HudBar health;
    private final Label rounds;
    private final Label told;
    private final StringBuilder text = new StringBuilder();
    private int loaded = -1;
    private int reserve;
    private int gun = -1;
    private boolean loading;
    private String lastTold = "";
    private float toldLeft;
    private float hitLeft;
    private boolean head;
    private final Vector3[] from = new Vector3[HURTS];
    private final float[] hurtLeft = new float[HURTS];
    private int nextHurt;

    Hud(Ui ui, World world, EventBus events, LevelPlay play, Eyes eyes) {
        this.ui = ui;
        this.play = play;
        this.eyes = eyes;
        for (int i = 0; i < HURTS; i++) {
            from[i] = new Vector3();
        }
        Table all = new Table();
        all.setFillParent(true);
        all.setTouchable(Touchable.disabled);
        all.pad(ui.dp(16f));
        told = new Label("Building ...", ui.skin());
        health = new HudBar(ui.skin());
        rounds = new Label("", ui.skin());
        all.add(told).colspan(2).expand().top().row();
        all.add(health).width(ui.dp(170f)).height(ui.dp(14f)).expandX().left().bottom();
        all.add(rounds).right().bottom().padRight(ui.dp(play(ui) ? 230f : 0f));
        ui.stage().addActor(all);
        ui.stage().addActor(new Marks(((TextureRegionDrawable) ui.skin().getDrawable("white")).getRegion()));
        events.on(HitscanHit.class, h -> {
            if (h.shooter() == play.player && h.damage() > 0) {
                hitLeft = HIT_SECONDS;
                head = "head".equals(h.part());
                String name = world.isAlive(h.target()) ? world.name(h.target()) : null;
                if (name != null && name.startsWith("target-")) {   // the range tells what a shot did
                    say(h.damage() + "  " + h.part() + ", " + Math.round(Vector3.dst(h.fromX(), h.fromY(), h.fromZ(),
                            h.toX(), h.toY(), h.toZ())) + " m", 1.5f);
                }
            }
        });
        events.on(Damaged.class, d -> {
            if (d.target() == play.player && d.source() != play.player && world.isAlive(d.source())) {
                from[nextHurt].set(play.at(d.source()));
                hurtLeft[nextHurt] = HURT_SECONDS;
                nextHurt = (nextHurt + 1) % HURTS;
            }
        });
    }

    /** Whether there are buttons for fingers at the right. */
    private static boolean play(Ui ui) {
        return ui.input().touchControlsActive();
    }

    void say(String what, float seconds) {
        told.setText(what);
        toldLeft = seconds;
    }

    void update(float delta) {
        hitLeft -= delta;
        for (int i = 0; i < HURTS; i++) {
            hurtLeft[i] -= delta;
        }
        Health h = play.world.get(play.player, Health.class);
        health.setValue(Math.max(0f, h.current / (float) h.max));
        Gun g = play.guns[play.gun];
        boolean loads = g.ammo.reloadLeft > 0f;
        if (g.ammo.loaded != loaded || g.ammo.reserve != reserve || play.gun != gun || loads != loading) {
            loaded = g.ammo.loaded;
            reserve = g.ammo.reserve;
            gun = play.gun;
            loading = loads;
            text.setLength(0);
            text.append(g.name).append("  ");
            if (loading) {
                text.append("loading");
            } else {
                text.append(loaded).append(" / ");
            }
            if (!loading && reserve < 0) {
                text.append("-");
            } else if (!loading) {
                text.append(reserve);
            }
            rounds.setText(text);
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

    /** Drawn over everything, in the middle of the screen. */
    private final class Marks extends Actor {

        private final TextureRegion white;

        Marks(TextureRegion white) {
            this.white = white;
            setTouchable(Touchable.disabled);
        }

        @Override
        public void draw(Batch batch, float parentAlpha) {
            float cx = getStage().getWidth() / 2f;
            float cy = getStage().getHeight() / 2f;
            float dp = ui.dp(1f);
            if (eyes.camera.zoom < 0.5f && !play.lost) {
                batch.setColor(CROSS);
                float gap = 4f * dp + eyes.spread() / eyes.camera.fieldOfView * getStage().getHeight();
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
            Vector3 here = play.at(play.player);
            for (int i = 0; i < HURTS; i++) {
                if (hurtLeft[i] > 0f) {
                    float way = MathUtils.atan2(from[i].x - here.x, from[i].z - here.z) * MathUtils.radiansToDegrees;
                    batch.setColor(HURT.r, HURT.g, HURT.b, Math.min(1f, hurtLeft[i]));
                    float turn = way - eyes.camera.yaw;   // to the left is more
                    for (int part = -2; part <= 2; part++) {
                        bar(batch, cx, cy, turn + part * 6f, 74f * dp, 6f * dp, 9f * dp);
                    }
                }
            }
            batch.setColor(Color.WHITE);
        }

        /** A bar that begins so far from the middle, up at 0 degrees and to the left at 90. */
        private void bar(Batch batch, float cx, float cy, float degrees, float gap, float length, float thick) {
            batch.draw(white, cx - thick / 2f, cy + gap, thick / 2f, -gap, thick, length, 1f, 1f, degrees);
        }
    }
}
