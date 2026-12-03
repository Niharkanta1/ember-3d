package dev.ember3d.ecs;

import static dev.ember3d.ecs.TransformTest.assertVector;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.LogConfig;
import dev.ember3d.core.LogLevel;
import dev.ember3d.core.LogSink;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.TimeState;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** F3-001: the hierarchy, world-space queries, World integration and the render-matrix pass. */
class TransformsTest {

    private static final float EPS = 1e-4f;

    private final World world = new World(true);
    private final Transforms transforms = world.transforms();
    private final TimeState time = new TimeState(1f / 60f);
    private final Vector3 out = new Vector3();
    private final List<String> warnings = new ArrayList<>();
    private final LogSink sink = (level, category, message, error) -> {
        if (level == LogLevel.WARN) {
            warnings.add(message);
        }
    };

    @BeforeEach
    void setUp() {
        LogConfig.resetToDefaults();
        LogConfig.removeSink(LogConfig.consoleSink());
        LogConfig.addSink(sink);
    }

    @AfterEach
    void resetLog() {
        LogConfig.resetToDefaults();
    }

    private int entity(float x, float y, float z) {
        int e = world.create();
        world.add(e, Transform.class).position.set(x, y, z);
        return e;
    }

    private Transform t(int entity) {
        return world.get(entity, Transform.class);
    }

    private static void assertMatrix(Matrix4 actual, Matrix4 expected) {
        for (int i = 0; i < 16; i++) {
            assertThat(actual.val[i]).as("element %d of %s, expected %s", i, actual, expected)
                    .isCloseTo(expected.val[i], within(EPS));
        }
    }

    private static Matrix4 local(Transform t) {
        return new Matrix4().set(t.position, t.rotation, t.scale);
    }

    // ------------------------------------------------------------------------------------------------
    // Hierarchy
    // ------------------------------------------------------------------------------------------------

    @Test
    void setParentKeepsTheWorldPlacementByDefault() {
        int parent = entity(10, 0, 0);
        t(parent).setRotation(90f, 0f, 0f);
        t(parent).scale.set(2, 2, 2);
        int child = entity(10, 0, 5);

        transforms.setParent(child, parent);

        assertThat(transforms.getParent(child)).isEqualTo(parent);
        assertThat(t(child).getParent()).isEqualTo(parent);
        assertVector(t(child).position, -2.5f, 0, 0);
        assertVector(t(child).scale, 0.5f, 0.5f, 0.5f);
        assertVector(transforms.getWorldPosition(child, out), 10, 0, 5);
        Quaternion worldRotation = transforms.getWorldRotation(child, new Quaternion());
        assertThat(Math.abs(worldRotation.dot(new Quaternion()))).isCloseTo(1f, within(EPS));
    }

    @Test
    void setParentWithoutKeepWorldKeepsTheLocalValues() {
        int parent = entity(10, 0, 0);
        t(parent).setRotation(90f, 0f, 0f);
        t(parent).scale.set(2, 2, 2);
        int child = entity(0, 0, 5);

        transforms.setParent(child, parent, false);

        assertVector(t(child).position, 0, 0, 5);
        assertVector(transforms.getWorldPosition(child, out), 20, 0, 0);
        assertVector(transforms.getWorldForward(child, out), 1, 0, 0);
    }

    @Test
    void setParentSkipsInterpolationForTheChild() {
        int parent = entity(10, 0, 0);
        int child = entity(0, 0, 0);
        t(child).storePrevious();
        t(child).position.set(5, 0, 0);

        transforms.setParent(child, parent);

        assertVector(t(child).getInterpolatedPosition(0f, out), -5, 0, 0);
    }

    @Test
    void clearParentDetachesAtTheWorldPlacement() {
        int parent = entity(3, 0, 0);
        int child = entity(1, 0, 0);
        transforms.setParent(child, parent, false);

        transforms.clearParent(child);

        assertThat(transforms.getParent(child)).isEqualTo(World.NONE);
        assertThat(transforms.getChildCount(parent)).isZero();
        assertVector(t(child).position, 4, 0, 0);
    }

    @Test
    void cyclesAreRejectedWithAClearMessage() {
        int a = entity(0, 0, 0);
        int b = entity(0, 0, 0);
        int c = entity(0, 0, 0);
        transforms.setParent(b, a);
        transforms.setParent(c, b);

        assertThatThrownBy(() -> transforms.setParent(a, c))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("would make a cycle")
                .hasMessageContaining(World.describe(c) + " is a descendant of " + World.describe(a));
        assertThatThrownBy(() -> transforms.setParent(a, a))
                .hasMessageContaining("cannot be its own parent");
        assertThat(transforms.getParent(a)).isEqualTo(World.NONE);
    }

    @Test
    void deadEntitiesAndMissingTransformsAreRejected() {
        int a = entity(0, 0, 0);
        int bare = world.create();
        int dead = entity(0, 0, 0);
        world.destroy(dead);

        assertThatThrownBy(() -> transforms.setParent(a, bare))
                .hasMessageContaining(World.describe(bare) + " has no Transform; add a Transform first");
        assertThatThrownBy(() -> transforms.setParent(a, dead))
                .hasMessageContaining("dead or unknown entity");
        assertThatThrownBy(() -> transforms.getWorldPosition(bare, out))
                .hasMessageContaining("has no Transform");
        assertThatThrownBy(() -> transforms.setWorldPosition(dead, 1, 2, 3))
                .hasMessageContaining("dead or unknown entity");
    }

    @Test
    void gettersOnDeadEntitiesLeaveOutUnchangedAndWarnOnce() {
        int dead = entity(0, 0, 0);
        world.destroy(dead);
        out.set(7, 7, 7);

        transforms.getWorldPosition(dead, out);
        transforms.getInterpolatedWorldPosition(dead, 0.5f, out);

        assertVector(out, 7, 7, 7);
        assertThat(warnings).hasSize(1);
        assertThat(warnings.get(0)).contains("on a dead entity");
        assertThat(transforms.getParent(dead)).isEqualTo(World.NONE);
        assertThat(transforms.getChildCount(dead)).isZero();
    }

    @Test
    void childrenKeepTheirParentingOrderAndMoveBetweenParents() {
        int p1 = entity(0, 0, 0);
        int p2 = entity(0, 0, 0);
        int a = entity(0, 0, 0);
        int b = entity(0, 0, 0);
        int c = entity(0, 0, 0);
        transforms.setParent(a, p1);
        transforms.setParent(b, p1);
        transforms.setParent(c, p1);
        IntArray children = new IntArray();

        transforms.getChildren(p1, children);
        assertThat(children.toArray()).containsExactly(a, b, c);

        transforms.setParent(b, p2);
        children.clear();
        transforms.getChildren(p1, children);
        assertThat(children.toArray()).containsExactly(a, c);
        assertThat(transforms.getChildCount(p1)).isEqualTo(2);
        assertThat(transforms.getChildCount(p2)).isEqualTo(1);

        transforms.setParent(a, p2);
        transforms.setParent(b, p1);
        children.clear();
        transforms.getChildren(p1, children);
        assertThat(children.toArray()).containsExactly(c, b);
        children.clear();
        transforms.getChildren(p2, children);
        assertThat(children.toArray()).containsExactly(a);
    }

    @Test
    void isAncestorWalksThePath() {
        int a = entity(0, 0, 0);
        int b = entity(0, 0, 0);
        int c = entity(0, 0, 0);
        int other = entity(0, 0, 0);
        transforms.setParent(b, a);
        transforms.setParent(c, b);

        assertThat(transforms.isAncestor(a, c)).isTrue();
        assertThat(transforms.isAncestor(b, c)).isTrue();
        assertThat(transforms.isAncestor(c, a)).isFalse();
        assertThat(transforms.isAncestor(other, c)).isFalse();
        assertThat(transforms.isAncestor(c, c)).isFalse();
    }

    // ------------------------------------------------------------------------------------------------
    // World space
    // ------------------------------------------------------------------------------------------------

    @Test
    void worldMatrixIsTheProductAlongAThreeLevelChain() {
        int a = entity(1, 2, 3);
        t(a).setRotation(30f, 10f, 0f);
        t(a).scale.set(2, 2, 2);
        int b = entity(0, 1, 4);
        t(b).setRotation(-45f, 0f, 20f);
        int c = entity(2, 0, -1);
        t(c).setRotation(0f, 0f, 60f);
        t(c).scale.set(0.5f, 0.5f, 0.5f);
        transforms.setParent(b, a, false);
        transforms.setParent(c, b, false);

        Matrix4 expected = local(t(a)).mul(local(t(b))).mul(local(t(c)));
        assertMatrix(transforms.getWorldMatrix(c, new Matrix4()), expected);
        assertVector(transforms.getWorldPosition(c, out), expected.getTranslation(new Vector3()).x,
                expected.getTranslation(new Vector3()).y, expected.getTranslation(new Vector3()).z);
    }

    @Test
    void worldSettersRoundTrip() {
        int a = entity(5, 0, 0);
        t(a).setRotation(70f, 20f, 0f);
        t(a).scale.set(3, 3, 3);
        int b = entity(1, 1, 1);
        transforms.setParent(b, a, false);

        transforms.setWorldPosition(b, -4, 2, 9);
        assertVector(transforms.getWorldPosition(b, out), -4, 2, 9);

        Quaternion wanted = new Quaternion().setEulerAngles(15f, -30f, 5f);
        transforms.setWorldRotation(b, wanted);
        Quaternion actual = transforms.getWorldRotation(b, new Quaternion());
        assertThat(Math.abs(actual.dot(wanted))).isCloseTo(1f, within(EPS));
        assertVector(transforms.getWorldPosition(b, out), -4, 2, 9);
    }

    @Test
    void worldLookAtAimsAChildUnderARotatedParent() {
        int tank = entity(4, 0, 10);
        t(tank).setRotation(90f, 0f, 0f);
        int turret = entity(0, 1.2f, 0);
        transforms.setParent(turret, tank, false);

        transforms.lookAt(turret, 4, 1.2f, 20);

        assertVector(transforms.getWorldPosition(turret, out), 4, 1.2f, 10);
        assertVector(transforms.getWorldForward(turret, out), 0, 0, 1);
    }

    @Test
    void decompositionHandlesNonUniformScaleUnderRotation() {
        int a = entity(0, 0, 0);
        t(a).setRotation(90f, 0f, 0f);
        int b = entity(0, 0, 0);
        t(b).setRotation(0f, 0f, 30f);
        t(b).scale.set(1, 4, 2);
        transforms.setParent(b, a, false);
        Matrix4 world = transforms.getWorldMatrix(b, new Matrix4());

        Vector3 position = new Vector3();
        Quaternion rotation = new Quaternion();
        Vector3 scale = new Vector3();
        Transforms.decompose(world, position, rotation, scale);

        assertVector(scale, 1, 4, 2);
        assertMatrix(new Matrix4().set(position, rotation, scale), world);
    }

    // ------------------------------------------------------------------------------------------------
    // World integration
    // ------------------------------------------------------------------------------------------------

    @Test
    void destroyingAParentDestroysItsDescendants() {
        int a = entity(0, 0, 0);
        int b = entity(0, 0, 0);
        int c = entity(0, 0, 0);
        int sibling = entity(0, 0, 0);
        int unrelated = entity(0, 0, 0);
        transforms.setParent(b, a);
        transforms.setParent(c, b);
        transforms.setParent(sibling, a);
        Family family = world.family(Transform.class);

        world.destroy(a);

        assertThat(world.isAlive(a)).isFalse();
        assertThat(world.isAlive(b)).isFalse();
        assertThat(world.isAlive(c)).isFalse();
        assertThat(world.isAlive(sibling)).isFalse();
        assertThat(world.isAlive(unrelated)).isTrue();
        assertThat(family.size()).isEqualTo(1);
    }

    @Test
    void destroyingAMiddleEntityUnlinksItFromItsParent() {
        int a = entity(0, 0, 0);
        int b = entity(0, 0, 0);
        int c = entity(0, 0, 0);
        int d = entity(0, 0, 0);
        transforms.setParent(b, a);
        transforms.setParent(c, b);
        transforms.setParent(d, a);

        world.destroy(b);

        assertThat(world.isAlive(c)).isFalse();
        IntArray children = new IntArray();
        transforms.getChildren(a, children);
        assertThat(children.toArray()).containsExactly(d);
    }

    @Test
    void destroyQueuedInASystemCascadesAfterTheSystem() {
        int a = entity(0, 0, 0);
        int b = entity(0, 0, 0);
        transforms.setParent(b, a);
        world.tag(a, "doomed");
        List<Boolean> childAliveDuringSystem = new ArrayList<>();
        world.addSystem(new EntitySystem(Phase.UPDATE, world.family(Transform.class)) {
            @Override
            protected void process(int entity, float delta) {
                if (world().hasTag(entity, "doomed")) {
                    world().destroy(entity);
                    childAliveDuringSystem.add(world().isAlive(b));
                }
            }
        });

        world.runPhase(Phase.UPDATE, time);

        assertThat(childAliveDuringSystem).containsExactly(true);
        assertThat(world.isAlive(a)).isFalse();
        assertThat(world.isAlive(b)).isFalse();
    }

    @Test
    void removingAParentsTransformDetachesItsChildrenAtTheirWorldPlacement() {
        int parent = entity(10, 0, 0);
        t(parent).setRotation(90f, 0f, 0f);
        int child = entity(0, 0, 5);
        transforms.setParent(child, parent, false);
        int grandparent = entity(1, 0, 0);
        transforms.setParent(parent, grandparent, false);

        world.remove(parent, Transform.class);

        assertThat(world.isAlive(child)).isTrue();
        assertThat(transforms.getParent(child)).isEqualTo(World.NONE);
        assertVector(t(child).position, 16, 0, 0);
        assertThat(transforms.getChildCount(grandparent)).isZero();
    }

    @Test
    void replacingATransformKeepsTheHierarchy() {
        int parent = entity(0, 0, 0);
        int child = entity(0, 0, 0);
        int grandchild = entity(0, 0, 0);
        transforms.setParent(child, parent);
        transforms.setParent(grandchild, child);

        Transform replacement = new Transform();
        replacement.position.set(1, 2, 3);
        world.add(child, replacement);

        assertThat(t(child)).isSameAs(replacement);
        assertThat(transforms.getParent(child)).isEqualTo(parent);
        assertThat(transforms.getParent(grandchild)).isEqualTo(child);
        assertThat(transforms.getChildCount(child)).isEqualTo(1);
        assertVector(transforms.getWorldPosition(grandchild, out), 1, 2, 3);
    }

    @Test
    void oneTransformInstanceCannotBelongToTwoEntities() {
        int a = world.create();
        int b = world.create();
        Transform shared = world.add(a, new Transform());

        assertThatThrownBy(() -> world.add(b, shared))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("This Transform already belongs to " + World.describe(a))
                .hasMessageContaining("create a new Transform");
    }

    @Test
    void clearResetsTheHierarchy() {
        int a = entity(0, 0, 0);
        int b = entity(0, 0, 0);
        transforms.setParent(b, a);

        world.clear();
        int fresh = entity(0, 0, 0);

        assertThat(world.entityCount()).isEqualTo(1);
        assertThat(transforms.getParent(fresh)).isEqualTo(World.NONE);
        assertThat(transforms.getChildCount(fresh)).isZero();
    }

    // ------------------------------------------------------------------------------------------------
    // Render matrices
    // ------------------------------------------------------------------------------------------------

    @Test
    void renderMatricesBlendEveryLevelAndHandleChildrenCreatedFirst() {
        int child = entity(0, 0, 1);          // created before its parents
        int middle = entity(0, 1, 0);
        int root = entity(0, 0, 0);
        transforms.setParent(middle, root, false);
        transforms.setParent(child, middle, false);
        world.runPhase(Phase.FIXED, time);    // previous = current
        t(root).position.set(10, 0, 0);
        t(root).setRotation(90f, 0f, 0f);
        t(middle).scale.set(2, 2, 2);
        IntArray live = new IntArray();
        world.entities(live);

        for (float alpha : new float[] {0f, 0.5f, 1f}) {
            transforms.updateRenderMatrices(alpha, live);
            Matrix4 expected = transforms.getInterpolatedWorldMatrix(child, alpha, new Matrix4());
            assertMatrix(t(child).renderMatrix(), expected);
            Matrix4 manual = new Matrix4()
                    .set(t(root).getInterpolatedPosition(alpha, new Vector3()),
                            t(root).getInterpolatedRotation(alpha, new Quaternion()),
                            t(root).getInterpolatedScale(alpha, new Vector3()))
                    .mul(new Matrix4().set(t(middle).getInterpolatedPosition(alpha, new Vector3()),
                            t(middle).getInterpolatedRotation(alpha, new Quaternion()),
                            t(middle).getInterpolatedScale(alpha, new Vector3())))
                    .mul(local(t(child)));
            assertMatrix(t(child).renderMatrix(), manual);
        }
        assertMatrix(t(child).renderMatrix(), transforms.getWorldMatrix(child, new Matrix4()));
        assertVector(transforms.getInterpolatedWorldPosition(root, 0.5f, out), 5, 0, 0);
    }

    @Test
    void theRenderPhaseComputesRenderMatricesBeforeRenderSystems() {
        int e = entity(3, 0, 0);
        world.runPhase(Phase.FIXED, time);
        t(e).position.set(5, 0, 0);
        List<Float> seen = new ArrayList<>();
        world.addSystem(new EntitySystem(Phase.RENDER, world.family(Transform.class)) {
            @Override
            protected void process(int entity, float delta) {
                seen.add(world().get(entity, Transform.class).renderMatrix().val[Matrix4.M03]);
            }
        });

        world.runPhase(Phase.RENDER, time);  // a fresh TimeState has alpha 0

        assertThat(seen).containsExactly(3f);
    }

    @Test
    void aRotationEditedByHandIsNormalisedAndReportedOnce() {
        int e = entity(0, 0, 0);
        t(e).rotation.set(0f, 2f, 0f, 0f);
        int f = entity(0, 0, 0);
        t(f).rotation.set(0f, 0f, 3f, 0f);
        IntArray live = new IntArray();
        world.entities(live);

        transforms.updateRenderMatrices(1f, live);

        assertThat(t(e).rotation.len()).isCloseTo(1f, within(EPS));
        assertThat(t(f).rotation.len()).isCloseTo(1f, within(EPS));
        assertThat(warnings).hasSize(1);
        assertThat(warnings.get(0)).contains(World.describe(e)).contains("was not normalised");
    }

    // ------------------------------------------------------------------------------------------------
    // Allocation (desktop JVM only: the per-thread allocation counter is test code, not engine code)
    // ------------------------------------------------------------------------------------------------

    @Test
    void perFrameCallsDoNotAllocate() {
        com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        int p1 = entity(1, 0, 0);
        t(p1).setRotation(30f, 0f, 0f);
        int p2 = entity(0, 0, 4);
        int child = entity(0, 1, 0);
        int grandchild = entity(0, 0, 1);
        transforms.setParent(child, p1, false);
        transforms.setParent(grandchild, child, false);
        for (int i = 0; i < 200; i++) {
            entity(i, 0, i);
        }
        Matrix4 matrix = new Matrix4();
        Quaternion rotation = new Quaternion();
        IntArray children = new IntArray(8);
        Runnable frame = () -> {
            world.runPhase(Phase.FIXED, time);
            t(p1).rotate(Vector3.Y, 1f);
            transforms.setParent(child, transforms.getParent(child) == p1 ? p2 : p1);
            transforms.getWorldPosition(grandchild, out);
            transforms.getWorldRotation(grandchild, rotation);
            transforms.getWorldMatrix(grandchild, matrix);
            transforms.getWorldForward(grandchild, out);
            transforms.setWorldPosition(grandchild, 1, 2, 3);
            transforms.setWorldRotation(grandchild, rotation);
            transforms.lookAt(grandchild, 5, 0, 5);
            transforms.getInterpolatedWorldPosition(grandchild, 0.5f, out);
            transforms.getInterpolatedWorldMatrix(grandchild, 0.5f, matrix);
            children.clear();
            transforms.getChildren(p1, children);
            t(child).getForward(out);
            t(child).lookAt(3, 3, 3);
            world.runPhase(Phase.RENDER, time);
        };
        for (int i = 0; i < 20_000; i++) {   // warm up (JIT)
            frame.run();
        }
        long id = Thread.currentThread().getId();
        long before = threads.getThreadAllocatedBytes(id);
        for (int i = 0; i < 1_000; i++) {
            frame.run();
        }
        long allocated = threads.getThreadAllocatedBytes(id) - before;

        assertThat(allocated).as("bytes allocated over 1,000 frames").isZero();
    }
}
