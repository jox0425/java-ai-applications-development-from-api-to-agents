package t13.task.agent.tools;

import commons.exceptions.TaskNotImplementedException;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

public class ReadSkillTool extends BaseTool {

    private final Path skillsDir;

    public ReadSkillTool(Path skillsDir) {
        this.skillsDir = skillsDir.toAbsolutePath().normalize();
    }

    @Override
    protected String executeInternal(Map<String, Object> arguments) throws Exception {
        //TODO:
        // - Get "path" from arguments (cast to String), strip any leading '/' characters
        // - Resolve the sanitized path against skillsDir and normalize the result
        // - If the resolved path doesn't exist, return "ERROR: File not found: <fullPath>"
        // - If it is not a regular file, return "ERROR: Not a file: <fullPath>"
        // - Read and return the file's text content via Files.readString()
        String relative = String.valueOf(arguments.get("path")).replaceFirst("^/+", "");
        Path fullPath = skillsDir.resolve(relative).normalize();
        if (!fullPath.startsWith(skillsDir)) {
            return "ERROR: Access denied: " + fullPath;
        }
        if (!Files.exists(fullPath)) {
            return "ERROR: File not found: " + fullPath;
        }
        if (!Files.isRegularFile(fullPath)) {
            return "ERROR: Not a file: " + fullPath;
        }
        return Files.readString(fullPath);
    }

    @Override
    public String getName() {
        //TODO:
        // - Return the tool name "read_skill"
        return "read_skill";
    }

    @Override
    public String getDescription() {
        //TODO:
        // - Return a description explaining the tool reads skill files by relative path
        //   (hint: mention paths are relative to the skills root, e.g. /sample/SKILL.md)
        return "Reads a skill file (e.g. SKILL.md) by its path relative to the skills root directory, "
                + "e.g. /sample/SKILL.md. Call it to load a skill's instructions before acting on a request.";
    }

    @Override
    public Map<String, Object> getParameters() {
        //TODO:
        // - Return a JSON Schema Map: type=object, single required "path" string property
        //   (describe the path convention in the property description)
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "path", Map.of(
                                "type", "string",
                                "description", "Path to the skill file relative to the skills root, "
                                        + "starting with '/', e.g. /sample/SKILL.md"
                        )
                ),
                "required", List.of("path")
        );
    }
}
