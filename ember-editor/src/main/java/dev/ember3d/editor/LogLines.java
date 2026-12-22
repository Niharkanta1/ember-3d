package dev.ember3d.editor;

import dev.ember3d.core.LogLevel;
import dev.ember3d.core.LogSink;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;

/**
 * The last lines of the engine's log, for the Log panel (F3-118). Exceptions are kept as text: they would hold the
 * classes of a game that has ended.
 */
final class LogLines implements LogSink {

    private static final int KEPT = 2000;
    private static final int FRAMES = 12;
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss");

    /** One line. @param first whether a message begins here; the others say more about an exception */
    record Line(LogLevel level, String text, boolean first) {
    }

    private final Deque<Line> lines = new ArrayDeque<>();
    private int revision;

    @Override
    public void write(LogLevel level, String category, String message, Throwable error) {
        List<Line> out = new ArrayList<>();
        String head = LocalTime.now().format(CLOCK) + "  " + category + ": ";
        for (String part : String.valueOf(message).split("\r?\n")) {
            out.add(new Line(level, (out.isEmpty() ? head : "    ") + part, out.isEmpty()));
        }
        for (Throwable e = error; e != null; e = e.getCause() == e ? null : e.getCause()) {
            out.add(new Line(level, "    " + (e == error ? "" : "caused by ") + e, false));
            StackTraceElement[] trace = e.getStackTrace();
            for (int i = 0; i < Math.min(FRAMES, trace.length); i++) {
                out.add(new Line(level, "        at " + trace[i].getClassName() + "." + trace[i].getMethodName() + " ("
                        + trace[i].getFileName() + ":" + trace[i].getLineNumber() + ")", false));
            }
        }
        add(out);
    }

    /** A line that says more about the message before it. */
    void more(LogLevel level, String text) {
        add(List.of(new Line(level, "    " + text, false)));
    }

    private synchronized void add(List<Line> more) {   // other threads log too
        lines.addAll(more);
        while (lines.size() > KEPT) {
            lines.removeFirst();
        }
        revision++;
    }

    /** Changes when lines come or go. */
    synchronized int revision() {
        return revision;
    }

    synchronized void clear() {
        lines.clear();
        revision++;
    }

    /** The lines of messages at this level or worse in which the text occurs, in any case. */
    synchronized List<Line> filtered(LogLevel least, String text) {
        String wanted = text.trim().toLowerCase(Locale.ROOT);
        List<Line> out = new ArrayList<>();
        List<Line> message = new ArrayList<>();
        for (Line line : lines) {
            if (line.first()) {
                takeOver(message, wanted, out);
            }
            if (line.level().compareTo(least) <= 0) {
                message.add(line);
            }
        }
        takeOver(message, wanted, out);
        return out;
    }

    private static void takeOver(List<Line> message, String wanted, List<Line> out) {
        if (message.stream().anyMatch(l -> l.text().toLowerCase(Locale.ROOT).contains(wanted))) {
            out.addAll(message);
        }
        message.clear();
    }
}
