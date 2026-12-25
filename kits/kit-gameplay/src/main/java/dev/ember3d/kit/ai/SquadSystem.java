package dev.ember3d.kit.ai;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntMap;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Health;

/**
 * Looks after {@link Squad}s and the rays of {@link CoverPoints} (F3-130). Add it after the
 * {@link PerceptionSystem} and before the {@link BrainSystem}.
 */
@PublicApi
public final class SquadSystem extends EntitySystem {

    /** Seconds after which the roles are given out again. */
    private static final float ROLES = 4f;

    private final CoverPoints cover;
    private final IntMap<Squad> squads = new IntMap<>();
    private final IntMap.Values<Squad> all = new IntMap.Values<>(squads);
    private final Vector3 at = new Vector3();

    /** @param cover may be null, for squads without cover */
    public SquadSystem(World world, CoverPoints cover) {
        super(Phase.FIXED, world.family(SquadMember.class));
        this.cover = cover;
    }

    /** The squad of a number; made at the first call, so that its limits can be set before it has members. */
    public Squad squad(int number) {
        Squad s = squads.get(number);
        if (s == null) {
            s = new Squad();
            squads.put(number, s);
        }
        return s;
    }

    /** The squad an entity belongs to, or null. */
    public Squad of(int entity) {
        SquadMember m = world().get(entity, SquadMember.class);
        return m == null ? null : squad(m.squad);
    }

    @Override
    protected void begin() {
        if (cover != null) {
            cover.step();
        }
        all.reset();
        while (all.hasNext()) {
            all.next().members.clear();
        }
    }

    @Override
    protected void process(int entity, float delta) {
        Health h = world().get(entity, Health.class);
        if (h != null && h.dead) {
            return;
        }
        Squad s = of(entity);
        if (s.members.size == 0) {
            s.sinceSeen += delta;
            s.sinceThrow += delta;
            s.known += delta;
            s.roles -= delta;
        }
        s.members.add(entity);
        Senses senses = world().get(entity, Senses.class);
        if (senses != null && senses.seeing && senses.target != World.NONE && world().isAlive(senses.target)) {
            if (senses.target != s.target || s.sinceSeen > senses.memorySeconds) {
                s.known = 0f;
            }
            s.target = senses.target;
            s.sinceSeen = 0f;
            world().transforms().getWorldPosition(s.target, s.lastSeen);
        }
    }

    @Override
    protected void end() {
        all.reset();
        while (all.hasNext()) {
            Squad s = all.next();
            s.step();
            tell(s);
            if (s.roles <= 0f) {
                s.roles = ROLES;
                roles(s);
            }
        }
    }

    void draw(DebugOverlay overlay, CoverDebugView view) {
        all.reset();
        while (all.hasNext()) {
            Squad s = all.next();
            for (int i = 0; i < s.members.size; i++) {
                if (world().isAlive(s.members.get(i))) {
                    view.member(overlay, world(), s, s.members.get(i));
                }
            }
        }
    }

    /** What one saw, the others remember too. */
    private void tell(Squad s) {
        if (s.target == World.NONE) {
            return;
        }
        Health h = world().isAlive(s.target) ? world().get(s.target, Health.class) : null;
        if (!world().isAlive(s.target) || h != null && h.dead) {
            s.target = World.NONE;
            s.sinceSeen = Float.MAX_VALUE;
            return;
        }
        if (s.known < s.tellSeconds) {
            return;
        }
        for (int i = 0; i < s.members.size; i++) {
            Senses senses = world().get(s.members.get(i), Senses.class);
            if (senses != null && !senses.seeing && s.sinceSeen <= senses.memorySeconds
                    && (senses.target != s.target || senses.sinceSeen > s.sinceSeen)) {
                senses.target = s.target;
                senses.sinceSeen = s.sinceSeen;
                senses.lastX = s.lastSeen.x;
                senses.lastZ = s.lastSeen.z;
                senses.aware = true;
            }
        }
    }

    /** From three on, the one farthest from the target flanks; the nearest keeps it busy. */
    private void roles(Squad s) {
        int far = -1;
        int near = -1;
        float farthest = -1f;
        float nearest = Float.MAX_VALUE;
        for (int i = 0; i < s.members.size; i++) {
            float away = world().transforms().getWorldPosition(s.members.get(i), at).dst2(s.lastSeen);
            if (away > farthest) {
                farthest = away;
                far = i;
            }
            if (away < nearest) {
                nearest = away;
                near = i;
            }
        }
        for (int i = 0; i < s.members.size; i++) {
            world().get(s.members.get(i), SquadMember.class).role = s.members.size >= 3 && i == far ? SquadRole.FLANK
                    : i == near ? SquadRole.SUPPRESS : SquadRole.HOLD;
        }
    }
}
