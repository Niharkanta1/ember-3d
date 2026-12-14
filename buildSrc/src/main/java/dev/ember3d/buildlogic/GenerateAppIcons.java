package dev.ember3d.buildlogic;

import java.awt.Color;
import java.io.IOException;
import java.nio.file.Path;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.OutputDirectory;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;

/** Writes a module's app icons from one image (F3-054); {@code kind} is {@code android} or {@code desktop}. */
public abstract class GenerateAppIcons extends DefaultTask {

    /** The adaptive icon's background: the demos' background colour (0.10, 0.11, 0.15). */
    public static final Color BACKGROUND = new Color(0x1A, 0x1C, 0x26);

    @InputFile
    @PathSensitive(PathSensitivity.NONE)
    public abstract RegularFileProperty getSource();

    @Input
    public abstract Property<String> getKind();

    @OutputDirectory
    public abstract DirectoryProperty getOutput();

    @TaskAction
    public void generate() {
        Path out = getOutput().get().getAsFile().toPath();
        try {
            var image = AppIcons.read(getSource().get().getAsFile());
            switch (getKind().get()) {
                case "android" -> AppIcons.writeAndroid(image, out, BACKGROUND);
                case "desktop" -> AppIcons.writeDesktop(image, out);
                default -> throw new GradleException("appIcons kind must be android or desktop (was "
                        + getKind().get() + ")");
            }
        } catch (IOException e) {
            throw new GradleException(e.getMessage(), e);
        }
    }
}
