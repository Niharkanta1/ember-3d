package dev.ember3d.kit.procgen;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.badlogic.gdx.scenes.scene2d.utils.ActorGestureListener;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import dev.ember3d.core.PublicApi;
import dev.ember3d.scene3d.RoomGrid;

/**
 * A map of the rooms the player visited (F3-042), drawn from a {@link WorldMap} with the skin's {@code white}
 * drawable. Corner mode: a small square centred on the player. Full mode ({@link #setFull}): fills its layout cell; drag
 * pans, pinch or the mouse wheel zooms. World +Z is up. Allocates nothing per frame.
 */
@PublicApi
public final class MinimapWidget extends Widget {

    private final WorldMap map;
    private final Drawable white;
    private final MapStyle style;
    private final Painter painter = new Painter();

    private float playerX;
    private float playerZ;
    private float playerYaw;
    private boolean full;
    private float zoom;
    private float panX;
    private float panY;
    private float zoomStart;
    private boolean listening;

    // per draw
    private Batch batch;
    private float alpha;
    private float cell;   // pixels per cell
    private float originX;
    private float originY;

    public MinimapWidget(WorldMap map, Skin skin, MapStyle style) {
        this(map, skin.getDrawable("white"), style);
    }

    /** With the drawable to tint (tests). */
    MinimapWidget(WorldMap map, Drawable white, MapStyle style) {
        this.map = map;
        this.white = white;
        this.style = style;
        this.zoom = style.fullCellSize();
        setTouchable(Touchable.disabled);
    }

    /** Adds the touch listeners once on a stage (a gesture detector needs a running application). */
    @Override
    protected void setStage(Stage stage) {
        super.setStage(stage);
        if (stage != null && !listening) {
            listening = true;
            listen();
        }
    }

    private void listen() {
        addListener(new ActorGestureListener() {
            @Override
            public void touchDown(InputEvent event, float x, float y, int pointer, int button) {
                zoomStart = zoom;
            }

            @Override
            public void pan(InputEvent event, float x, float y, float deltaX, float deltaY) {
                MinimapWidget.this.pan(deltaX, deltaY);
            }

            @Override
            public void zoom(InputEvent event, float initialDistance, float distance) {
                if (initialDistance > 0f) {
                    setZoom(zoomStart * distance / initialDistance);
                }
            }
        });
        addListener(new InputListener() {
            @Override
            public boolean scrolled(InputEvent event, float x, float y, float amountX, float amountY) {
                setZoom(zoom * (amountY > 0 ? 0.9f : 1.1f));
                return true;
            }
        });
    }

    /** The player's world position and facing (degrees about +Y, 0 = +Z), once a frame. */
    public void setPlayer(float x, float z, float yawDegrees) {
        playerX = x;
        playerZ = z;
        playerYaw = yawDegrees;
    }

    /** Switches between the corner map and the full map; opening the full map centres it on the player. */
    public void setFull(boolean full) {
        if (this.full == full) {
            return;
        }
        this.full = full;
        panX = 0f;
        panY = 0f;
        zoom = style.fullCellSize();
        setTouchable(full ? Touchable.enabled : Touchable.disabled);
        invalidateHierarchy();
    }

    public boolean isFull() {
        return full;
    }

    /** The full map's size of a cell in UI units, clamped to the style's range. */
    public void setZoom(float cellSize) {
        zoom = MathUtils.clamp(cellSize, style.minCellSize(), style.maxCellSize());
    }

    public float zoom() {
        return zoom;
    }

    /** Moves the full map's view by UI units (the corner map always follows the player). */
    public void pan(float dx, float dy) {
        if (full) {
            panX += dx;
            panY += dy;
        }
    }

    /** World (x, z) to widget-local UI units. */
    public Vector2 toLocal(float x, float z, Vector2 out) {
        project();
        return out.set(originX + x / map.cellSize() * cell, originY + z / map.cellSize() * cell);
    }

    @Override
    public float getPrefWidth() {
        return full ? 0f : style.cornerSize();
    }

    @Override
    public float getPrefHeight() {
        return full ? 0f : style.cornerSize();
    }

    /** Sets {@link #cell} and the local position of world (0, 0). */
    private void project() {
        cell = full ? zoom : style.cornerSize() / style.cornerCells();
        float metres = map.cellSize();
        originX = getWidth() / 2f + (full ? panX : 0f) - playerX / metres * cell;
        originY = getHeight() / 2f + (full ? panY : 0f) - playerZ / metres * cell;
    }

    @Override
    public void draw(Batch batch, float parentAlpha) {
        validate();
        this.batch = batch;
        this.alpha = parentAlpha;
        Color old = batch.getColor();
        float r = old.r;
        float g = old.g;
        float b = old.b;
        float a = old.a;
        batch.flush();   // what was drawn before the map must not be clipped to it
        boolean clipped = clipBegin();
        try {
            project();
            fill(style.background(), getX(), getY(), getWidth(), getHeight());
            float metres = map.cellSize();
            // the window of world cells inside the widget
            int minX = (int) Math.floor(-originX / cell + 0.5f) - 1;
            int maxX = (int) Math.ceil((getWidth() - originX) / cell - 0.5f) + 1;
            int minZ = (int) Math.floor(-originY / cell + 0.5f) - 1;
            int maxZ = (int) Math.ceil((getHeight() - originY) / cell - 0.5f) + 1;
            map.visit(minX, minZ, maxX, maxZ, painter);
            // the player: a dot and a tick towards its facing
            float px = originX + playerX / metres * cell;
            float py = originY + playerZ / metres * cell;
            float dot = Math.max(3f * style.line(), cell * 0.22f);
            fill(style.player(), getX() + px - dot / 2f, getY() + py - dot / 2f, dot, dot);
            float tick = dot * 0.6f;
            float fx = MathUtils.sinDeg(playerYaw) * dot;
            float fy = MathUtils.cosDeg(playerYaw) * dot;
            fill(style.player(), getX() + px + fx - tick / 2f, getY() + py + fy - tick / 2f, tick, tick);
        } finally {
            if (clipped) {
                batch.flush();
                clipEnd();
            }
            batch.setColor(r, g, b, a);
            this.batch = null;
        }
    }

    private void fill(Color c, float x, float y, float w, float h) {
        batch.setColor(c.r, c.g, c.b, c.a * alpha);
        white.draw(batch, x, y, w, h);
    }

    private void frame(Color c, float x, float y, float w, float h) {
        float t = style.line();
        fill(c, x, y, w, t);
        fill(c, x, y + h - t, w, t);
        fill(c, x, y, t, h);
        fill(c, x + w - t, y, t, h);
    }

    /** Draws what the map visits; one instance, so drawing allocates nothing. */
    private final class Painter implements WorldMap.Visitor {

        @Override
        public void room(SectorLayout layout, int room, WorldMap.Shown shown, boolean cleared, WorldMap.Mark mark) {
            SectorLayout.Room r = layout.room(room);
            int x0 = Integer.MAX_VALUE;
            int z0 = Integer.MAX_VALUE;
            int x1 = Integer.MIN_VALUE;
            int z1 = Integer.MIN_VALUE;
            for (int c = 0; c < 4; c++) {
                int i = (c & 1) == 0 ? 0 : r.module().width() - 1;
                int j = (c & 2) == 0 ? 0 : r.module().depth() - 1;
                int x = layout.worldCellX(r) + RoomGrid.turnX(i, j, r.turns());
                int z = layout.worldCellZ(r) + RoomGrid.turnZ(i, j, r.turns());
                x0 = Math.min(x0, x);
                z0 = Math.min(z0, z);
                x1 = Math.max(x1, x);
                z1 = Math.max(z1, z);
            }
            float gap = style.line();
            float x = getX() + originX + (x0 - 0.5f) * cell + gap;
            float y = getY() + originY + (z0 - 0.5f) * cell + gap;
            float w = (x1 - x0 + 1) * cell - 2f * gap;
            float h = (z1 - z0 + 1) * cell - 2f * gap;
            if (shown == WorldMap.Shown.OUTLINE) {
                frame(style.outline(), x, y, w, h);
                return;
            }
            fill(cleared ? style.cleared() : style.room(), x, y, w, h);
            Color markColour = switch (mark) {
                case SAFE -> style.safe();
                case BOSS -> style.boss();
                case TREASURE -> style.treasure();
                case SPECIAL -> style.special();
                default -> null;
            };
            if (markColour != null) {
                float s = Math.min(w, h) * 0.35f;
                fill(markColour, x + (w - s) / 2f, y + (h - s) / 2f, s, s);
            }
        }

        @Override
        public void door(SectorLayout layout, int room, int socket, int worldCellX, int worldCellZ, int side,
                WorldMap.DoorKind door) {
            float cx = getX() + originX + (worldCellX + RoomGrid.stepX(side) * 0.5f) * cell;
            float cy = getY() + originY + (worldCellZ + RoomGrid.stepZ(side) * 0.5f) * cell;
            float along = cell * 0.4f;
            float across = Math.max(2f * style.line(), cell * 0.12f);
            float w = (side & 1) == 0 ? along : across;
            float h = (side & 1) == 0 ? across : along;
            Color c = switch (door) {
                case LOCKED -> style.locked();
                case EXIT -> style.exit();
                case OPEN -> style.background();
                default -> style.door();
            };
            fill(c, cx - w / 2f, cy - h / 2f, w, h);
        }

        @Override
        public void key(SectorLayout layout, int room) {
            SectorLayout.Room r = layout.room(room);
            float s = Math.max(3f * style.line(), cell * 0.2f);
            float cx = getX() + originX + layout.worldCellX(r) * cell + cell * 0.25f;
            float cy = getY() + originY + layout.worldCellZ(r) * cell + cell * 0.25f;
            fill(style.key(), cx - s / 2f, cy - s / 2f, s, s);
        }
    }
}
