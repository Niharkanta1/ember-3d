package dev.ember3d.ecs;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.Log;
import dev.ember3d.core.PublicApi;

/**
 * World-space queries and the parent/child hierarchy of one {@link World}'s transforms (F3-001). Get it with
 * {@code world.transforms()}.
 *
 * <p>Everything here is in <b>world space</b> or about the hierarchy; everything on {@link Transform} is local.
 * World-space getters and setters are computed on demand from the current fixed step: their cost grows with the
 * depth of the hierarchy (usually a few levels). None of them allocates. Not thread-safe; use from the game thread.
 */
@PublicApi
public final class Transforms {

    private static final Log LOG = Log.get("ecs");

    private final World world;
    private final boolean devMode;

    // Scratch objects. getWorldMatrix/getInterpolatedWorldMatrix use only localScratch; the others are owned by
    // the public methods that use them, so methods can call each other safely.
    private final Matrix4 localScratch = new Matrix4();
    private final Matrix4 worldScratch = new Matrix4();
    private final Matrix4 parentScratch = new Matrix4();
    private final Vector3 vectorScratch = new Vector3();
    private final Vector3 scaleScratch = new Vector3();
    private final Quaternion rotationScratch = new Quaternion();
    private final Quaternion parentRotationScratch = new Quaternion();
    private final IntArray stack = new IntArray(false, 64);
    private boolean warnedDead;
    private boolean warnedNormalise;

    Transforms(World world, boolean devMode) {
        this.world = world;
        this.devMode = devMode;
    }

    // ------------------------------------------------------------------------------------------------
    // Hierarchy
    // ------------------------------------------------------------------------------------------------

    /**
     * Parents {@code child} to {@code parent}, keeping the child's world placement. {@code parent} may be
     * {@link World#NONE} to detach. The child skips interpolation for one step, so it does not slide.
     *
     * @throws IllegalArgumentException if either entity is dead or has no {@link Transform}, or the link would
     *     make a cycle
     */
    public void setParent(int child, int parent) {
        setParent(child, parent, true);
    }

    /**
     * Parents {@code child} to {@code parent}. With {@code keepWorld} true the child stays where it is in the
     * world; with false it keeps its local values and moves with its new parent.
     *
     * @throws IllegalArgumentException if either entity is dead or has no {@link Transform}, or the link would
     *     make a cycle
     */
    public void setParent(int child, int parent, boolean keepWorld) {
        Transform childTransform = require(child, "setParent");
        if (parent != World.NONE) {
            require(parent, "setParent");
            if (parent == child) {
                throw new IllegalArgumentException("setParent(" + World.describe(child) + ", " + World.describe(parent)
                        + ") would make a cycle: an entity cannot be its own parent");
            }
            if (isAncestor(child, parent)) {
                throw new IllegalArgumentException("setParent(" + World.describe(child) + ", " + World.describe(parent)
                        + ") would make a cycle: " + World.describe(parent) + " is a descendant of "
                        + World.describe(child));
            }
        }
        if (childTransform.parent == parent) {
            return;
        }
        if (keepWorld) {
            getWorldMatrix(child, worldScratch);
        }
        unlink(child, childTransform);
        if (parent != World.NONE) {
            link(child, childTransform, parent, world.transformOf(parent));
        }
        if (keepWorld) {
            setLocalFromWorld(childTransform, worldScratch);
        }
        childTransform.skipInterpolation();
    }

    /**
     * Parents an entity that is being made: like {@link #setParent(int, int, boolean) setParent(child, parent, false)},
     * but queued while a system runs, as {@code world.add} is, so it may follow the adding of both transforms (F3-105).
     * A queued link is left out if one of the two is gone by then.
     */
    public void attach(int child, int parent) {
        world.attach(child, parent);
    }

    /** Detaches {@code child} from its parent, keeping its world placement. Same as {@code setParent(child, NONE)}. */
    public void clearParent(int child) {
        setParent(child, World.NONE, true);
    }

    /** The parent entity, or {@link World#NONE} if it has none, is dead, or has no {@link Transform}. */
    public int getParent(int entity) {
        Transform t = world.transformOf(entity);
        return t == null ? World.NONE : t.parent;
    }

    /** Adds the direct children of {@code entity} to {@code out}, in the order they were parented. */
    public void getChildren(int entity, IntArray out) {
        Transform t = world.transformOf(entity);
        if (t == null) {
            return;
        }
        for (int c = t.firstChild; c != World.NONE; c = world.transformOf(c).nextSibling) {
            out.add(c);
        }
    }

    /** Number of direct children; 0 for dead entities and entities without a {@link Transform}. */
    public int getChildCount(int entity) {
        Transform t = world.transformOf(entity);
        return t == null ? 0 : t.childCount;
    }

    /** True if {@code ancestor} is the parent of {@code entity}, or its parent's parent, and so on. */
    public boolean isAncestor(int ancestor, int entity) {
        if (ancestor == World.NONE) {
            return false;
        }
        Transform t = world.transformOf(entity);
        while (t != null && t.parent != World.NONE) {
            if (t.parent == ancestor) {
                return true;
            }
            t = world.transformOf(t.parent);
        }
        return false;
    }

    // ------------------------------------------------------------------------------------------------
    // World space, current step (on demand; cost grows with hierarchy depth)
    // ------------------------------------------------------------------------------------------------

    /** The entity's world position at the current step, written into {@code out}. */
    public Vector3 getWorldPosition(int entity, Vector3 out) {
        Transform t = requireForRead(entity, "getWorldPosition");
        if (t == null) {
            return out;
        }
        if (t.parent == World.NONE) {
            return out.set(t.position);
        }
        return getWorldMatrix(entity, worldScratch).getTranslation(out);
    }

    /**
     * The entity's world rotation at the current step, written into {@code out}. Under a parent with non-uniform
     * scale this is the closest rotation of the world matrix.
     */
    public Quaternion getWorldRotation(int entity, Quaternion out) {
        Transform t = requireForRead(entity, "getWorldRotation");
        if (t == null) {
            return out;
        }
        if (t.parent == World.NONE) {
            return out.set(t.rotation);
        }
        decompose(getWorldMatrix(entity, worldScratch), vectorScratch, out, scaleScratch);
        return out;
    }

    /** The entity's world matrix at the current step ({@code parentWorld × local}), written into {@code out}. */
    public Matrix4 getWorldMatrix(int entity, Matrix4 out) {
        Transform t = requireForRead(entity, "getWorldMatrix");
        if (t == null) {
            return out;
        }
        out.set(t.position, t.rotation, t.scale);
        for (int p = t.parent; p != World.NONE; ) {
            Transform pt = world.transformOf(p);
            out.mulLeft(localScratch.set(pt.position, pt.rotation, pt.scale));
            p = pt.parent;
        }
        return out;
    }

    /** The entity's unit forward direction (local +Z) in world space, written into {@code out}. */
    public Vector3 getWorldForward(int entity, Vector3 out) {
        Transform t = requireForRead(entity, "getWorldForward");
        if (t == null) {
            return out;
        }
        if (t.parent == World.NONE) {
            return t.getForward(out);
        }
        return out.set(0f, 0f, 1f).rot(getWorldMatrix(entity, worldScratch)).nor();
    }

    /** Moves the entity so its world position is {@code (x, y, z)}; its rotation and scale do not change. */
    public void setWorldPosition(int entity, float x, float y, float z) {
        Transform t = require(entity, "setWorldPosition");
        if (t.parent == World.NONE) {
            t.position.set(x, y, z);
            return;
        }
        getWorldMatrix(t.parent, parentScratch).inv();
        t.position.set(x, y, z).mul(parentScratch);
    }

    /** Turns the entity so its world rotation is {@code rotation}; its position does not change. */
    public void setWorldRotation(int entity, Quaternion rotation) {
        Transform t = require(entity, "setWorldRotation");
        if (t.parent == World.NONE) {
            t.rotation.set(rotation).nor();
            return;
        }
        decompose(getWorldMatrix(t.parent, parentScratch), vectorScratch, parentRotationScratch, scaleScratch);
        // local = inverse(parentWorld) * world
        t.rotation.set(parentRotationScratch).conjugate().mul(rotation).nor();
    }

    /**
     * Turns the entity so its forward (+Z) points at a world-space point, with world +Y as up. No change if the
     * point is at the entity's world position.
     */
    public void lookAt(int entity, float x, float y, float z) {
        require(entity, "lookAt");
        getWorldPosition(entity, vectorScratch);
        rotationScratch.idt();
        float dx = x - vectorScratch.x;
        float dy = y - vectorScratch.y;
        float dz = z - vectorScratch.z;
        if (dx * dx + dy * dy + dz * dz < 1e-12f) {
            return;
        }
        Transform.lookRotation(dx, dy, dz, rotationScratch);
        setWorldRotation(entity, rotationScratch);
    }

    // ------------------------------------------------------------------------------------------------
    // World space, blended between fixed steps (for LATE systems such as cameras)
    // ------------------------------------------------------------------------------------------------

    /** The entity's world position blended by {@code alpha} between the previous and current step. */
    public Vector3 getInterpolatedWorldPosition(int entity, float alpha, Vector3 out) {
        Transform t = requireForRead(entity, "getInterpolatedWorldPosition");
        if (t == null) {
            return out;
        }
        if (t.parent == World.NONE) {
            return t.getInterpolatedPosition(alpha, out);
        }
        return getInterpolatedWorldMatrix(entity, alpha, worldScratch).getTranslation(out);
    }

    /** The entity's world matrix blended by {@code alpha} between the previous and current step. */
    public Matrix4 getInterpolatedWorldMatrix(int entity, float alpha, Matrix4 out) {
        Transform t = requireForRead(entity, "getInterpolatedWorldMatrix");
        if (t == null) {
            return out;
        }
        interpolatedLocal(t, alpha, out);
        for (int p = t.parent; p != World.NONE; ) {
            Transform pt = world.transformOf(p);
            out.mulLeft(interpolatedLocal(pt, alpha, localScratch));
            p = pt.parent;
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------------
    // Engine internals (World)
    // ------------------------------------------------------------------------------------------------

    /** Computes every render matrix, parents before children. Called by the World at the start of RENDER. */
    void updateRenderMatrices(float alpha, IntArray liveEntities) {
        for (int i = 0; i < liveEntities.size; i++) {
            int entity = liveEntities.get(i);
            Transform t = world.transformOf(entity);
            if (t == null || t.parent != World.NONE) {
                continue;
            }
            interpolatedLocal(t, alpha, t.renderMatrix());
            if (t.firstChild == World.NONE) {
                continue;
            }
            stack.add(entity);
            while (stack.size > 0) {
                Transform parent = world.transformOf(stack.pop());
                Matrix4 parentMatrix = parent.renderMatrix();
                for (int c = parent.firstChild; c != World.NONE; ) {
                    Transform ct = world.transformOf(c);
                    Matrix4 m = interpolatedLocal(ct, alpha, ct.renderMatrix());
                    m.mulLeft(parentMatrix);
                    if (ct.firstChild != World.NONE) {
                        stack.add(c);
                    }
                    c = ct.nextSibling;
                }
            }
        }
    }

    /** Appends {@code child} to {@code parent}'s children. */
    void link(int child, Transform ct, int parent, Transform pt) {
        ct.parent = parent;
        ct.prevSibling = pt.lastChild;
        ct.nextSibling = World.NONE;
        if (pt.lastChild != World.NONE) {
            world.transformOf(pt.lastChild).nextSibling = child;
        } else {
            pt.firstChild = child;
        }
        pt.lastChild = child;
        pt.childCount++;
    }

    /** Removes {@code child} from its parent's children; no-op without a parent. */
    void unlink(int child, Transform ct) {
        int parent = ct.parent;
        if (parent == World.NONE) {
            return;
        }
        Transform pt = world.transformOf(parent);
        if (pt != null) {
            if (ct.prevSibling == World.NONE) {
                pt.firstChild = ct.nextSibling;
            } else {
                world.transformOf(ct.prevSibling).nextSibling = ct.nextSibling;
            }
            if (ct.nextSibling == World.NONE) {
                pt.lastChild = ct.prevSibling;
            } else {
                world.transformOf(ct.nextSibling).prevSibling = ct.prevSibling;
            }
            pt.childCount--;
        }
        ct.parent = World.NONE;
        ct.prevSibling = World.NONE;
        ct.nextSibling = World.NONE;
    }

    /** Detaches every child of {@code entity}, keeping each child's world placement (the entity loses its Transform). */
    void detachChildrenKeepingWorld(Transform t) {
        while (t.firstChild != World.NONE) {
            int child = t.firstChild;
            Transform ct = world.transformOf(child);
            getWorldMatrix(child, worldScratch);
            unlink(child, ct);
            setLocalFromWorld(ct, worldScratch);
            ct.skipInterpolation();
        }
    }

    /** Adds every descendant of {@code entity} to {@code out}, parents before their children. */
    void collectDescendants(Transform t, IntArray out) {
        int start = out.size;
        for (int c = t.firstChild; c != World.NONE; c = world.transformOf(c).nextSibling) {
            out.add(c);
        }
        for (int i = start; i < out.size; i++) {
            Transform ct = world.transformOf(out.get(i));
            for (int c = ct.firstChild; c != World.NONE; c = world.transformOf(c).nextSibling) {
                out.add(c);
            }
        }
    }

    // ------------------------------------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------------------------------------

    private Matrix4 interpolatedLocal(Transform t, float alpha, Matrix4 out) {
        normalise(t);
        t.getInterpolatedPosition(alpha, vectorScratch);
        t.getInterpolatedRotation(alpha, rotationScratch);
        t.getInterpolatedScale(alpha, scaleScratch);
        return out.set(vectorScratch, rotationScratch, scaleScratch);
    }

    private void normalise(Transform t) {
        float len2 = t.rotation.len2();
        if (Math.abs(len2 - 1f) > 1e-4f) {
            t.rotation.nor();
            if (devMode && !warnedNormalise) {
                warnedNormalise = true;
                LOG.warn("The rotation of " + World.describe(t.owner) + " was not normalised (length² " + len2
                        + "); it was normalised for rendering. Use setRotation/rotate/lookAt or call rotation.nor() "
                        + "after editing it by hand (logged once)");
            }
        }
        if (Math.abs(t.previousRotation.len2() - 1f) > 1e-4f) {
            t.previousRotation.nor();
        }
    }

    /**
     * Sets the local values so the world matrix becomes {@code worldMatrix}; {@code t} is already linked to its
     * new parent (or none). {@code worldMatrix} must not be {@code parentScratch}.
     */
    private void setLocalFromWorld(Transform t, Matrix4 worldMatrix) {
        Matrix4 local = worldMatrix;
        if (t.parent != World.NONE) {
            local = getWorldMatrix(t.parent, parentScratch).inv().mul(worldMatrix);
        }
        decompose(local, t.position, t.rotation, t.scale);
    }

    /**
     * Splits a translation-rotation-scale matrix into its parts. Scale is the length of each column, so a
     * non-uniform scale under a rotation decomposes correctly. Shear is dropped.
     */
    static void decompose(Matrix4 m, Vector3 position, Quaternion rotation, Vector3 scale) {
        float[] v = m.val;
        float sx = (float) Math.sqrt(v[Matrix4.M00] * v[Matrix4.M00] + v[Matrix4.M10] * v[Matrix4.M10]
                + v[Matrix4.M20] * v[Matrix4.M20]);
        float sy = (float) Math.sqrt(v[Matrix4.M01] * v[Matrix4.M01] + v[Matrix4.M11] * v[Matrix4.M11]
                + v[Matrix4.M21] * v[Matrix4.M21]);
        float sz = (float) Math.sqrt(v[Matrix4.M02] * v[Matrix4.M02] + v[Matrix4.M12] * v[Matrix4.M12]
                + v[Matrix4.M22] * v[Matrix4.M22]);
        // A mirrored matrix (negative determinant) keeps a proper rotation by flipping one axis.
        float det = v[Matrix4.M00] * (v[Matrix4.M11] * v[Matrix4.M22] - v[Matrix4.M12] * v[Matrix4.M21])
                - v[Matrix4.M01] * (v[Matrix4.M10] * v[Matrix4.M22] - v[Matrix4.M12] * v[Matrix4.M20])
                + v[Matrix4.M02] * (v[Matrix4.M10] * v[Matrix4.M21] - v[Matrix4.M11] * v[Matrix4.M20]);
        if (det < 0f) {
            sx = -sx;
        }
        position.set(v[Matrix4.M03], v[Matrix4.M13], v[Matrix4.M23]);
        scale.set(sx, sy, sz);
        float ix = sx == 0f ? 0f : 1f / sx;
        float iy = sy == 0f ? 0f : 1f / sy;
        float iz = sz == 0f ? 0f : 1f / sz;
        rotation.setFromAxes(false,
                v[Matrix4.M00] * ix, v[Matrix4.M01] * iy, v[Matrix4.M02] * iz,
                v[Matrix4.M10] * ix, v[Matrix4.M11] * iy, v[Matrix4.M12] * iz,
                v[Matrix4.M20] * ix, v[Matrix4.M21] * iy, v[Matrix4.M22] * iz).nor();
    }

    private Transform require(int entity, String call) {
        if (!world.isAlive(entity)) {
            throw new IllegalArgumentException(call + "() on a dead or unknown entity (" + World.describe(entity) + ")");
        }
        Transform t = world.transformOf(entity);
        if (t == null) {
            throw new IllegalArgumentException(call + "(): " + World.describe(entity)
                    + " has no Transform; add a Transform first (world.add(entity, Transform.class))");
        }
        return t;
    }

    /** Null (logged once in dev mode) for a dead entity; throws for a live entity without a Transform. */
    private Transform requireForRead(int entity, String call) {
        if (!world.isAlive(entity)) {
            if (devMode && !warnedDead) {
                warnedDead = true;
                LOG.warn(call + "(" + World.describe(entity) + ") on a dead entity leaves out unchanged; "
                        + "store an EntityRef and check isAlive (logged once)");
            }
            return null;
        }
        return require(entity, call);
    }
}
