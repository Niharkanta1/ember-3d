package dev.ember3d.kit.ai;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.ecs.World;

/**
 * Draws cover and squads into the debug overlay (F3-130): each place with a line to what hides it, as high as it hides
 * (yellow low, blue high; green when somebody has it, with a line to who does), and over each member of a squad a mark
 * in the colour of its role (white holds, orange suppresses, violet flanks) with a line to where the target was last.
 * Call {@link #draw} each frame; it does nothing while the overlay is hidden.
 */
@PublicApi
public final class CoverDebugView {

    private static final Color LOW = new Color(1f, 0.9f, 0.2f, 1f);
    private static final Color HIGH = new Color(0.3f, 0.6f, 1f, 1f);
    private static final Color TAKEN = new Color(0.3f, 0.9f, 0.3f, 1f);
    private static final Color HOLD = new Color(1f, 1f, 1f, 1f);
    private static final Color SUPPRESS = new Color(1f, 0.55f, 0.1f, 1f);
    private static final Color FLANK = new Color(0.8f, 0.4f, 1f, 1f);
    private static final Color SHARED = new Color(1f, 0.2f, 0.2f, 1f);
    private static final float LINE = 0.45f;
    private static final float ABOVE = 2f;

    private final Vector3 p = new Vector3();
    private final Vector3 to = new Vector3();

    /** @param squads may be null */
    public void draw(DebugOverlay overlay, World world, CoverPoints cover, SquadSystem squads) {
        if (!overlay.isVisible()) {
            return;
        }
        for (int i = 0; i < cover.size(); i++) {
            CoverKind kind = cover.kind(i);
            if (kind == null) {
                continue;
            }
            int user = cover.user(i);
            Color c = user != World.NONE ? TAKEN : kind == CoverKind.LOW ? LOW : HIGH;
            float up = kind == CoverKind.LOW ? 1f : 1.7f;
            cover.place(i, p);
            cover.facing(i, to).scl(LINE);
            overlay.line(p.x, p.y, p.z, p.x, p.y + up, p.z, c);
            overlay.line(p.x, p.y + up, p.z, p.x + to.x, p.y + up, p.z + to.z, c);
            if (user != World.NONE) {
                world.transforms().getWorldPosition(user, to);
                overlay.line(p.x, p.y + up, p.z, to.x, to.y + 1f, to.z, c);
            }
        }
        if (squads != null) {
            squads.draw(overlay, this);
        }
    }

    void member(DebugOverlay overlay, World world, Squad squad, int entity) {
        SquadRole role = world.get(entity, SquadMember.class).role;
        Color c = role == SquadRole.FLANK ? FLANK : role == SquadRole.SUPPRESS ? SUPPRESS : HOLD;
        world.transforms().getWorldPosition(entity, p);
        float y = p.y + ABOVE;
        overlay.line(p.x - 0.2f, y, p.z, p.x + 0.2f, y, p.z, c);
        overlay.line(p.x, y, p.z - 0.2f, p.x, y, p.z + 0.2f, c);
        overlay.line(p.x, y, p.z, p.x, y + 0.4f, p.z, c);
        if (squad.target != World.NONE) {
            overlay.line(p.x, y, p.z, squad.lastSeen.x, squad.lastSeen.y + 0.1f, squad.lastSeen.z, SHARED);
        }
    }
}
