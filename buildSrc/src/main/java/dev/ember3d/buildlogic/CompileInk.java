package dev.ember3d.buildlogic;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.inject.Inject;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.Optional;
import org.gradle.api.tasks.OutputDirectory;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;
import org.gradle.process.ExecOperations;

/** Compiles Ink stories with the program inklecate, {@code x.ink} to {@code x.ink.json} (F3-132). */
public abstract class CompileInk extends DefaultTask {

    /** All stories; one that another includes ({@code INCLUDE}) belongs in a folder below, which is not compiled. */
    @InputFiles
    @PathSensitive(PathSensitivity.RELATIVE)
    public abstract ConfigurableFileCollection getSources();

    @OutputDirectory
    public abstract DirectoryProperty getOutput();

    /** The path of inklecate. */
    @Input
    @Optional
    public abstract Property<String> getInklecate();

    @Inject
    protected abstract ExecOperations getExec();

    @TaskAction
    public void compile() {
        for (File story : getSources().getFiles().stream().sorted().toList()) {
            File out = getOutput().file(story.getName() + ".json").get().getAsFile();
            // Its messages, with file and line, go to the build's output; an error makes it fail.
            getExec().exec(run -> run.commandLine(getInklecate().get(), "-o", out.getPath(), story.getPath()));
            try {
                tidy(out.toPath());
            } catch (IOException e) {
                throw new GradleException("inklecate wrote no story for " + story + ": " + e.getMessage(), e);
            }
            getLogger().lifecycle("Compiled {} to {}", story.getName(), out);
        }
    }

    /** Takes away the byte-order mark that inklecate puts first. */
    static void tidy(Path json) throws IOException {
        String text = Files.readString(json, StandardCharsets.UTF_8);
        String story = text.startsWith("\uFEFF") ? text.substring(1) : text;
        if (!story.contains("\"inkVersion\"")) {
            throw new IOException(json + " is no compiled Ink story");
        }
        if (!story.equals(text)) {
            Files.writeString(json, story, StandardCharsets.UTF_8);
        }
    }
}
