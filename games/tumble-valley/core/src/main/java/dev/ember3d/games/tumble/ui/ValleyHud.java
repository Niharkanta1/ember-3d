package dev.ember3d.games.tumble.ui;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.actions.Actions;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import dev.ember3d.kit.procgen.MapStyle;
import dev.ember3d.kit.procgen.MinimapWidget;
import dev.ember3d.kit.procgen.WorldMap;
import dev.ember3d.ui.HudBar;
import dev.ember3d.ui.Ui;
import java.util.Objects;

/**
 * The HUD of the valley: health, the area's theme, the weapon with its ammo and what is carried (F3-093) at the top
 * left, the Foreman's health at the top middle while
 * it is fought (F3-092), the minimap at the top right (areas, gates and
 * the player, F3-042), the full map over the dimmed game, and in dev mode a line of what the world costs. Texts change
 * only when what they show does, so a frame of playing makes no strings.
 */
public final class ValleyHud {

    /** Cell size of the full map, dp. */
    static final float FULL_MAP_CELL_DP = 28f;
    /** Seconds a notice stays. */
    static final float NOTICE_SECONDS = 3f;
    /** The corner map's side, dp, and the cells it shows across: most of the 4 × 4 sector around the player. */
    static final float CORNER_DP = 140f;
    static final int CORNER_CELLS = 5;

    private final Ui ui;
    private final MinimapWidget minimap;
    private final HudBar health;
    private final Label area;
    private final Label kit;
    private final StringBuilder kitText = new StringBuilder(64);
    private String shownWeapon;
    private int shownAmmo = Integer.MIN_VALUE;
    private int shownScrap = -1;
    private int shownChips = -1;
    private int shownKeys = -1;
    private boolean shownShield;
    private final Label debug;
    private final Table bossPanel;
    private final HudBar bossHealth;
    private final Label notice;
    private float shownBoss = -1f;
    private final Table corner;
    private final Table full;
    private final TextButton closeMap;
    private float shownHealth = -1f;
    private String shownArea = "";

    /** {@code closed} runs when the full map is closed by its button. */
    public ValleyHud(Ui ui, WorldMap map, boolean devMode, Runnable closed) {
        this.ui = Objects.requireNonNull(ui, "ui");
        Objects.requireNonNull(closed, "closed");
        health = new HudBar(ui.skin());
        area = new Label("", ui.skin());
        Table panel = new Table();
        panel.setBackground(ui.skin().getDrawable("panel"));
        panel.add(new Label("Salvager", ui.skin())).left().padRight(ui.dp(8f));
        panel.add(health).width(ui.dp(160f)).height(ui.dp(12f)).row();
        panel.add(area).colspan(2).left().padTop(ui.dp(4f)).row();
        kit = new Label("", ui.skin());
        panel.add(kit).colspan(2).left().padTop(ui.dp(2f));
        panel.pad(ui.dp(6f), ui.dp(10f), ui.dp(6f), ui.dp(10f));
        panel.setTouchable(Touchable.disabled);
        Table top = new Table();
        top.setFillParent(true);
        top.setTouchable(Touchable.disabled);
        top.top().left().pad(ui.dp(10f)).add(panel);
        ui.stage().addActor(top);

        minimap = new MinimapWidget(map, ui.skin(), style(MapStyle.defaults(ui), ui.dp(CORNER_DP)));
        corner = new Table();
        corner.setFillParent(true);
        corner.top().right().pad(ui.dp(10f)).padRight(ui.dp(84f));   // left of the touch pause and map buttons
        corner.setTouchable(Touchable.childrenOnly);
        corner.add(minimap);
        ui.stage().addActor(corner);

        full = new Table();
        full.setFillParent(true);
        full.setBackground(ui.skin().newDrawable("white", 0f, 0f, 0f, 0.55f));
        full.setVisible(false);
        closeMap = new TextButton("Close map", ui.skin());   // on a phone the map covers the Map button
        closeMap.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                if (minimap.isFull()) {
                    toggleMap();
                    closed.run();
                }
            }
        });
        ui.stage().addActor(full);

        bossHealth = new HudBar(ui.skin());
        bossPanel = new Table();
        bossPanel.setBackground(ui.skin().getDrawable("panel"));
        bossPanel.add(new Label("The Foreman", ui.skin())).padRight(ui.dp(10f));
        bossPanel.add(bossHealth).width(ui.dp(260f)).height(ui.dp(14f));
        bossPanel.pad(ui.dp(6f), ui.dp(12f), ui.dp(6f), ui.dp(12f));
        bossPanel.setVisible(false);
        notice = new Label("", ui.skin(), "title");
        notice.setVisible(false);
        Table middle = new Table();
        middle.setFillParent(true);
        middle.setTouchable(Touchable.disabled);
        middle.top().pad(ui.dp(10f));
        middle.add(bossPanel).row();
        middle.add(notice).padTop(ui.dp(60f));
        ui.stage().addActor(middle);

        debug = new Label("", ui.skin());
        debug.setVisible(devMode);
        Table bottom = new Table();
        bottom.setFillParent(true);
        bottom.setTouchable(Touchable.disabled);
        bottom.bottom().left().pad(ui.dp(8f)).add(debug);
        ui.stage().addActor(bottom);
    }

    /** The kit's colours and zoom with a larger corner map for one sector. */
    static MapStyle style(MapStyle d, float cornerSize) {
        return new MapStyle(cornerSize, CORNER_CELLS, d.fullCellSize(), d.minCellSize(), d.maxCellSize(), d.line(),
                d.background(), d.room(), d.cleared(), d.outline(), d.door(), d.locked(), d.exit(), d.player(),
                d.safe(), d.boss(), d.treasure(), d.special(), d.key());
    }

    /** Opens or closes the full map; true when it is open now. */
    public boolean toggleMap() {
        boolean open = !minimap.isFull();
        minimap.remove();
        minimap.setFull(open);
        if (open) {
            minimap.setZoom(ui.dp(FULL_MAP_CELL_DP));
            full.add(minimap).prefSize(0f).grow().pad(ui.dp(24f)).padBottom(ui.dp(8f)).row();
            full.add(closeMap).width(ui.dp(160f)).height(ui.dp(48f)).padBottom(ui.dp(16f));
        } else {
            full.clearChildren();
            corner.add(minimap);
        }
        full.setVisible(open);
        return open;
    }

    public boolean mapOpen() {
        return minimap.isFull();
    }

    /** The player on the map, facing {@code yawDegrees}; every frame. */
    public void player(float x, float z, float yawDegrees) {
        minimap.setPlayer(x, z, yawDegrees);
    }

    /** Health as a part of the most, 0 to 1. */
    public void health(float share) {
        if (share != shownHealth) {
            shownHealth = share;
            health.setValue(share);
        }
    }

    /** The line under the health: the area's theme, set when the player comes into another area. */
    public void area(String text) {
        if (!text.equals(shownArea)) {
            shownArea = text;
            area.setText(text);
        }
    }

    /**
     * The line of what is carried: the held weapon and its ammo (-1 for none needed), scrap, upgrade chips, gate keys
     * and whether a shield is on. Every frame; the text changes only with a value.
     */
    public void kit(String weapon, int ammo, int scrap, int chips, int keys, boolean shielded) {
        if (weapon.equals(shownWeapon) && ammo == shownAmmo && scrap == shownScrap && chips == shownChips
                && keys == shownKeys && shielded == shownShield) {
            return;
        }
        shownWeapon = weapon;
        shownAmmo = ammo;
        shownScrap = scrap;
        shownChips = chips;
        shownKeys = keys;
        shownShield = shielded;
        kitText.setLength(0);
        kitText.append(weapon);
        if (ammo >= 0) {
            kitText.append(' ').append(ammo);
        }
        kitText.append("   Scrap ").append(scrap);
        if (chips > 0) {
            kitText.append("   Chips ").append(chips);
        }
        if (keys > 0) {
            kitText.append("   Gate key");
        }
        if (shielded) {
            kitText.append("   Shield");
        }
        kit.setText(kitText);
    }

    /** The line of what is carried, as shown (tests). */
    public CharSequence kitText() {
        return kit.getText();
    }

    /** The Foreman's bar at the top while it is fought; its health as a share, 0 to 1. */
    public void boss(boolean fighting, float share) {
        if (bossPanel.isVisible() != fighting) {
            bossPanel.setVisible(fighting);
        }
        if (fighting && share != shownBoss) {
            shownBoss = share;
            bossHealth.setValue(share);
        }
    }

    /** A line in the middle of the screen for a few seconds. */
    public void notice(String text) {
        notice.setText(text);
        notice.clearActions();
        notice.getColor().a = 0f;
        notice.setVisible(true);
        notice.addAction(Actions.sequence(Actions.fadeIn(0.3f), Actions.delay(NOTICE_SECONDS), Actions.fadeOut(0.6f),
                Actions.visible(false)));
    }

    /** The dev line; shown in dev mode only. */
    public void debug(CharSequence text) {
        if (debug.isVisible()) {
            debug.setText(text);
        }
    }
}
