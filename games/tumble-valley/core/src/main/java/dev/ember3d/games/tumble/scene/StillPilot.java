package dev.ember3d.games.tumble.scene;

import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.games.tumble.world.ValleyWorld;
import dev.ember3d.kit.procgen.SectorLayout;
import dev.ember3d.render.Model;
import java.util.Locale;

/**
 * F3-094's standing still: visits each forest area to count its trees, goes to the one with the most, and stands the
 * salvager just behind the tree nearest its middle as the camera sees it, so the see-through window is open over the
 * densest cover, for {@link #STAND_SECONDS} (or the run's minutes). Only the standing counts.
 */
final class StillPilot implements RunPilot {

    /** The forest's theme. */
    static final String FOREST = "forest";
    /** Tree models are named so (F3-080's cover). */
    private static final String TREE = "model.tree-";
    private static final float REACH_SECONDS = 3f;
    private static final float STAND_SECONDS = 30f;
    /** Trees counted within this of an area's middle, metres. */
    private static final float COUNT_RADIUS = 24f;
    /** How far behind the tree the salvager stands, metres. */
    private static final float BEHIND = 1.6f;

    private final World world;
    private final ValleyWorld valley;
    private final Camera camera;
    private final int player;
    private final float standSeconds;
    private final IntArray forests = new IntArray();
    private final Vector3 at = new Vector3();
    private final Vector3 tree = new Vector3();
    private final Vector3 stand = new Vector3();
    private int visiting;
    private int best = -1;
    private int bestTrees = -1;
    private boolean standing;
    private boolean placed;
    private float clock;
    private boolean done;

    StillPilot(World world, ValleyWorld valley, Camera camera, int player, float minutes) {
        this.world = world;
        this.valley = valley;
        this.camera = camera;
        this.player = player;
        standSeconds = minutes > 0f ? minutes * 60f : STAND_SECONDS;
        SectorLayout layout = valley.layout();
        for (int r = 0; r < layout.roomCount(); r++) {
            if (r != layout.safeRoom() && valley.rule().plan(layout, r).theme().id().equals(FOREST)) {
                forests.add(r);
            }
        }
        if (forests.isEmpty()) {
            forests.add(layout.safeRoom());
        }
        RunMoves.hub(valley, forests.get(0), at);
    }

    @Override
    public boolean update(float delta) {
        if (done) {
            return false;
        }
        RunMoves.invulnerable(world, player);
        clock += delta;
        if (!standing) {
            RunMoves.hold(world, player, at);
            if (clock < REACH_SECONDS || Float.isNaN(valley.ground().heightAt(at.x, at.z))) {
                return false;
            }
            int trees = countTrees(at, null);
            if (trees > bestTrees) {
                bestTrees = trees;
                best = forests.get(visiting);
            }
            visiting++;
            clock = 0f;
            if (visiting < forests.size) {
                RunMoves.hub(valley, forests.get(visiting), at);
            } else {
                standing = true;
                RunMoves.hub(valley, best, at);
            }
            return false;
        }
        if (!placed) {
            RunMoves.hold(world, player, at);
            if (clock < REACH_SECONDS || Float.isNaN(valley.ground().heightAt(at.x, at.z))) {
                return false;
            }
            countTrees(at, tree);
            float dx = tree.x - camera.position.x;
            float dz = tree.z - camera.position.z;
            float d = (float) Math.sqrt(dx * dx + dz * dz);
            stand.set(tree.x + dx / Math.max(d, 1e-3f) * BEHIND, 0f, tree.z + dz / Math.max(d, 1e-3f) * BEHIND);
            float y = valley.ground().heightAt(stand.x, stand.z);
            stand.y = (Float.isNaN(y) ? at.y : y) + 0.1f;
            placed = true;
            clock = 0f;
            return false;
        }
        RunMoves.hold(world, player, stand);
        if (clock >= standSeconds) {
            done = true;
            RunMoves.LOG.info(outcome());
            return true;
        }
        return false;
    }

    /** Trees near a point; the nearest one's position goes into {@code nearest} when given. */
    private int countTrees(Vector3 near, Vector3 nearest) {
        IntArray all = world.family(Model.class, Transform.class).entities();
        int n = 0;
        float bestD = Float.MAX_VALUE;
        for (int i = 0; i < all.size; i++) {
            int e = all.get(i);
            Model m = world.get(e, Model.class);
            if (m.asset == null || !m.asset.startsWith(TREE)) {
                continue;
            }
            Vector3 p = world.transforms().getWorldPosition(e, stand);
            float d = p.dst2(near.x, p.y, near.z);
            if (d < COUNT_RADIUS * COUNT_RADIUS) {
                n++;
                if (nearest != null && d < bestD) {
                    bestD = d;
                    nearest.set(p);
                }
            }
        }
        if (nearest != null && n == 0) {
            nearest.set(near);
        }
        return n;
    }

    @Override
    public boolean measuring() {
        return placed && !done;
    }

    @Override
    public String outcome() {
        return String.format(Locale.ROOT, "stood %.0f s behind a tree in area %d, the forest area with most trees (%d "
                + "within %.0f m) of %d", standing ? clock : 0f, best, bestTrees, COUNT_RADIUS, forests.size);
    }
}
