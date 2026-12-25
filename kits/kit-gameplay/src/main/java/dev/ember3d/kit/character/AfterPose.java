package dev.ember3d.kit.character;

import dev.ember3d.animation.LimbIk;
import dev.ember3d.animation.Limbs;
import dev.ember3d.animation.PoseOverride;
import dev.ember3d.animation.PoseSource;
import dev.ember3d.ecs.World;

/** Puts what the systems here do after the clips behind what is there already (F3-161). */
final class AfterPose {

    /** One of ours, and what came before it. */
    private record Link(Object owner, PoseSource before, PoseSource own) implements PoseSource {
        @Override
        public boolean pose(int entity, dev.ember3d.animation.Bones bones, float delta) {
            if (before != null) {
                before.pose(entity, bones, delta);
            }
            own.pose(entity, bones, delta);
            return false;
        }
    }

    private AfterPose() {
    }

    /** Does nothing when it is there already; a ragdoll may have taken it away. */
    static void install(World world, int entity, Object owner, PoseSource own, LimbIk one, LimbIk other) {
        PoseOverride o = world.get(entity, PoseOverride.class);
        if (o == null) {
            o = world.add(entity, new PoseOverride());
        }
        if (!has(o.after, owner)) {
            o.after = new Link(owner, o.after, own);
        }
        Limbs limbs = world.get(entity, Limbs.class);
        if (limbs == null) {
            limbs = world.add(entity, new Limbs());
        }
        if (!limbs.all.contains(one, true)) {
            limbs.all.add(one);
            limbs.all.add(other);
        }
    }

    private static boolean has(PoseSource after, Object owner) {
        PoseSource at = after;
        while (at instanceof Link link) {
            if (link.owner == owner) {
                return true;
            }
            at = link.before;
        }
        return false;
    }
}
