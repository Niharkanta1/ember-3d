package dev.ember3d.games.shooter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.ember3d.save.SaveData;
import dev.ember3d.save.SaveStore;
import dev.ember3d.save.SlotState;
import dev.ember3d.save.internal.FileSaveStore;
import dev.ember3d.save.internal.MemorySaveFiles;
import org.junit.jupiter.api.Test;

/** RunSave (F3-044): the three slots, written, read and deleted one by one; damaged slots; the title's labels. */
class RunSaveTest {

    final MemorySaveFiles files = new MemorySaveFiles();
    final SaveStore saves = new FileSaveStore(files, ShooterGame.SLOTS, 1, () -> 1_000L);

    @Test
    void aSlotIsWrittenReadAndDeletedWithoutTouchingTheOthers() {
        HeadlessRun run = new HeadlessRun(48211, null);
        int bytes = RunSave.write(saves, 2, run.state, run.flags, 1, -1, 9, 370f, run.carry());
        assertThat(bytes).isPositive();
        assertThat(files.exists("slot1.json")).as("slot 2 is the store's index 1").isTrue();

        RunSave.Slot two = RunSave.read(saves, 2);
        assertThat(two.filled()).isTrue();
        assertThat(two.index()).isEqualTo(2);
        assertThat(two.summary()).isEqualTo("Seed 48211, 9 rooms");
        assertThat(two.describe()).isEqualTo("Seed 48211, 9 rooms, 6 min");
        assertThat(two.data().getInt(RunSave.SECTOR_X, 0)).isEqualTo(1);
        assertThat(two.data().getInt(RunSave.SECTOR_Z, 0)).isEqualTo(-1);
        assertThat(RunSave.read(saves, 1).state()).isEqualTo(SlotState.EMPTY);
        assertThat(RunSave.read(saves, 3).state()).isEqualTo(SlotState.EMPTY);

        RunSave.write(saves, 3, run.state, run.flags, 0, 0, 1, 10f, null);
        assertThat(RunSave.read(saves, 3).summary()).isEqualTo("Seed 48211, 1 room");
        assertThat(RunSave.delete(saves, 2)).isTrue();
        assertThat(RunSave.read(saves, 2).state()).isEqualTo(SlotState.EMPTY);
    }

    /** Saving while playing (F3-176): over the next frames, and never after a save made at once. */
    @Test
    void aSaveForLaterIsWrittenOverTheNextFramesAndDoesNotReplaceANewerOne() {
        HeadlessRun run = new HeadlessRun(48211, null);
        FileSaveStore store = (FileSaveStore) saves;
        RunSave.writeLater(saves, 2, run.state, run.flags, 0, 0, 4, 60f, run.carry());
        assertThat(files.exists("slot1.json")).as("not in the same frame").isFalse();
        for (int frame = 0; frame < 3; frame++) {
            store.update();
        }
        assertThat(files.exists("slot1.json")).isTrue();
        assertThat(RunSave.read(saves, 2).summary()).isEqualTo("Seed 48211, 4 rooms");

        RunSave.writeLater(saves, 2, run.state, run.flags, 0, 0, 5, 60f, run.carry());
        RunSave.write(saves, 2, run.state, run.flags, 0, 0, 6, 60f, run.carry());   // the pause menu
        for (int frame = 0; frame < 3; frame++) {
            store.update();
        }
        assertThat(RunSave.read(saves, 2).summary()).isEqualTo("Seed 48211, 6 rooms");
    }

    @Test
    void aDamagedSlotHasNoDataAndCanBeDeleted() {
        files.write("slot0.json", "{ not json");
        RunSave.Slot one = RunSave.read(saves, 1);
        assertThat(one.state()).isEqualTo(SlotState.DAMAGED);
        assertThat(one.data()).isNull();
        assertThat(one.filled()).isFalse();
        assertThat(TitleScene.slotLabel(one)).isEqualTo("Slot 1:  Damaged save");
        RunSave.delete(saves, 1);
        assertThat(RunSave.read(saves, 1).state()).isEqualTo(SlotState.EMPTY);
    }

    @Test
    void theTitleSaysWhatEachSlotHolds() {
        assertThat(TitleScene.slotLabel(new RunSave.Slot(1, SlotState.EMPTY, null, "", 0f)))
                .isEqualTo("Slot 1:  New world");
        assertThat(TitleScene.slotLabel(new RunSave.Slot(3, SlotState.OK, new SaveData(), "Seed 7, 2 rooms", 20f)))
                .isEqualTo("Slot 3:  Continue  (Seed 7, 2 rooms, under 1 min)");
        assertThat(TitleScene.slotLabel(new RunSave.Slot(2, SlotState.TOO_NEW, null, "", 0f)))
                .isEqualTo("Slot 2:  Saved by a newer version");
    }

    @Test
    void slotsOutsideOneToThreeAreRefused() {
        assertThatThrownBy(() -> RunSave.read(saves, 0)).hasMessageContaining("slot must be 1 to 3 (was 0)");
        assertThatThrownBy(() -> RunSave.delete(saves, 4)).hasMessageContaining("slot must be 1 to 3 (was 4)");
    }
}
