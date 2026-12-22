package dev.ember3d.devtools.internal.editor;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

/** The limit on the undo steps of all open documents together (F3-103): the oldest go first, whichever file has it. */
public final class UndoMemory {

    static final long STANDARD = 256L << 20;

    private final long limit;
    private final List<WeakReference<EditHistory>> histories = new ArrayList<>();
    private long lastNumber;

    public UndoMemory() {
        this(STANDARD);
    }

    UndoMemory(long limit) {
        this.limit = limit;
    }

    void add(EditHistory history) {
        histories.add(new WeakReference<>(history));
    }

    long nextNumber() {
        return ++lastNumber;
    }

    /** Lets the oldest steps go while there is too much; the step just added always stays. */
    void trim() {
        histories.removeIf(h -> h.get() == null);
        while (true) {
            long bytes = 0;
            EditHistory oldest = null;
            for (WeakReference<EditHistory> each : histories) {
                EditHistory h = each.get();
                if (h != null && h.oldestNumber() > 0) {
                    bytes += h.bytes();
                    oldest = oldest == null || h.oldestNumber() < oldest.oldestNumber() ? h : oldest;
                }
            }
            if (bytes <= limit || oldest == null || oldest.oldestNumber() == lastNumber) {
                return;
            }
            oldest.dropOldest();
        }
    }
}
