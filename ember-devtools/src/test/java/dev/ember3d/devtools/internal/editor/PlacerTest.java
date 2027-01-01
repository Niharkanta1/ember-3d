package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.GdxNativesLoader;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Resting, sliding and snapping (F3-169). The floor is at y = 0, a wall at x = 5. */
class PlacerTest {

    private static final Quaternion STRAIGHT = new Quaternion();
    private static final Contacts.Solid FLOOR = ContactsTest.box(1, 0f, -0.5f, 0f, 40f, 1f, 40f, STRAIGHT);
    private static final Contacts.Solid WALL = ContactsTest.box(2, 5.5f, 5f, 0f, 1f, 10f, 40f, STRAIGHT);
    private static final Placer.Options PLAIN = new Placer.Options(0f, 0f, false, false, false);
    private static final Placer.Options NEAR = new Placer.Options(0f, 0.25f, false, false, false);
    private static final Placer.Track ALONG_X = new Placer.Track(new Vector3(1f, 0f, 0f), false);
    private static final Placer.Track ON_FLOOR = new Placer.Track(new Vector3(0f, 1f, 0f), true);
    private static final Vector3 UP = new Vector3(0f, 1f, 0f);

    @BeforeAll
    static void natives() {
        GdxNativesLoader.load();
    }

    private static Placer crate(float x, float y, float z, Contacts.Solid... solids) {
        return new Placer(ContactsTest.shape(1f, 1f, 1f, STRAIGHT), new Contacts(List.of(solids)),
                new Vector3(x, y, z), STRAIGHT, false);
    }

    private static void at(Placer.Result result, float x, float y, float z) {
        assertThat(result.at().epsilonEquals(x, y, z, 1e-3f)).as(result.at().toString()).isTrue();
    }

    @Test
    void theWorkedExample() {
        Placer.Result result = crate(0f, 3f, 0f, FLOOR, WALL).rest(new Vector3(4.8f, 0f, 2f), UP, PLAIN);
        at(result, 4.5f, 0.5f, 2f);
        assertThat(result.fits()).isTrue();
    }

    @Test
    void itRestsOnFloorsWallsCeilingsAndSlopesWhereverItsPlaceIs() {
        Contacts.Solid ceiling = ContactsTest.box(3, 0f, 4.5f, 0f, 9f, 1f, 9f, STRAIGHT);
        Quaternion lean = new Quaternion(new Vector3(0f, 0f, 1f), 30f);
        Contacts.Solid slope = ContactsTest.box(4, -12f, 0f, 0f, 6f, 2f, 6f, lean);
        BoundingBox unit = new BoundingBox(new Vector3(-0.5f, -0.5f, -0.5f), new Vector3(0.5f, 0.5f, 0.5f));
        for (Vector3 middle : List.of(new Vector3(0f, 0.5f, 0f), new Vector3(), new Vector3(3f, 0f, 1f))) {
            SolidShape shape = new SolidShape(List.of(SolidShape.Box.of(unit, new Matrix4().setToTranslation(middle),
                    Vector3.Zero)));
            Contacts contacts = new Contacts(List.of(FLOOR, WALL, ceiling, slope));
            Placer placer = new Placer(shape, contacts, new Vector3(0f, 2f, 0f), STRAIGHT, false);
            Vector3 n = lean.transform(new Vector3(0f, 1f, 0f));
            Vector3 onSlope = new Vector3(-12f, 0f, 0f).add(n);
            Vector3[][] surfaces = {{new Vector3(1f, 0f, 1f), UP}, {new Vector3(5f, 2f, 7f), new Vector3(-1f, 0f, 0f)},
                {new Vector3(1f, 4f, 1f), new Vector3(0f, -1f, 0f)}, {onSlope, n}};
            for (Vector3[] surface : surfaces) {
                Placer.Result r = placer.rest(surface[0], surface[1], PLAIN);
                assertThat(r.fits()).isTrue();
                assertThat(contacts.overlaps(shape, r.at(), Contacts.SKIN)).isFalse();
                Vector3 nearer = new Vector3(r.at()).mulAdd(surface[1], -0.003f);
                assertThat(contacts.overlaps(shape, nearer, Contacts.SKIN)).as("touches it").isTrue();
            }
        }
    }

    @Test
    void withoutRoomItStaysWhereItWas() {
        Contacts.Solid low = ContactsTest.box(3, 0f, 1.7f, 0f, 20f, 2f, 20f, STRAIGHT);
        Placer placer = crate(0f, 9f, 0f, FLOOR, low);
        Placer.Result result = placer.rest(new Vector3(1f, 0f, 1f), UP, PLAIN);
        assertThat(result.fits()).isFalse();
        at(result, 0f, 9f, 0f);
    }

    @Test
    void anAxisWaitsAtTheWallAndAPlaneSlides() {
        Placer placer = crate(0f, 0.5f, 0f, FLOOR, WALL);
        at(placer.move(new Vector3(9f, 0.5f, 0f), ALONG_X, PLAIN), 4.5f, 0.5f, 0f);
        at(placer.move(new Vector3(9f, 0.5f, 0f), ALONG_X, PLAIN), 4.5f, 0.5f, 0f);
        at(placer.move(new Vector3(9f, 0.5f, 3f), ON_FLOOR, PLAIN), 4.5f, 0.5f, 3f);
        at(placer.move(new Vector3(2f, 0.5f, 3f), ON_FLOOR, PLAIN), 2f, 0.5f, 3f);
        at(placer.move(new Vector3(9f, 0.5f, 3f), ALONG_X, new Placer.Options(0f, 0f, true, false, false)), 9f, 0.5f,
                3f);
    }

    @Test
    void itStopsInACornerThatIsNotSquare() {
        Contacts.Solid second = ContactsTest.box(3, 3f, 1f, 3f, 10f, 4f, 0.2f, new Quaternion(Vector3.Y, 30f));
        Contacts contacts = new Contacts(List.of(FLOOR, WALL, second));
        Placer placer = crate(0f, 0.5f, 0f, FLOOR, WALL, second);
        for (int i = 1; i < 60; i++) {
            Placer.Result r = placer.move(new Vector3(i * 0.2f, 0.5f, i * 0.15f), ON_FLOOR, NEAR);
            assertThat(contacts.overlaps(placer.shape(), r.at(), Contacts.SKIN)).as("step " + i).isFalse();
            assertThat(r.at().x).isLessThan(4.501f);
        }
    }

    @Test
    void itSnapsFlushAndInLineAndShowsIt() {
        Contacts.Solid other = ContactsTest.box(3, 0f, 0.5f, 0f, 1f, 1f, 1f, STRAIGHT);
        Placer.Result result = crate(3f, 0.5f, 0f, FLOOR, other).move(new Vector3(1.2f, 0.5f, 0.07f), ON_FLOOR, NEAR);
        at(result, 1f, 0.5f, 0f);
        assertThat(result.guides()).isNotEmpty();
        at(crate(3f, 0.5f, 0f, FLOOR, other).move(new Vector3(1.3f, 0.5f, 0.07f), ON_FLOOR, NEAR), 1.3f, 0.5f, 0.07f);
        // A small one beside it: front with front, middle with middle, back with back.
        for (float z : new float[] {0.25f, 0f, -0.25f}) {
            Placer small = new Placer(ContactsTest.shape(0.5f, 0.5f, 0.5f, STRAIGHT),
                    new Contacts(List.of(FLOOR, other)), new Vector3(3f, 0.25f, 0f), STRAIGHT, false);
            at(small.move(new Vector3(0.8f, 0.25f, z + 0.04f), ON_FLOOR, NEAR), 0.75f, 0.25f, z);
        }
        // Up and down: top with top.
        Placer hanging = new Placer(ContactsTest.shape(0.5f, 0.5f, 0.5f, STRAIGHT), new Contacts(List.of(other)),
                new Vector3(0.75f, 3f, 0f), STRAIGHT, false);
        at(hanging.move(new Vector3(0.75f, 0.79f, 0f), new Placer.Track(UP, false), NEAR), 0.75f, 0.75f, 0f);
    }

    @Test
    void turnedCratesStandSideBySide() {
        Quaternion turn = new Quaternion(Vector3.Y, 30f);
        Contacts.Solid other = ContactsTest.box(3, 0f, 0.5f, 0f, 1f, 1f, 1f, turn);
        Placer placer = new Placer(ContactsTest.shape(1f, 1f, 1f, turn), new Contacts(List.of(FLOOR, other)),
                new Vector3(4f, 0.5f, 0f), turn, false);
        Vector3 beside = turn.transform(new Vector3(1.1f, 0f, 0.05f));
        Placer.Result result = placer.move(beside.add(0f, 0.5f, 0f), ON_FLOOR, NEAR);
        Vector3 right = turn.transform(new Vector3(1f, 0f, 0f));
        at(result, right.x, 0.5f, right.z);
    }

    @Test
    void stepsCountUntilSomethingIsTouched() {
        Placer.Options steps = new Placer.Options(0.5f, 0.25f, false, false, false);
        at(crate(0f, 3f, 0f, FLOOR, WALL).rest(new Vector3(1.6f, 0f, 2.2f), UP, steps), 1.5f, 0.5f, 2f);
        at(crate(0f, 3f, 0f, FLOOR, WALL).rest(new Vector3(4.9f, 0f, 2.2f), UP, steps), 4.5f, 0.5f, 2f);
    }

    @Test
    void aCopyComesOutOfWhatItWasCopiedFrom() {
        Contacts.Solid original = ContactsTest.box(3, 0f, 0.5f, 0f, 1f, 1f, 1f, STRAIGHT);
        Placer copy = new Placer(ContactsTest.shape(1f, 1f, 1f, STRAIGHT), new Contacts(List.of(FLOOR, original)),
                new Vector3(0f, 0.5f, 0f), STRAIGHT, true);
        at(copy.move(new Vector3(0.2f, 0.5f, 0f), ALONG_X, NEAR), 1f, 0.5f, 0f);
        at(copy.move(new Vector3(2f, 0.5f, 0f), ALONG_X, NEAR), 2f, 0.5f, 0f);
    }

    @Test
    void aPictureTurnsItsBackToTheWall() {
        SolidShape picture = ContactsTest.shape(1f, 0.6f, 0.05f, STRAIGHT);
        Placer placer = new Placer(picture, new Contacts(List.of(FLOOR, WALL)), new Vector3(), STRAIGHT, false);
        Placer.Result r = placer.rest(new Vector3(5f, 2f, 1f), new Vector3(-1f, 0f, 0f),
                new Placer.Options(0f, 0f, false, false, true));
        at(r, 4.975f, 2f, 1f);
        assertThat(r.turn().transform(new Vector3(0f, 0f, 1f)).epsilonEquals(-1f, 0f, 0f, 1e-4f)).isTrue();
    }

    @Test
    void itIsPushedToTheNextThingAndFallsOnANarrowPost() {
        Contacts.Solid post = ContactsTest.box(3, 0.4f, 0.5f, 0.3f, 0.05f, 1f, 0.05f, STRAIGHT);
        at(crate(0f, 5f, 0f, FLOOR, WALL, post).fall(), 0f, 1.5f, 0f);
        at(crate(0f, 5f, 0f, FLOOR, WALL).push(new Vector3(1f, 0f, 0f), true), 4.5f, 5f, 0f);
        assertThat(crate(0f, 5f, 0f, FLOOR, WALL).push(new Vector3(0f, 0f, 1f), true)).isNull();
        at(crate(0f, 0.2f, 0f, FLOOR).fall(), 0f, 0.5f, 0f);   // it stood in the floor
    }
}
