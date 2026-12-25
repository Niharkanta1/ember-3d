package dev.ember3d.demo.fps;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.kit.character.Crouch;
import dev.ember3d.kit.combat.HitParts;
import dev.ember3d.kit.cover.CoverEdge;
import dev.ember3d.kit.cover.CoverEdges;
import dev.ember3d.kit.cover.CoverMover;
import dev.ember3d.kit.cover.CoverMoverSystem;
import dev.ember3d.kit.physics.PhysicsShots;

/** A player who takes cover in the room of {@link Fight} (F3-162). The view of a cover from the south looks to +Z. */
final class CoverPlay implements AutoCloseable {

    final Fight f;
    final CoverEdges edges;
    final CoverMover mover = new CoverMover();
    final HitParts parts = new HitParts();
    final int player;

    CoverPlay(Fight fight) {
        f = fight.begin();
        edges = new CoverEdges(f.world, f.cover, new PhysicsShots(f.physics));
        while (!edges.update(1000f)) {
            f.step();
        }
        player = f.player(0f, 0f);
        f.world.add(player, new Crouch());
        f.world.add(player, mover);
        f.world.add(player, parts);
        f.world.addSystem(new CoverMoverSystem(f.world, edges, f.characters));
        f.step();
    }

    Vector3 at() {
        return f.at(player);
    }

    void seconds(float seconds) {
        for (int i = 0; i < Math.round(seconds / Fight.STEP); i++) {
            f.step();
        }
    }

    /** Stands there, looks that way, takes the cover and waits until it is behind it. */
    CoverMover.State take(float x, float z, float lookX, float lookZ) {
        f.world.get(player, dev.ember3d.ecs.Transform.class).teleport(x, 0f, z);
        seconds(0.1f);
        mover.tryEnter(new Vector3(lookX, 0f, lookZ).nor());
        seconds(1.2f);
        return mover.state();
    }

    /** For messages. */
    @Override
    public String toString() {
        StringBuilder s = new StringBuilder("at " + at() + " of " + f.cover.size() + " places and the edges");
        for (int i = 0; i < edges.size(); i++) {
            CoverEdge e = edges.get(i);
            s.append("\n").append(e.kind).append(' ').append(e.from).append(" - ").append(e.to).append(" out ")
                    .append(e.normal).append(e.openFrom ? " left" : "").append(e.openTo ? " right" : "");
        }
        return s.toString();
    }

    @Override
    public void close() {
        f.close();
    }
}
