package dev.ember3d.proto.heights.combat;

import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Phase;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.character.CharacterControls;
import dev.ember3d.proto.heights.aim.PlayerAim;
import dev.ember3d.proto.heights.component.Shot;
import dev.ember3d.render.Model;
import java.util.Objects;

/** Fires shots along {@link PlayerAim} while the fire action is held, in {@code FIXED}. */
public final class GunSystem extends EntitySystem {

    /** Metres per second. */
    public static final float SHOT_SPEED = 30f;
    /** Seconds between shots. */
    public static final float INTERVAL = 0.15f;
    private static final String SHOT_MODEL = "model.shot";

    private final PlayerAim aim;
    private final ShotListener listener;
    private final Quaternion turn = new Quaternion();
    private float wait;

    public GunSystem(World world, PlayerAim aim, ShotListener listener) {
        super(Phase.FIXED, world.family(Transform.class, CharacterControls.class));
        this.aim = Objects.requireNonNull(aim, "aim");
        this.listener = Objects.requireNonNull(listener, "listener");
    }

    @Override
    protected void process(int player, float delta) {
        wait = Math.max(0f, wait - delta);
        if (!aim.firing || aim.shooter != player || wait > 0f) {
            return;
        }
        wait = INTERVAL;
        fire(world(), aim.origin, aim.direction, player, turn);
        listener.fired(aim.origin);
    }

    /** Makes a shot at {@code origin} flying along {@code direction} (length 1); returns it. */
    static int fire(World world, Vector3 origin, Vector3 direction, int shooter, Quaternion scratch) {
        int shot = world.create();
        Transform t = world.add(shot, new Transform());
        t.position.set(origin);
        t.rotation.set(scratch.setFromCross(Vector3.Z, direction));
        world.add(shot, new Model(SHOT_MODEL));
        Shot s = world.add(shot, new Shot());
        s.velocity.set(direction).scl(SHOT_SPEED);
        s.shooter = shooter;
        return shot;
    }
}
