package dev.ember3d.kit.cover;

import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Log;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.World;
import dev.ember3d.input.Input;
import dev.ember3d.kit.character.CharacterControls;
import dev.ember3d.kit.common.Busy;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Reads the player's keys for {@link CoverMover}s in {@code INPUT} (F3-162). A short press takes or leaves cover, a long
 * one runs to the cover that the camera looks at. Add it after the {@code CharacterControlsSystem}.
 */
@PublicApi
public final class CoverControlsSystem extends EntitySystem {

    private static final Log LOG = Log.get("kit.cover");

    private final Input input;
    private final Camera camera;
    private final Vector2 axis = new Vector2();
    private final Vector3 right = new Vector3();
    private final Map<String, Boolean> known = new HashMap<>();

    public CoverControlsSystem(World world, Input input, Camera camera) {
        super(Phase.INPUT, world.family(CoverMover.class));
        this.input = Objects.requireNonNull(input, "input");
        this.camera = Objects.requireNonNull(camera, "camera");
    }

    @Override
    protected void process(int entity, float delta) {
        CoverMover m = world().get(entity, CoverMover.class);
        CharacterControls c = world().get(entity, CharacterControls.class);
        if (c != null && c.locked || world().has(entity, Busy.class)) {
            m.along = 0f;
            m.away = 0f;
            m.held = 0f;
            return;
        }
        m.look.set(camera.direction);
        if (m.moveAxis != null) {
            input.axis2(m.moveAxis, axis);
            along(m);
        }
        if (has(m.vaultAction, false) && input.justPressed(m.vaultAction)) {
            m.asksVault = true;
        }
        if (!has(m.action, true)) {
            return;
        }
        boolean down = input.pressed(m.action);
        if (m.hold) {
            m.asksEnter |= input.justPressed(m.action) && m.state == CoverMover.State.NONE;
            m.asksLeave |= !down && m.covered();
            m.asksRun |= input.justPressed(m.action);
            return;
        }
        if (input.justPressed(m.action)) {
            m.held = 0f;
            m.heldDone = false;
            if (m.state == CoverMover.State.NONE) {
                m.asksEnter = true;
                m.heldDone = false;
            }
        }
        if (down && !m.heldDone) {
            m.held += delta;
            if (m.held >= m.runAfter) {
                m.heldDone = true;
                m.asksRun = true;
            }
        } else if (!down && m.held > 0f) {
            if (!m.heldDone && m.covered() && !m.tookNow) {
                m.asksLeave = true;
            }
            m.held = 0f;
            m.tookNow = false;
        }
    }

    /** The stick as the camera sees it, along the edge and away from it. */
    private void along(CoverMover m) {
        if (m.edge == null) {
            return;
        }
        float fx = camera.direction.x;
        float fz = camera.direction.z;
        float length = Math.max(1e-3f, (float) Math.sqrt(fx * fx + fz * fz));
        fx /= length;
        fz /= length;
        float x = fx * axis.y - fz * axis.x;
        float z = fz * axis.y + fx * axis.x;
        m.edge.along(right);
        m.along = x * right.x + z * right.z;
        m.away = x * m.edge.normal.x + z * m.edge.normal.z;
    }

    private boolean has(String action, boolean needed) {
        if (action == null || action.isEmpty()) {
            return false;
        }
        Boolean is = known.get(action);
        if (is == null) {
            try {
                input.actionInputs(action);
                is = true;
            } catch (IllegalArgumentException e) {
                is = false;
                if (needed) {
                    LOG.error("Nobody can take cover: " + e.getMessage());
                }
            }
            known.put(action, is);
        }
        return is;
    }
}
