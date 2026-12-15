package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Undo and redo (F3-055). */
class EditHistoryTest {

    private int value;
    private final EditHistory history = new EditHistory(3);

    private final class Add implements Edit {
        final int amount;

        Add(int amount) {
            this.amount = amount;
        }

        @Override
        public void apply() {
            value += amount;
        }

        @Override
        public void revert() {
            value -= amount;
        }

        @Override
        public String label() {
            return "Add " + amount;
        }
    }

    @Test
    void runsUndoesAndRedoesInOrder() {
        assertThat(history.undo()).isFalse();
        assertThat(history.redo()).isFalse();
        history.run(new Add(1));
        history.run(new Add(10));
        assertThat(value).isEqualTo(11);
        assertThat(history.undoLabel()).isEqualTo("Add 10");

        assertThat(history.undo()).isTrue();
        assertThat(value).isEqualTo(1);
        assertThat(history.changesSinceOpen()).isEqualTo(1);
        assertThat(history.redoLabel()).isEqualTo("Add 10");
        assertThat(history.redo()).isTrue();
        assertThat(value).isEqualTo(11);
        assertThat(history.redoLabel()).isNull();
    }

    @Test
    void recordDoesNotApplyAgain() {
        value = 5;
        history.record(new Add(5));
        assertThat(value).isEqualTo(5);
        history.undo();
        assertThat(value).isZero();
    }

    @Test
    void aNewEditForgetsWhatCouldBeRedone() {
        history.run(new Add(1));
        history.undo();
        history.run(new Add(100));
        assertThat(history.redo()).isFalse();
        assertThat(value).isEqualTo(100);
    }

    @Test
    void editsBeyondTheLimitStayCountedAsChanges() {
        for (int i = 0; i < 5; i++) {
            history.run(new Add(1));
        }
        assertThat(history.changesSinceOpen()).isEqualTo(5);
        while (history.undo()) {
            // take back all it remembers
        }
        assertThat(value).isEqualTo(2);
        assertThat(history.changesSinceOpen()).as("two can no longer be undone").isEqualTo(2);
        history.clear();
        assertThat(history.changesSinceOpen()).isZero();
    }
}
