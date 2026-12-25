package dev.ember3d.demo.fps;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.assets.Assets;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.kit.ai.Brain;
import dev.ember3d.kit.ai.BrainSystem;
import dev.ember3d.kit.ai.Brains;
import dev.ember3d.kit.ai.CoverFinder;
import dev.ember3d.kit.ai.CoverPoints;
import dev.ember3d.kit.ai.CoverUser;
import dev.ember3d.kit.ai.PerceptionSystem;
import dev.ember3d.kit.ai.Senses;
import dev.ember3d.kit.ai.SquadMember;
import dev.ember3d.kit.ai.SquadSystem;
import dev.ember3d.kit.ai.Walker;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.character.CharacterControllerSystem;
import dev.ember3d.kit.character.Crouch;
import dev.ember3d.kit.combat.ProjectileSystem;
import dev.ember3d.kit.combat.Weapon;
import dev.ember3d.kit.combat.WeaponSystem;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.HealthSystem;
import dev.ember3d.kit.common.Hurtbox;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.kit.common.Team;
import dev.ember3d.kit.nav.NavKitBridge;
import dev.ember3d.kit.nav.NavMeshBackend;
import dev.ember3d.kit.physics.PhysicsCharacters;
import dev.ember3d.kit.physics.PhysicsSenses;
import dev.ember3d.kit.physics.PhysicsShots;
import dev.ember3d.physics.CapsuleBody;
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.PhysicsSystem;
import dev.ember3d.physics.RigidBody;
import java.lang.reflect.Proxy;

/** Enemies with cover and squads in a room of 24 x 24 m with walls, on a navmesh with physics (F3-130). */
final class Fight implements AutoCloseable {

    static final float STEP = 1f / 60f;

    final World world = new World(true);
    final DefaultEventBus events = new DefaultEventBus(true);
    final Physics physics;
    final MeshLevel level = new MeshLevel().floor(-12f, 0f, -12f, 12f, 12f);
    PhysicsSenses senses;
    CoverPoints cover;
    CoverFinder finder;
    SquadSystem squads;
    NavMeshBackend nav;
    int player;
    PhysicsCharacters characters;
    ProjectileSystem projectiles;
    private final TimeState time = new TimeState(STEP);

    Fight() {
        Assets none = (Assets) Proxy.newProxyInstance(Assets.class.getClassLoader(), new Class<?>[] {Assets.class},
                (proxy, method, args) -> method.getReturnType() == int.class ? (Object) 0
                        : method.getReturnType() == long.class ? (Object) 0L : null);
        physics = new Physics(world, none, events);
        solid(-12f, -0.5f, -12f, 12f, 0f, 12f);
        block(-12f, 3f, -12f, -11.5f, 12f);
        block(11.5f, 3f, -12f, 12f, 12f);
        block(-12f, 3f, -12f, 12f, -11.5f);
        block(-12f, 3f, 11.5f, 12f, 12f);
    }

    /** A block on the floor, seen by the navmesh too. */
    int block(float x0, float height, float z0, float x1, float z1) {
        level.box(x0, 0f, z0, x1, height, z1);
        return solid(x0, 0f, z0, x1, height, z1);
    }

    private int solid(float x0, float y0, float z0, float x1, float y1, float z1) {
        int e = world.create();
        world.add(e, new Transform()).teleport((x0 + x1) / 2f, (y0 + y1) / 2f, (z0 + z1) / 2f);
        RigidBody body = world.add(e, new RigidBody());
        body.type = RigidBody.Type.STATIC;
        body.halfExtents.set((x1 - x0) / 2f, (y1 - y0) / 2f, (z1 - z0) / 2f);
        return e;
    }

    /** Four crates round the middle: two low, two high. */
    Fight crates() {
        block(-5f, 1.2f, -5f, -3.6f, -3.6f);
        block(3.6f, 2.4f, -5f, 5f, -3.6f);
        block(-5f, 2.4f, 3.6f, -3.6f, 5f);
        block(3.6f, 1.2f, 3.6f, 5f, 5f);
        return this;
    }

    /** Everything stands: the mesh is built and cover is found. */
    Fight begin() {
        nav = new NavMeshBackend(level.build(), 2048);
        senses = new PhysicsSenses(physics);
        cover = new CoverPoints(world, senses, nav);
        finder = new CoverFinder(cover);
        squads = new SquadSystem(world, cover);
        BrainSystem brains = new BrainSystem(world);
        brains.state("idle", (e, w, d) -> w.get(e, Senses.class).aware ? "cover" : null);
        brains.state("cover", Brains.takeCover(cover, squads, "shoot", "idle"));
        brains.state("flank", Brains.flank(cover, squads, "shoot", "idle"));
        brains.state("shoot", Brains.peekAndShoot(cover, squads, "cover", "flank", "idle"));
        characters = new PhysicsCharacters(physics);
        HealthSystem health = new HealthSystem(world, events);
        projectiles = new ProjectileSystem(world, time,
                new PrefabLibrary(new ComponentRegistry(), noAssets(), events), events,
                new PhysicsShots(physics), health, null);
        world.addSystem(new PerceptionSystem(world, senses, events));
        world.addSystem(squads);
        world.addSystem(brains);
        NavKitBridge.addSystems(world, events, nav);
        world.addSystem(new WeaponSystem(world, projectiles));
        world.addSystem(projectiles);
        world.addSystem(health);
        world.addSystem(new CharacterControllerSystem(world, events, characters));
        world.addSystem(new PhysicsSystem(world, physics));
        step();
        finder.scan(new Vector3(), 12f);
        while (!finder.update(400)) {
            step();
        }
        return this;
    }

    private static Assets noAssets() {
        return (Assets) Proxy.newProxyInstance(Assets.class.getClassLoader(), new Class<?>[] {Assets.class},
                (proxy, method, args) -> method.getReturnType() == boolean.class ? (Object) false
                        : method.getReturnType() == int.class ? (Object) 0
                        : method.getReturnType() == long.class ? (Object) 0L : null);
    }

    private int character(float x, float z, int team) {
        int e = world.create();
        world.add(e, new Transform()).teleport(x, 0f, z);
        CapsuleBody body = world.add(e, new CapsuleBody());
        body.height = 1.7f;
        body.radius = 0.35f;
        world.add(e, new CharacterController());
        world.add(e, new Team()).id = team;
        world.add(e, new Hurtbox());
        Health h = world.add(e, new Health());
        h.max = 100_000;
        h.invulnerableSeconds = 0f;
        return e;
    }

    int player(float x, float z) {
        player = character(x, z, 1);
        return player;
    }

    int enemy(float x, float z, int squad) {
        int e = character(x, z, 2);
        world.add(e, new Intent());
        world.add(e, new Walker());
        world.add(e, new Crouch());
        world.add(e, new CoverUser());
        world.add(e, new SquadMember(squad));
        Senses s = world.add(e, new Senses());
        s.range = 40f;
        s.eyeHeight = 1.5f;
        s.memorySeconds = 30f;
        Weapon w = world.add(e, new Weapon());
        w.hitscan = true;
        w.radius = 0f;
        w.muzzleHeight = 1.4f;
        w.muzzleDistance = 0f;
        w.range = 40f;
        w.knockback = 0f;   // else the player is pushed to where the cover is none
        world.add(e, new Brain()).state = "idle";
        return e;
    }

    /** Whether the player sees chest or head of an enemy. */
    boolean seen(int enemy) {
        return senses.sees(player, new Vector3(at(player)).add(0f, 1.5f, 0f), enemy, ~0);
    }

    Vector3 at(int e) {
        return world.get(e, Transform.class).position;
    }

    void step() {
        fixed();
        events.beginFrame();
        events.flush();
    }

    void fixed() {
        world.runPhase(Phase.FIXED, time);
    }

    @Override
    public void close() {
        world.clear();
        physics.dispose();
    }
}
