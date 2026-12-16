package dev.ember3d.physics;

import dev.ember3d.core.LogConfig;
import dev.ember3d.core.LogLevel;
import java.util.ArrayList;
import java.util.List;

/** Collects the warnings and errors logged in category {@code physics} until it is closed. */
final class LogCapture implements AutoCloseable {

    private final List<String> messages = new ArrayList<>();

    private LogCapture() {
    }

    static LogCapture start() {
        LogCapture capture = new LogCapture();
        LogConfig.removeSink(LogConfig.consoleSink());
        LogConfig.addSink((level, category, message, error) -> {
            if (category.equals("physics") && level.ordinal() <= LogLevel.WARN.ordinal()) {
                capture.messages.add(message);
            }
        });
        return capture;
    }

    List<String> messages() {
        return messages;
    }

    @Override
    public void close() {
        LogConfig.resetToDefaults();
    }
}
