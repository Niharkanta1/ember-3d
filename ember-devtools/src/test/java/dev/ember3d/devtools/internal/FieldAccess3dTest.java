package dev.ember3d.devtools.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.ObjectMap;
import dev.ember3d.devtools.internal.FieldAccess.FieldView;
import dev.ember3d.devtools.internal.FieldAccess.Kind;
import dev.ember3d.ecs.EntityRef;
import dev.ember3d.ecs.Transform;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The inspector's 3D field kinds (F3-006): Vector3 and Quaternion in place, the read-only kinds. */
class FieldAccess3dTest {

    public static final class Kitchen {
        public final Vector3 v = new Vector3();
        public Vector3 replaceable = new Vector3();
        public final Quaternion facing = new Quaternion();
        public float[] samples = {1f, 2f};
        public EntityRef target;
        public final ObjectMap<String, String> tags = new ObjectMap<>();
    }

    static Map<String, FieldView> fields(Object component) {
        Map<String, FieldView> out = new LinkedHashMap<>();
        for (FieldView f : FieldAccess.fields(component, null)) {
            out.put(f.name(), f);
        }
        return out;
    }

    @Test
    void vector3AndQuaternionAreEditedInPlaceEvenWhenFinal() {
        Kitchen k = new Kitchen();
        Map<String, FieldView> f = fields(k);

        assertThat(f.get("v").kind()).isEqualTo(Kind.VECTOR3);
        assertThat(f.get("v").editable()).isTrue();
        assertThat(f.get("replaceable").editable()).isTrue();
        assertThat(f.get("facing").kind()).isEqualTo(Kind.QUATERNION);
        assertThat(f.get("facing").editable()).isTrue();

        ((Vector3) f.get("v").get(k)).set(1f, 2f, 3f);
        assertThat(k.v).isEqualTo(new Vector3(1f, 2f, 3f));
    }

    @Test
    void theInspectorsEulerRoundTripKeepsTheRotation() {
        Transform t = new Transform();
        FieldView rotation = fields(t).get("rotation");
        assertThat(rotation.kind()).isEqualTo(Kind.QUATERNION);
        assertThat(fields(t).get("position").kind()).isEqualTo(Kind.VECTOR3);

        // What the inspector does: show yaw, pitch and roll, then write them back.
        Quaternion q = (Quaternion) rotation.get(t);
        q.setEulerAngles(-45f, 30f, 10f);
        float yaw = q.getYaw();
        float pitch = q.getPitch();
        float roll = q.getRoll();
        q.setEulerAngles(yaw + 90f, pitch, roll);

        assertThat(yaw).isCloseTo(-45f, within(0.01f));
        assertThat(pitch).isCloseTo(30f, within(0.01f));
        assertThat(roll).isCloseTo(10f, within(0.01f));
        assertThat(t.rotation.getYaw()).isCloseTo(45f, within(0.01f));
        assertThat(t.rotation.getPitch()).isCloseTo(30f, within(0.01f));
        assertThat(t.rotation.getRoll()).isCloseTo(10f, within(0.01f));
    }

    @Test
    void arraysEntityReferencesAndMapsAreReadOnly() {
        Map<String, FieldView> f = fields(new Kitchen());

        for (String name : new String[] {"samples", "target", "tags"}) {
            assertThat(f.get(name).kind()).as(name).isEqualTo(Kind.OTHER);
            assertThat(f.get(name).editable()).as(name).isFalse();
        }
    }
}
