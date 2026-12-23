package dev.ember3d.kit.strategy;

import com.badlogic.gdx.utils.Array;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;

/** Keeps the {@link FogOfWar} of each team up to date, in fixed steps (F3-147). Add it before the fighting. */
@PublicApi
public final class FogSystem extends EntitySystem {

    private final Array<FogOfWar> fogs = new Array<>();
    private float delta;

    public FogSystem(World world) {
        super(Phase.FIXED, world.family(Sight.class, Transform.class));
    }

    public FogSystem add(FogOfWar fog) {
        fogs.add(fog);
        return this;
    }

    /** The fog of a team; null if it has none and sees everything. */
    public FogOfWar of(int team) {
        for (int i = 0; i < fogs.size; i++) {
            if (fogs.get(i).team() == team) {
                return fogs.get(i);
            }
        }
        return null;
    }

    @Override
    protected void process(int entity, float seconds) {
        delta = seconds;
        for (int i = 0; i < fogs.size; i++) {
            fogs.get(i).lookInTurn(entity);
        }
    }

    @Override
    protected void end() {
        for (int i = 0; i < fogs.size; i++) {
            fogs.get(i).step(delta);
        }
    }
}
