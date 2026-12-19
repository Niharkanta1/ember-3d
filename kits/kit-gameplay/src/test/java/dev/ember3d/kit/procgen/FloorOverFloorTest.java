package dev.ember3d.kit.procgen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import org.junit.jupiter.api.Test;

/** Places with a floor above another are refused (F3-086, criterion 3). */
class FloorOverFloorTest {

    private final FloorCheck floors = new FloorCheck(-10f, -10f, 20f, 20f).addFloor(-10f, -10f, 10f, 10f, 0f);

    private void box(float x, float y, float z, float hx, float hy, float hz) {
        floors.addBox(new Vector3(x, y, z), new Vector3(hx, hy, hz), null);
    }

    @Test
    void aBridgeThatCanBeWalkedUnderIsRefusedWithThePlaceAndTheCells() {
        box(0f, 2.75f, 0f, 5f, 0.25f, 1f);
        assertThat(floors.problems()).hasSize(1);
        assertThatThrownBy(() -> floors.check("place.bridge")).isInstanceOf(ProcgenException.class)
                .hasMessageContaining("\"place.bridge\"")
                .hasMessageContaining("a floor at 3.00 m lies above one at 0.00 m over 80 cells: (-4.75, -0.75)");
    }

    @Test
    void solidBlocksRampsCratesAndTerracesAreFine() {
        box(-5f, 1.5f, -5f, 3f, 1.5f, 3f);   // a block of 3 m: nobody stands inside it
        box(5f, 0.5f, 5f, 0.5f, 0.5f, 0.5f);   // a crate
        box(5f, 2.0f, -5f, 2f, 0.5f, 2f);   // 1.5 m over the floor: no room to walk under it
        // a ramp of 3 m over 8 m beside the block, lying on the floor
        float angle = (float) Math.toDegrees(Math.atan2(3, 8));
        floors.addBox(new Vector3(2f, 1.3f, 0f), new Vector3(4.2f, 0.2f, 1f), new Quaternion(Vector3.Z, -angle));
        // and what fills the room under its upper half
        box(0f, 0.6f, 0f, 2f, 0.6f, 1f);
        assertThatCode(() -> floors.check("place.camp")).doesNotThrowAnyException();
    }

    @Test
    void oneCellIsLetBeTwoBesideEachOtherAreNot() {
        box(0.25f, 2.75f, 0.25f, 0.2f, 0.25f, 0.2f);
        box(4.25f, 2.75f, 0.25f, 0.2f, 0.25f, 0.2f);
        assertThat(floors.problems()).isEmpty();
        box(4.75f, 2.75f, 0.25f, 0.2f, 0.25f, 0.2f);
        assertThat(floors.problems()).hasSize(1).first().asString().contains("over 2 cells");
    }

    @Test
    void aSteepRoofIsNoFloorAndATurnedOneIsFoundWhereItLies() {
        floors.addBox(new Vector3(0f, 4f, 0f), new Vector3(4f, 0.1f, 1f), new Quaternion(Vector3.Z, 60f));
        assertThat(floors.problems()).isEmpty();
        floors.addBox(new Vector3(0f, 4f, 0f), new Vector3(4f, 0.1f, 0.6f), new Quaternion(Vector3.Y, 90f));
        assertThat(floors.problems()).hasSize(1).first().asString().contains("(-0.25, -3.75)");
    }

    @Test
    void sizesOutOfRangeAreRefused() {
        assertThatThrownBy(() -> new FloorCheck(0f, 0f, 0f, 5f)).isInstanceOf(IllegalArgumentException.class);
    }
}
