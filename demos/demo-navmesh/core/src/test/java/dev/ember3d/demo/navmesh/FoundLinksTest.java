package dev.ember3d.demo.navmesh;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import dev.ember3d.collision.Collision;
import dev.ember3d.collision.CollisionSystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.ai.WayKind;
import dev.ember3d.kit.ai.Walker;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.character.CharacterControllerSystem;
import dev.ember3d.kit.character.Jump;
import dev.ember3d.kit.nav.GroundNavSource;
import dev.ember3d.kit.nav.NavKitBridge;
import dev.ember3d.kit.nav.NavMeshBackend;
import dev.ember3d.kit.procgen.AreaGround;
import dev.ember3d.nav.CrowdAgent;
import dev.ember3d.nav.NavCornerKind;
import dev.ember3d.nav.NavFilter;
import dev.ember3d.nav.NavInput;
import dev.ember3d.nav.NavLinkRules;
import dev.ember3d.nav.NavMesh;
import dev.ember3d.nav.NavMeshBuilder;
import dev.ember3d.nav.NavMeshPath;
import dev.ember3d.nav.NavMeshSettings;
import dev.ember3d.nav.NavQuery;
import dev.ember3d.nav.NavTileData;
import dev.ember3d.scene3d.LevelNode;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.recast4j.detour.MeshTile;
import org.recast4j.detour.OffMeshConnection;

/** The links a builder finds in the Tower and on generated ground (F3-179, criteria 1 and 2). */
class FoundLinksTest {

    private static final int AREAS = 100;
    private static final float SECONDS = 6f;

    private record Link(Vector3 from, Vector3 to, boolean jump) {
        @Override
        public String toString() {
            return (jump ? "jump " : "drop ") + from + " to " + to;
        }
    }

    /** Every found link that joins the mesh at both ends; a jump twice, once each way. */
    private static List<Link> links(NavMesh mesh) throws Exception {
        Method detour = NavMesh.class.getDeclaredMethod("detour");
        detour.setAccessible(true);
        Object inner = detour.invoke(mesh);
        Method of = inner.getClass().getDeclaredMethod("mesh");
        of.setAccessible(true);
        org.recast4j.detour.NavMesh its = (org.recast4j.detour.NavMesh) of.invoke(inner);
        List<Link> out = new ArrayList<>();
        for (int i = 0; i < its.getMaxTiles(); i++) {
            MeshTile tile = its.getTile(i);
            for (int k = 0; tile.data != null && k < tile.data.header.offMeshConCount; k++) {
                OffMeshConnection link = tile.data.offMeshCons[k];
                int ends = 0;
                for (int l = tile.polyLinks[tile.data.polys[link.poly].index];
                        l != org.recast4j.detour.NavMesh.DT_NULL_LINK; l = tile.links.get(l).next) {
                    ends |= 1 << tile.links.get(l).edge;
                }
                if (link.userId != NavLinkRules.FOUND || ends != 3) {
                    continue;
                }
                Vector3 a = new Vector3(link.pos[0], link.pos[1], link.pos[2]);
                Vector3 b = new Vector3(link.pos[3], link.pos[4], link.pos[5]);
                boolean jump = (link.flags & org.recast4j.detour.NavMesh.DT_OFFMESH_CON_BIDIR) != 0;
                out.add(new Link(a, b, jump));
                if (jump) {
                    out.add(new Link(b, a, true));
                }
            }
        }
        return out;
    }

    @Test
    void theTowersDropIsFoundAndNoneLeadsThroughARailing() throws Exception {
        try (HeadlessDemo demo = new HeadlessDemo()) {
            TowerLevel tower = new TowerLevel(demo.world, demo.assets, demo.prefabs);
            LevelNode set = demo.world.get(tower.level.find("Ledge.low.drop"), LevelNode.class);
            assertThat(set.properties).contains("navLink");
            set.properties = "{}";
            NavInput input = new NavInput();
            tower.source.add(tower.level, input);
            NavMeshSettings settings = tower.settings.copy();
            settings.links = new NavLinkRules();
            NavMesh mesh = new NavMeshBuilder(settings).build(input);

            NavMeshPath path = new NavMeshPath();
            NavQuery query = new NavQuery(mesh);
            assertThat(query.findPath(TowerLevel.LOW_LEDGE, new Vector3(29.5f, 0f, -4f), new NavFilter(), path))
                    .isTrue();
            assertThat(path.partial()).isFalse();
            assertThat(path.kind(1)).isEqualTo(NavCornerKind.DROP);
            assertThat(query.findPath(TowerLevel.HIGH_LEDGE, TowerLevel.START, new NavFilter(), path)).isTrue();
            assertThat(path.partial()).as("off the high ledge").isFalse();
            assertThat(query.findPath(TowerLevel.START, TowerLevel.HIGH_LEDGE, new NavFilter(), path)
                    && !path.partial()).as("onto it").isFalse();

            List<Link> links = links(mesh);
            System.out.println("Tower: " + links.size() + " found links");
            // Walls, railings, pillars and the tower are boxes marked "block": x0, z0, x1, z1, bottom, top.
            float[][] walls = {{-31f, -26.1f, -16f, -26f, 3.4f, 4.2f}, {-36f, -23.1f, -31f, -23f, 3.4f, 4.2f},
                {18f, 18f, 30f, 18.1f, 4f, 4.6f}, {18f, 22.9f, 30f, 23f, 4f, 4.6f}, {2f, -38f, 10f, -37.8f, 0f, 5.9f},
                {-12.5f, -14.5f, 12.5f, -14f, 0f, 2.2f}, {-36.5f, -34.5f, -15.5f, -34f, 0f, 4.4f},
                {-16f, -34f, -15.5f, -23.5f, 0f, 4.4f}, {-12.5f, -1f, -12f, 8f, 0f, 2.2f}};
            for (Link link : links) {
                for (float[] w : walls) {
                    for (float t = 0f; t <= 1f; t += 0.02f) {
                        float x = link.from().x + (link.to().x - link.from().x) * t;
                        float z = link.from().z + (link.to().z - link.from().z) * t;
                        float y = Math.max(link.from().y, link.to().y);
                        assertThat(x > w[0] && x < w[2] && z > w[1] && z < w[3] && y + 1.8f > w[4] && y < w[5])
                                .as("%s through the wall at %s, %s", link, w[0], w[1]).isFalse();
                    }
                }
            }
            mesh.dispose();
            tower.dispose();
        }
    }

    @Test
    void onGeneratedGroundEveryOneCanBeTaken() throws Exception {
        walk(AREAS, false);
    }

    /** The demo's own rules, and the hunters as their prefab is. */
    @Test
    void theDemosHuntersTakeTheirs() throws Exception {
        walk(AREAS / 3, true);
    }

    private static void walk(int wanted, boolean asInTheDemo) throws Exception {
        int areas = 0;
        int taken = 0;
        List<String> failed = new ArrayList<>();
        for (long seed = 1; areas < wanted; seed++) {
            try (HeadlessDemo demo = new HeadlessDemo()) {
                GroundWorld land = new GroundWorld(demo.world, demo.events, demo.assets, demo.prefabs, seed,
                        new GroundWorld.Detail(5, 0f, Set.of()), null);
                NavMeshSettings settings = new NavMeshSettings();
                settings.links = asInTheDemo ? land.mesh.settings().links : new NavLinkRules();
                NavMesh mesh = new NavMesh(settings, new BoundingBox(new Vector3(-400f, -50f, -400f),
                        new Vector3(400f, 100f, 400f)));
                NavMeshBackend backend = new NavMeshBackend(mesh, NavQuery.DEFAULT_NODES);
                Collision collision = new Collision(demo.world, demo.events);
                NavKitBridge.addSystems(demo.world, demo.events, backend);
                demo.world.addSystem(new CharacterControllerSystem(demo.world, demo.events,
                        new FloorCharacters(demo.world, collision, land)));
                demo.world.addSystem(new CollisionSystem(demo.world, collision));
                land.prime(land.camp.x, land.camp.z);
                Set<AreaGround> loaded = new HashSet<>();
                build(land, mesh, loaded);
                areas += loaded.size();
                for (Link link : links(mesh)) {
                    String how = take(demo, land, link, asInTheDemo);
                    if (how == null) {
                        taken++;
                    } else {
                        failed.add("seed " + seed + ": " + link + ": " + how);
                    }
                }
                mesh.dispose();
                land.dispose();
            }
        }
        System.out.println(areas + " areas: " + taken + " found links taken, " + failed.size() + " not");
        assertThat(failed).isEmpty();
        assertThat(taken).isGreaterThan(wanted);
    }

    /** All tiles that lie on loaded ground, and so none whose neighbour is missing. */
    private static void build(GroundWorld land, NavMesh mesh, Set<AreaGround> loaded) {
        GroundNavSource source = new GroundNavSource(land.ground, mesh.settings()).setProps(land.builder);
        source.wadingDepth = 0.6f;   // the characters stop at 0.9 m, which a triangle of the usual 0.9 m can pass
        NavMeshBuilder builder = new NavMeshBuilder(mesh.settings());
        NavTileData tile = new NavTileData();
        float size = mesh.settings().tileSize;
        for (int z = mesh.tileZ(land.camp.z) - 3; z <= mesh.tileZ(land.camp.z) + 3; z++) {
            for (int x = mesh.tileX(land.camp.x) - 3; x <= mesh.tileX(land.camp.x) + 3; x++) {
                AreaGround area = land.ground.areaAt((x + 0.5f) * size, (z + 0.5f) * size);
                NavInput input = new NavInput();
                if (area != null && source.tileInput(x, z, input) && builder.buildTile(input, x, z, tile)) {
                    loaded.add(area);
                    mesh.addTile(tile);
                }
            }
        }
    }

    /** Sends a walker over a link; null when it got there by it, else what happened. */
    private static String take(HeadlessDemo demo, GroundWorld land, Link link, boolean asInTheDemo) {
        World world = demo.world;
        int e = demo.prefabs.spawn(world, "prefab.hunter-mesh", link.from().x, land.ground.heightAt(link.from().x,
                link.from().z), link.from().z);
        world.remove(e, CrowdAgent.class);
        if (!asInTheDemo) {
            world.get(e, Jump.class).height = 2.4f;   // 0.8 s in the air, and at 5 m/s 4 m far
            world.get(e, CharacterController.class).speed = 5f;
        }
        Walker w = world.get(e, Walker.class);
        w.arrivalDistance = 0.4f;
        w.goTo(link.to());
        Vector3 at = world.get(e, Transform.class).position;
        boolean over = false;
        String how = null;
        int steps = (int) (SECONDS / HeadlessDemo.STEP);
        for (int i = 0; i <= steps && w.state != Walker.State.ARRIVED; i++) {
            demo.step();
            over |= w.at == (link.jump() ? WayKind.JUMP : WayKind.DROP);
            how = i < steps ? null : "it is at " + at + ", " + w.state + ", on " + w.at;
        }
        how = how == null && !over ? "went another way" : how;
        world.destroy(e);
        demo.step();
        return how;
    }
}
