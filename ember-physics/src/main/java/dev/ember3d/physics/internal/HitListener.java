package dev.ember3d.physics.internal;

import com.badlogic.gdx.math.Vector3;
import java.util.Arrays;
import jolt.math.Vec3;
import jolt.physics.body.Body;
import jolt.physics.collision.ContactListener;
import jolt.physics.collision.ContactListenerEm;
import jolt.physics.collision.ContactManifold;
import jolt.physics.collision.ContactSettings;

/**
 * Notes the hits of the bodies that ask for them while the scene steps (F3-061). The library calls it in the middle of
 * its work, so it only writes numbers; {@link PhysicsScene} hands them out afterwards. Of the contacts of one pair in
 * a step the fastest is kept.
 */
final class HitListener {

    /**
     * The one listener the library gets, for all scenes: it never lets go of a listener's Java object, so one per scene
     * would keep every scene's arrays for good.
     */
    private static final class Library extends ContactListenerEm {
        HitListener now;

        @Override
        protected void OnContactAdded(Body one, Body two, ContactManifold contact, ContactSettings settings) {
            if (now != null) {
                now.added(one, two, contact);
            }
        }
    }

    private static Library library;

    /** Numbers per hit: the point, the normal from the first body to the second, and the speed. */
    static final int NUMBERS = 7;

    /** By body index: the speed from which its hits count, or 0. */
    private final float[] from;
    /** By body index: whether it is a ball, whose spin moves no part of its surface towards what it touches. */
    private final boolean[] round;
    /** By body index: its last hit of this step as first body, plus 1. */
    private final int[] last;
    private int[] first = new int[32];
    private int[] second = new int[32];
    /** The hit of the same first body before this one, plus 1. */
    private int[] before = new int[32];
    float[] numbers = new float[32 * NUMBERS];
    int count;
    private Throwable failure;
    private final Vector3 point = new Vector3();
    private final Vector3 normal = new Vector3();
    private final Vector3 arm = new Vector3();
    private final Vector3 spin = new Vector3();

    HitListener(int maxBodies) {
        from = new float[maxBodies];
        last = new int[maxBodies];
        round = new boolean[maxBodies];
    }

    /** What to give to the library; the library must be loaded. */
    static ContactListener library() {
        if (library == null) {
            library = new Library();
        }
        return library;
    }

    /** Before a step of this scene. */
    void begin() {
        clear();
        if (library != null) {
            library.now = this;
        }
    }

    /** After it. Throws what went wrong during the step, which may not be thrown through the library. */
    void end() {
        if (library != null) {
            library.now = null;
        }
        Throwable t = failure;
        if (t != null) {
            failure = null;
            throw new IllegalStateException("Noting the hits of a step failed", t);
        }
    }

    void round(int body, boolean ball) {
        round[body] = ball;
    }

    void ask(int body, float speed) {
        from[body] = speed;
    }

    float asked(int body) {
        return from[body];
    }

    int first(int hit) {
        return first[hit];
    }

    int second(int hit) {
        return second[hit];
    }

    /** Forgets the hits of the step before. */
    private void clear() {
        for (int i = 0; i < count; i++) {
            last[first[i]] = 0;
        }
        count = 0;
    }

    private void added(Body one, Body two, ContactManifold contact) {
        try {
            int a = one.GetID().GetIndex();
            int b = two.GetID().GetIndex();
            float least = from[a] == 0f ? from[b] : from[b] == 0f ? from[a] : Math.min(from[a], from[b]);
            if (least > 0f) {
                note(a, b, one, two, contact, least);
            }
        } catch (RuntimeException | Error e) {
            failure = e;
        }
    }

    private void note(int a, int b, Body one, Body two, ContactManifold contact, float least) {
        Vec3 n = contact.get_mWorldSpaceNormal();
        normal.set(n.GetX(), n.GetY(), n.GetZ());
        int points = contact.get_mRelativeContactPointsOn1().size();
        point.setZero();
        for (int i = 0; i < points; i++) {
            Vec3 p = contact.GetWorldSpaceContactPointOn1(i);
            point.add(p.GetX(), p.GetY(), p.GetZ());
        }
        point.scl(1f / Math.max(1, points));
        float speed = speed(one, a) - speed(two, b);
        if (!(speed >= least)) {
            return;
        }
        int hit = last[a] - 1;
        while (hit >= 0 && second[hit] != b) {
            hit = before[hit] - 1;
        }
        if (hit < 0) {
            hit = count++;
            if (hit == first.length) {
                first = Arrays.copyOf(first, 2 * hit);
                second = Arrays.copyOf(second, 2 * hit);
                before = Arrays.copyOf(before, 2 * hit);
                numbers = Arrays.copyOf(numbers, 2 * hit * NUMBERS);
            }
            first[hit] = a;
            second[hit] = b;
            before[hit] = last[a];
            last[a] = hit + 1;
        } else if (numbers[hit * NUMBERS + 6] >= speed) {
            return;
        }
        int at = hit * NUMBERS;
        numbers[at] = point.x;
        numbers[at + 1] = point.y;
        numbers[at + 2] = point.z;
        numbers[at + 3] = normal.x;
        numbers[at + 4] = normal.y;
        numbers[at + 5] = normal.z;
        numbers[at + 6] = speed;
    }

    /** How fast the body's part at {@link #point} moves along {@link #normal}. */
    private float speed(Body body, int index) {
        if (body.IsStatic()) {
            return 0f;
        }
        Vec3 v = body.GetLinearVelocity();
        float straight = normal.dot(v.GetX(), v.GetY(), v.GetZ());
        if (round[index]) {
            return straight;
        }
        Vec3 centre = body.GetCenterOfMassPosition();
        arm.set(point).sub(centre.GetX(), centre.GetY(), centre.GetZ());
        Vec3 w = body.GetAngularVelocity();
        return straight + spin.set(w.GetX(), w.GetY(), w.GetZ()).crs(arm).dot(normal);
    }
}
