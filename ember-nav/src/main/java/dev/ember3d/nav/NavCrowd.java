package dev.ember3d.nav;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.IntMap;
import dev.ember3d.core.Log;
import dev.ember3d.core.PublicApi;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.nav.internal.MeshCrowd;
import dev.ember3d.nav.internal.PolyFilter;
import dev.ember3d.nav.internal.Walker;

/**
 * Many agents on one {@link NavMesh}, each on its way to its own target, keeping off each other and the walls. The
 * agents are the entities with a {@link CrowdAgent} and a {@code Transform}; a {@link CrowdSystem} moves them. One that
 * stands steps aside for one that walks into it; in a dense crowd they press together for a moment.
 *
 * <pre>{@code
 * NavCrowd crowd = new NavCrowd(mesh, 64, 0.6f);
 * crowd.filter(0).setCost(NavAreas.WATER, 3f);
 * world.addSystem(new CrowdSystem(world, crowd, events));
 * int guard = world.create();
 * world.add(guard, new Transform()).position.set(post);
 * world.add(guard, new CrowdAgent());
 * crowd.setTarget(guard, doorway);
 * }</pre>
 *
 * <p>A step takes longer the more agents there are and the nearer they stand: with medium avoidance 1.6 ms for 24 and
 * 2.9 ms for 50 on a phone, and 1.1 and 1.9 ms with {@link #setPlanEvery} 3 (F3-174). It makes garbage, up to a third
 * of a megabyte a second for each agent. More than about 100 agents are too many. For the mesh's thread only. Its system disposes it;
 * that must be before the mesh.
 */
@PublicApi
public final class NavCrowd implements Disposable {

    public static final int DEFAULT_AGENTS = 64;
    /** Filters a crowd has. */
    public static final int FILTERS = 16;
    /** The most steps between two plans of an agent. */
    public static final int MOST_PLAN_EVERY = 4;

    private static final Log LOG = Log.get("nav");
    /** Metres to the side an entity may be off the mesh when it joins. */
    private static final float JOIN = 2f;
    /** Seconds between two looks for the mesh under an entity that is off it. */
    private static final float RETRY = 0.5f;

    private final NavMesh mesh;
    private final int maxAgents;
    private final float maxAgentRadius;
    private final NavFilter[] filters = new NavFilter[FILTERS];
    private final Array<CrowdMember> members;
    private final IntMap<CrowdMember> byEntity;
    private MeshCrowd crowd;
    private World world;
    private boolean toldFull;
    private int planEvery = 1;

    /** For {@value #DEFAULT_AGENTS} agents of up to 0.6 m. */
    public NavCrowd(NavMesh mesh) {
        this(mesh, DEFAULT_AGENTS, 0.6f);
    }

    /**
     * @param maxAgents the most entities that walk in it; more stand idle until there is room
     * @param maxAgentRadius the largest {@link CrowdAgent#radius}, metres
     */
    public NavCrowd(NavMesh mesh, int maxAgents, float maxAgentRadius) {
        if (maxAgents < 1) {
            throw new IllegalArgumentException("A crowd needs room for 1 agent, not " + maxAgents);
        }
        if (!(maxAgentRadius > 0f) || maxAgentRadius == Float.POSITIVE_INFINITY) {
            throw new IllegalArgumentException("maxAgentRadius is above 0 and finite, not " + maxAgentRadius);
        }
        this.mesh = mesh;
        this.maxAgents = maxAgents;
        this.maxAgentRadius = maxAgentRadius;
        PolyFilter[] inner = new PolyFilter[FILTERS];
        for (int i = 0; i < FILTERS; i++) {
            filters[i] = new NavFilter();
            inner[i] = filters[i].current();
        }
        crowd = new MeshCrowd(mesh.detour(), maxAgentRadius, inner);
        members = new Array<>(true, maxAgents);
        byEntity = new IntMap<>(maxAgents * 2);
    }

    /**
     * Where the agents with this {@link CrowdAgent#filter} may go and what they like; may be changed at any time. With
     * costs below 1 their ways are not always the cheapest.
     *
     * @param index 0 to 15
     */
    public NavFilter filter(int index) {
        checkFilter(index);
        return filters[index];
    }

    /**
     * In how many steps each agent plans once: its next corner, who is near and how to pass. At first 1, every step.
     * With more a step is cheaper, as a part of the agents plans in each, and they answer to one another up to that
     * many steps less one later; all of them still move in every step. 3 suits a phone. Meant to be set once: it deals
     * the agents out anew.
     *
     * @param steps 1 to {@value #MOST_PLAN_EVERY}
     */
    public void setPlanEvery(int steps) {
        check();
        if (steps < 1 || steps > MOST_PLAN_EVERY) {
            throw new IllegalArgumentException("A crowd plans every 1 to " + MOST_PLAN_EVERY + " steps, not " + steps);
        }
        if (steps != planEvery) {
            planEvery = steps;
            crowd.planEvery(steps);
        }
    }

    public int planEvery() {
        return planEvery;
    }

    private static void checkFilter(int index) {
        if (index < 0 || index >= FILTERS) {
            throw new IllegalArgumentException("Filter " + index + " is not one of 0 to " + (FILTERS - 1));
        }
    }

    // ---- Orders --------------------------------------------------------------------------------------------

    /**
     * Sends an agent to a point. For a target that moves, call it as often as you like: while it moves a little at a
     * time the way is only drawn out, and no search is started before the last one has ended.
     *
     * <p>When the mesh changes, agents whose way is broken find another, and those that had none look again. A point
     * whose tile is not there yet may be a target: the agent goes as near as it can, is {@link CrowdState#NO_WAY}, and
     * walks on when the tile comes.
     *
     * @return false, with the agent doing what it did, if the mesh is not within 2 m to the side and 4 m up or down of
     *     the point and its tile is there or cannot be, or the crowd is full
     * @throws IllegalArgumentException if the entity has no {@link CrowdAgent} or no {@code Transform}; one added while
     *     a system runs has it only after that system
     */
    public boolean setTarget(int entity, Vector3 point) {
        CrowdMember m = member(entity);
        return m != null && crowd.send(m.walker, point.x, point.y, point.z, m.agent.arrivalDistance,
                mesh.mayGrow(point.x, point.z));
    }

    /** Steers an agent by hand, at most at its top speed, until it is told otherwise; only X and Z count. */
    public void setVelocity(int entity, Vector3 velocity) {
        CrowdMember m = member(entity);
        if (m != null) {
            float speed = (float) Math.sqrt(velocity.x * velocity.x + velocity.z * velocity.z);
            float part = speed > m.agent.maxSpeed ? m.agent.maxSpeed / speed : 1f;
            crowd.steer(m.walker, velocity.x * part, velocity.z * part);
        }
    }

    /** Takes an agent's target away. One on a link still comes to its end. */
    public void stop(int entity) {
        CrowdMember m = member(entity);
        if (m != null) {
            crowd.stop(m.walker);
        }
    }

    /**
     * Ends an agent's link: it is at the other end and walks on. For games that move agents over links themselves
     * ({@link CrowdSystem#handleLinks}). Does nothing for one that is on no link.
     */
    public void finishLink(int entity) {
        CrowdMember m = member(entity);
        if (m != null) {
            m.finish(crowd);
        }
    }

    // ---- Looking -------------------------------------------------------------------------------------------

    public CrowdState state(int entity) {
        CrowdMember m = member(entity);
        return m == null ? CrowdState.IDLE : m.state();
    }

    /**
     * How an agent really moved in the last step, metres a second, for its animation: links and pushes are in it. How
     * it wants to move is {@link CrowdAgent#desiredVelocity}.
     */
    public Vector3 velocity(int entity, Vector3 out) {
        CrowdMember m = member(entity);
        return m == null ? out.setZero() : out.set(m.velocity);
    }

    /** The corner an agent walks to now, or the other end of its link; false if it goes nowhere. */
    public boolean nextCorner(int entity, Vector3 out) {
        CrowdMember m = member(entity);
        float[] corner = m == null ? null : crowd.nextCorner(m.walker);
        if (corner == null) {
            return false;
        }
        out.set(corner[0], corner[1], corner[2]);
        return true;
    }

    /** Entities in the crowd. */
    public int size() {
        return members.size;
    }

    /** Lets go of every agent; anything but a second dispose is refused from now on. */
    @Override
    public void dispose() {
        crowd = null;
        members.clear();
        byEntity.clear();
    }

    // ---- For CrowdSystem -----------------------------------------------------------------------------------

    void attach(World world) {
        if (this.world != null) {
            throw new IllegalStateException("The crowd has a CrowdSystem already");
        }
        this.world = world;
    }

    /** Before a step: lets go of entities that are gone or no longer agents. */
    void sweep() {
        check();
        for (int i = members.size - 1; i >= 0; i--) {
            CrowdMember m = members.get(i);
            if (!world.isAlive(m.entity) || world.get(m.entity, CrowdAgent.class) != m.agent
                    || world.get(m.entity, Transform.class) != m.transform) {
                crowd.remove(m.walker);
                members.removeIndex(i);
                byEntity.remove(m.entity);
            }
        }
        for (NavFilter filter : filters) {
            filter.current();
        }
    }

    /** Before a step, for each agent. */
    void prepare(int entity, float delta) {
        CrowdMember m = member(entity);
        if (m == null) {
            return;
        }
        settings(m);
        if (m.walker.placed()) {
            m.readBack(crowd, delta);
            return;
        }
        m.retry -= delta;
        if (m.retry <= 0f) {
            place(m);
        }
    }

    void step(CrowdSystem system, EventBus events, float delta) {
        crowd.step(delta);
        for (int i = 0; i < members.size; i++) {
            CrowdMember m = members.get(i);
            if (m.walker.placed()) {
                m.write(system, crowd, events, delta);
            } else {
                m.standOff(events);
            }
        }
    }

    void draw(DebugOverlay debug) {
        check();
        crowd.draw(debug);
    }

    // ---- Members -------------------------------------------------------------------------------------------

    private void check() {
        if (crowd == null) {
            throw new IllegalStateException("The crowd is disposed");
        }
        mesh.detour();
    }

    /** The entity's member, made if there is room; null in a full crowd. */
    private CrowdMember member(int entity) {
        check();
        if (world == null) {
            throw new IllegalStateException("The crowd has no CrowdSystem yet: add one to the world first");
        }
        boolean alive = world.isAlive(entity);
        CrowdAgent agent = alive ? world.get(entity, CrowdAgent.class) : null;
        Transform transform = alive ? world.get(entity, Transform.class) : null;
        if (agent == null || transform == null) {
            throw new IllegalArgumentException("Entity " + entity + (!alive ? " is not alive"
                    : agent == null ? " has no CrowdAgent" : " has a CrowdAgent but no Transform"));
        }
        CrowdMember m = byEntity.get(entity);
        if (m != null && m.agent == agent && m.transform == transform) {
            return m;
        }
        if (m != null || members.size == maxAgents) {
            sweep();
        }
        if (members.size == maxAgents) {
            if (!toldFull) {
                toldFull = true;
                LOG.warn("The crowd is full with " + maxAgents + " agents; entity " + entity
                        + " and any other stands idle until there is room (logged once)");
            }
            return null;
        }
        checkSettings(entity, agent);
        m = new CrowdMember(entity, agent, transform, crowd.add());
        members.add(m);
        byEntity.put(entity, m);
        settings(m);
        place(m);
        return m;
    }

    private void place(CrowdMember m) {
        Vector3 p = m.transform.position;
        m.retry = RETRY;
        // One whose ground was taken away waits for it, and does not hop to what is left beside it.
        if (crowd.place(m.walker, p.x, p.y, p.z, m.wasPlaced ? maxAgentRadius : JOIN)) {
            m.placed();
        } else if (!m.toldOff) {
            m.toldOff = true;
            LOG.warn("Entity " + m.entity + " at " + p + " is not on the navmesh and stands there until it is");
        }
    }

    private void settings(CrowdMember m) {
        CrowdAgent a = m.agent;
        checkSettings(m.entity, a);
        Walker w = m.walker;
        crowd.set(w, a.radius, a.height, a.maxSpeed, a.maxAcceleration, a.separationWeight, a.avoidance.ordinal(),
                a.filter, a.anticipateTurns, a.separate, a.optimiseBySight, a.optimiseOverTime);
    }

    private void checkSettings(int entity, CrowdAgent agent) {
        if (!(agent.radius > 0f) || agent.radius > maxAgentRadius) {
            throw new IllegalArgumentException("The radius of entity " + entity + " is " + agent.radius
                    + "; the crowd was made for agents up to " + maxAgentRadius);
        }
        checkFilter(agent.filter);
    }
}
