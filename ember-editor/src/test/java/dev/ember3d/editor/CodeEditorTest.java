package dev.ember3d.editor;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonWriter;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Finding the user's code editor and telling it a place (F3-168, ED-016, ED-017). */
class CodeEditorTest {

    @TempDir
    Path dir;

    private Path program(String path) throws IOException {
        Path file = dir.resolve(path);
        Files.createDirectories(file.getParent());
        return Files.writeString(file, "");
    }

    @Test
    void windowsProgramsAreFoundWithVsCodeFirstAndTheNewestIdea() throws IOException {
        Path code = program("VS Code/Code.exe");
        program("VS Code/bin/code.cmd");
        program("all/JetBrains/IntelliJ IDEA 2024.9/bin/idea64.exe");
        Path newest = program("all/JetBrains/IntelliJ IDEA 2024.10/bin/idea64.exe");
        Path studio = program("all/Android/Android Studio/bin/studio64.exe");
        List<CodeEditor.Choice> found = CodeEditor.find(Map.of(
                "Path", "C:\\nowhere" + File.pathSeparator + "\"" + dir.resolve("VS Code/bin") + "\"",
                "PROGRAMFILES", dir.resolve("all").toString()), true);
        assertThat(found).extracting(CodeEditor.Choice::program).startsWith(code, newest).endsWith(studio).hasSize(4);
        assertThat(found.get(0).label()).isEqualTo("VS Code");
        assertThat(found.get(3).label()).isEqualTo("Android Studio");
        assertThat(CodeEditor.find(Map.of(), true)).isEmpty();
    }

    @Test
    void namesWithSpacesAndSignsStayOneArgument() {
        Path repo = dir.resolve("my repo");
        Path file = repo.resolve("a & b %PATH% 'c'.java");
        Path program = dir.resolve("Code.exe");
        assertThat(CodeEditor.command(CodeEditor.of(program), repo, file, 12))
                .containsExactly(program.toString(), repo.toString(), "--goto", file + ":12");
        assertThat(CodeEditor.command(CodeEditor.of(program), repo, file, 0)).endsWith("--goto", file.toString());
        assertThat(CodeEditor.command(CodeEditor.of(program), repo, null, 0)).containsExactly(program.toString(),
                repo.toString());
        Path idea = dir.resolve("idea64.exe");
        assertThat(CodeEditor.command(CodeEditor.of(idea), repo, file, 12))
                .containsExactly(idea.toString(), repo.toString(), "--line", "12", file.toString());
        Path own = dir.resolve("notepad++.exe");
        CodeEditor.Choice other = new CodeEditor.Choice(CodeEditor.Kind.OTHER, own, "-n{line}  {file}");
        assertThat(CodeEditor.command(other, repo, file, 12)).containsExactly(own.toString(), "-n12", file.toString());
        assertThat(CodeEditor.command(CodeEditor.of(own), repo, null, 0)).containsExactly(own.toString(),
                repo.toString());
    }

    @Test
    void scriptsAndProgramsThatAreGoneAreRefused() throws IOException {
        assertThat(CodeEditor.problem(CodeEditor.of(program("code.cmd")))).contains("shell");
        assertThat(CodeEditor.problem(CodeEditor.of(program("Run.BAT")))).contains("shell");
        assertThat(CodeEditor.problem(CodeEditor.of(dir.resolve("Code.exe")))).contains("not at");
        assertThat(CodeEditor.problem(CodeEditor.of(program("Code.exe")))).isNull();
        assertThat(CodeEditor.problem(CodeEditor.Choice.SYSTEM)).isNull();
    }

    @Test
    void theChoiceIsKept() {
        for (CodeEditor.Choice choice : List.of(CodeEditor.Choice.SYSTEM, CodeEditor.of(dir.resolve("Code.exe")),
                new CodeEditor.Choice(CodeEditor.Kind.OTHER, dir.resolve("a.exe"), "{file} \"x\""))) {
            String text = choice.toJson().toJson(JsonWriter.OutputType.json);
            assertThat(CodeEditor.Choice.read(new JsonReader().parse(text))).isEqualTo(choice);
        }
        assertThat(CodeEditor.Choice.read(null)).isNull();
        assertThat(CodeEditor.Choice.read(new JsonReader().parse("{\"kind\": \"emacs\"}"))).isNull();
        Workspace workspace = new Workspace(dir);
        assertThat(workspace.codeEditor).isNull();
        workspace.codeEditor = CodeEditor.of(dir.resolve("Code.exe"));
        workspace.saveChanges();
        assertThat(new Workspace(dir).codeEditor).isEqualTo(workspace.codeEditor);
    }
}
