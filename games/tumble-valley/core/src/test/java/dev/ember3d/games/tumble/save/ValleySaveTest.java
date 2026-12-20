package dev.ember3d.games.tumble.save;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.ember3d.save.SaveData;
import dev.ember3d.save.internal.FileSaveStore;
import dev.ember3d.save.internal.MemorySaveFiles;
import org.junit.jupiter.api.Test;

/** F3-093: the game's save writes and reads back, and says what is wrong with one it cannot continue. */
class ValleySaveTest {

    private final MemorySaveFiles files = new MemorySaveFiles();
    private final FileSaveStore store = new FileSaveStore(files, 3, 1, () -> 1_000L);

    private static ValleyState state(int generator) {
        SaveData flags = new SaveData();
        flags.set("valley.arena.open", true);
        SaveData arsenal = new SaveData();
        arsenal.set("held", "scatter");
        SaveData inventory = new SaveData();
        inventory.set("scrap", 14);
        SaveData stats = new SaveData();
        stats.set("upgrade.plating", 1);
        return new ValleyState(77L, generator, 1, 3, flags, 9, arsenal, inventory, stats, 4, 321.5f, false);
    }

    @Test
    void aSavedGameReadsBackAsItWasWritten() throws Exception {
        ValleySave saves = new ValleySave(store, 1, 1);
        assertEquals(ValleySave.Status.EMPTY, saves.check().status());
        assertTrue(saves.write(state(1)) > 0);
        ValleySave.Check check = saves.check();
        assertEquals(ValleySave.Status.OK, check.status());
        assertTrue(check.canContinue());
        assertEquals("Valley 77", check.summary());
        ValleyState back = saves.read();
        assertEquals(77L, back.seed());
        assertEquals(3, back.attempt());
        assertEquals(9, back.health());
        assertEquals(4, back.lastArea());
        assertEquals(321.5f, back.playSeconds(), 0.01f);
        assertTrue(back.flags().getBool("valley.arena.open", false));
        assertEquals("scatter", back.arsenal().getString("held", null));
        assertEquals(14, back.inventory().getInt("scrap", 0));
        assertEquals(1, back.stats().getInt("upgrade.plating", 0));
    }

    @Test
    void aSaveOfAnotherGeneratorIsNotContinuedAndIsSetAside() throws Exception {
        new ValleySave(store, 1, 1).write(state(1));
        ValleySave newer = new ValleySave(store, 2, 1);
        ValleySave.Check check = newer.check();
        assertEquals(ValleySave.Status.OLD_VERSION, check.status());
        assertTrue(!check.canContinue());
        assertThrows(SaveVersionException.class, newer::read);
        int was = newer.slot();
        newer.setAside();
        assertNotEquals(was, newer.slot());
        assertEquals(ValleySave.Status.EMPTY, newer.check().status());
        assertEquals(newer.slot(), new ValleySave(store, 2, 1).slot(), "the next game keeps to the new slot");
        assertTrue(store.load(was).ok(), "the old save is kept as it was");
    }

    @Test
    void aDamagedSaveIsReportedNotThrown() {
        ValleySave saves = new ValleySave(store, 1, 1);
        saves.write(state(1));
        files.write("slot" + saves.slot() + ".json", "{ not json");
        files.write("slot" + saves.slot() + ".json.bak", "{ not json either");
        ValleySave.Check check = saves.check();
        assertEquals(ValleySave.Status.DAMAGED, check.status());
        assertThrows(IllegalStateException.class, saves::read);
    }

    @Test
    void aVictoryIsInTheSummary() {
        ValleySave saves = new ValleySave(store, 1, 1);
        ValleyState s = state(1);
        saves.write(new ValleyState(s.seed(), s.generator(), s.ground(), s.attempt(), s.flags(), s.health(),
                s.arsenal(), s.inventory(), s.stats(), s.lastArea(), s.playSeconds(), true));
        assertEquals("Valley 77, the Foreman beaten", saves.check().summary());
    }
}
