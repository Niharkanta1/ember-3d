package dev.ember3d.kit.character;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntMap;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.input.Input;
import dev.ember3d.input.TwinStick;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.kit.common.Team;
import java.util.Objects;

/**
 * Drives {@link CharacterMotor}s from {@link TwinStickControl}s (F3-028) in the {@code INPUT} phase, so the fixed
 * steps of the same frame use this frame's input. Keeps one {@link TwinStick} per controlled entity. With an
 * {@code Intent} (kit.common) on the entity, it writes the intent (move, face, aim, firing, dodge), which the motor
 * and a weapon read; otherwise it writes the motor.
 */
@PublicApi
public final class TwinStickControlSystem extends EntitySystem {

    private static final class Entry {
        final TwinStick stick;
        int frame;

        Entry(TwinStick stick) {
            this.stick = stick;
        }
    }

    private final Input input;
    private final Family teams;
    private final IntMap<Entry> sticks = new IntMap<>();
    private final FloatArray targets = new FloatArray();
    private final Vector2 v = new Vector2();
    private int frame;
    private int seen;

    public TwinStickControlSystem(World world, Input input) {
        super(Phase.INPUT, world.family(Transform.class, CharacterMotor.class, TwinStickControl.class));
        this.input = Objects.requireNonNull(input, "input");
        this.teams = world.family(Transform.class, Team.class);
    }

    @Override
    protected void begin() {
        frame++;
        seen = 0;
    }

    @Override
    protected void process(int entity, float delta) {
        TwinStickControl c = world().get(entity, TwinStickControl.class);
        CharacterMotor m = world().get(entity, CharacterMotor.class);
        Transform t = world().get(entity, Transform.class);
        Entry entry = sticks.get(entity);
        if (entry == null) {
            entry = new Entry(new TwinStick(input, c.moveAxis, c.aimAxis, c.fireAction));
            sticks.put(entity, entry);
        }
        entry.frame = frame;
        seen++;
        TwinStick stick = entry.stick;
        stick.viewYaw = c.viewYaw;
        stick.update(t.position.x, t.position.y + c.aimHeight, t.position.z);
        if (c.snapStrength > 0f && stick.aiming() && stick.aimSource() == TwinStick.AimSource.STICK) {
            int count = gatherTargets(entity);
            stick.snapAim(targets.items, count, c.snapCone, c.snapRange, c.snapStrength);
        }

        stick.aim(v);
        c.aimX = v.x;
        c.aimZ = v.y;
        stick.aimPoint(c.aimPoint);
        c.aiming = stick.aiming();
        c.firing = stick.firing();
        c.aimSource = stick.aimSource();
        boolean faceAim = c.aiming || c.firing;
        boolean dodge = input.justPressed(c.dodgeAction);
        stick.move(v);
        Intent intent = world().get(entity, Intent.class);
        if (intent != null) {   // the motor and a weapon read it (F3-030)
            intent.moveX = v.x;
            intent.moveZ = v.y;
            intent.faceX = faceAim ? c.aimX : 0f;
            intent.faceZ = faceAim ? c.aimZ : 0f;
            intent.aimX = c.aimX;
            intent.aimZ = c.aimZ;
            intent.firing = c.firing;
            intent.dodge |= dodge;
            return;
        }
        m.moveX = v.x;
        m.moveZ = v.y;
        m.faceX = faceAim ? c.aimX : 0f;
        m.faceZ = faceAim ? c.aimZ : 0f;
        if (dodge) {
            m.dodge();
        }
    }

    @Override
    protected void end() {
        if (sticks.size > seen) {   // drop the sticks of entities no longer controlled
            IntMap.Keys keys = sticks.keys();
            while (keys.hasNext) {
                int key = keys.next();
                if (sticks.get(key).frame != frame) {
                    keys.remove();
                }
            }
        }
    }

    /** Positions of living entities of another team, as x, z pairs in {@link #targets}; returns their count. */
    private int gatherTargets(int self) {
        Team own = world().get(self, Team.class);
        int ownTeam = own == null ? 0 : own.id;
        targets.clear();
        IntArray members = teams.entities();
        for (int i = 0, n = members.size; i < n; i++) {
            int e = members.get(i);
            if (e == self || world().get(e, Team.class).id == ownTeam) {
                continue;
            }
            Health h = world().get(e, Health.class);
            if (h != null && h.dead) {
                continue;
            }
            Transform t = world().get(e, Transform.class);
            targets.add(t.position.x, t.position.z);
        }
        return targets.size / 2;
    }
}
