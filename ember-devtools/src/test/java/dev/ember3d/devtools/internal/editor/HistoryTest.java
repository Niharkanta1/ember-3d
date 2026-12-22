package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** Steps of a document and the limits on them (F3-103); {@link EditHistoryTest} has the basics. */
class HistoryTest {

    private final MapDocument map = new MapDocument("map.yard", MapDocumentTest.json(MapDocumentTest.YARD));

    private void move(float x) {
        map.change(map.stepStart().with(map.stepStart().items().get(0).withNumbers("position", x, 0f, 0f)));
    }

    @Test
    void aDragOfAHundredFramesIsOneStep() {
        map.beginStep("Move crate-1");
        for (int i = 1; i <= 100; i++) {
            move(2f + i * 0.1f);
        }
        assertThat(map.unsaved()).as("in the middle of it").isTrue();
        map.endStep();
        assertThat(map.history.changesSinceOpen()).isEqualTo(1);
        assertThat(map.history.undoLabel()).isEqualTo("Move crate-1");
        map.history.undo();
        assertThat(map.text().get()).isEqualTo(MapDocumentTest.YARD);
        assertThat(map.unsaved()).isFalse();
    }

    @Test
    void aDragBackToTheStartIsNoStep() {
        map.beginStep("Move crate-1");
        move(5f);
        move(2f);
        map.endStep();
        assertThat(map.history.changesSinceOpen()).isZero();
        assertThat(map.unsaved()).isFalse();
    }

    @Test
    void changesNeedAStep() {
        assertThatThrownBy(map::endStep).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> map.change(map.state())).isInstanceOf(IllegalStateException.class);
        map.beginStep("One");
        assertThatThrownBy(() -> map.beginStep("Two")).hasMessageContaining("One");
        assertThatThrownBy(() -> map.perform(map.edit(map.state(), map.state().withBase(null), "Base")))
                .hasMessageContaining("One");
    }

    /** An edit that only has a size. */
    private record Big(long bytes) implements Edit {
        @Override
        public void apply() {
        }

        @Override
        public void revert() {
        }

        @Override
        public String label() {
            return "Big";
        }
    }

    @Test
    void theOldestStepOfAllDocumentsGoesFirst() {
        UndoMemory memory = new UndoMemory(100);
        EditHistory a = new EditHistory(200);
        EditHistory b = new EditHistory(200);
        a.share(memory);
        b.share(memory);
        a.run(new Big(40));
        b.run(new Big(40));
        a.run(new Big(20));
        assertThat(a.bytes() + b.bytes()).isEqualTo(100);
        b.run(new Big(30));
        assertThat(a.bytes()).as("its first step went").isEqualTo(20);
        assertThat(b.bytes()).isEqualTo(70);
        assertThat(a.unsaved()).isTrue();
        assertThat(a.undo()).isTrue();
        assertThat(a.undo()).isFalse();
        assertThat(a.unsaved()).as("the step that went cannot be undone").isTrue();
        b.run(new Big(500));
        assertThat(b.bytes()).as("the newest step always stays").isEqualTo(500);
        assertThat(a.bytes()).isZero();
        assertThat(b.undo()).isTrue();
    }

    @Test
    void aDocumentHasTwoHundredSteps() {
        for (int i = 0; i < 250; i++) {
            map.beginStep("Move");
            move(10f + i);
            map.endStep();
        }
        int undone = 0;
        while (map.history.undo()) {
            undone++;
        }
        assertThat(undone).isEqualTo(200);
    }
}
