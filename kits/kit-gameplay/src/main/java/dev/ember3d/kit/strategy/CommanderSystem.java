package dev.ember3d.kit.strategy;

import com.badlogic.gdx.utils.Array;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.World;

/** Lets the {@link Commander}s think, in fixed steps (F3-150), one after another in turn. Add it before the others. */
@PublicApi
public final class CommanderSystem extends EntitySystem {

    private final Array<Commander> commanders = new Array<>();
    private int step;

    public CommanderSystem(World world) {
        super(Phase.FIXED, world.family(StartPlace.class));   // it works on no entities
    }

    public CommanderSystem add(Commander commander) {
        commanders.add(commander);
        return this;
    }

    public Array<Commander> commanders() {
        return commanders;
    }

    @Override
    protected void process(int entity, float delta) {
    }

    @Override
    protected void begin() {
        step++;
        if (commanders.size > 0) {   // each on its own step, so that no step has two of them
            commanders.get(step % commanders.size).step(commanders.size / 60f);
        }
    }
}
