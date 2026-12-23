package dev.ember3d.kit.vehicle;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.World;
import dev.ember3d.input.Input;
import dev.ember3d.kit.common.Busy;
import java.util.Objects;

/** Turns input into the {@link VehicleControl} of cars with a {@link PlayerDriver} (F3-138), once a frame. */
@PublicApi
public final class PlayerDriverSystem extends EntitySystem {

    private final Input input;
    private final Vector2 axis = new Vector2();

    public PlayerDriverSystem(World world, Input input) {
        super(Phase.INPUT, world.family(PlayerDriver.class, VehicleControl.class));
        this.input = Objects.requireNonNull(input, "input");
    }

    @Override
    protected void process(int entity, float delta) {
        PlayerDriver d = world().get(entity, PlayerDriver.class);
        VehicleControl c = world().get(entity, VehicleControl.class);
        if (world().has(entity, Busy.class)) {
            c.clear();
            return;
        }
        input.axis2(d.steerAxis, axis);
        float wish = Math.signum(axis.x) * (float) Math.pow(Math.min(1f, Math.abs(axis.x)), d.curve);
        boolean back = Math.abs(wish) < Math.abs(c.steer) || wish * c.steer < 0f;
        float most = (back ? d.returnRate : d.steerRate) * delta;
        c.steer += MathUtils.clamp(wish - c.steer, -most, most);
        c.brake = pressed(d.brake) ? 1f : d.pedalsOnAxis ? Math.max(0f, -axis.y) : 0f;
        c.throttle = pressed(d.gas) ? 1f : d.pedalsOnAxis ? Math.max(0f, axis.y) : 0f;
        if (d.autoGas && c.brake == 0f) {
            c.throttle = 1f;
        }
        c.handBrake = pressed(d.handBrake);
    }

    private boolean pressed(String action) {
        return action != null && input.hasAction(action) && input.pressed(action);
    }
}
