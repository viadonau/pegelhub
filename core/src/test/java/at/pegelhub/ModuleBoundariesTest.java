package at.pegelhub;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Optional function modules live under {@code at.pegelhub.modules}. The data hub never imports them,
 * and a module uses the data hub only through its application interfaces, never another
 * package's persistence or another module.
 */
class ModuleBoundariesTest {

    private static final Path ROOT = Path.of("src/main/java/at/pegelhub");
    private static final Pattern IMPORT = Pattern.compile("^import (?:static )?(at\\.pegelhub\\.[\\w.]+);", Pattern.MULTILINE);

    @Test
    void theDataHubNeverImportsModules() throws IOException {
        for (var source : sources()) {
            if (module(source) == null) {
                assertThat(imports(source)).as(source.toString())
                        .noneMatch(name -> name.startsWith("at.pegelhub.modules."));
            }
        }
    }

    @Test
    void modulesUseNoOtherModuleAndNoDataHubPersistence() throws IOException {
        for (var source : sources()) {
            String module = module(source);
            if (module == null) {
                continue;
            }

            String own = "at.pegelhub.modules." + module + ".";
            assertThat(imports(source)).as(source.toString())
                    .noneMatch(name -> name.startsWith("at.pegelhub.modules.") && !name.startsWith(own))
                    .noneMatch(name -> name.contains(".persistence.") && !name.startsWith(own));
        }
    }

    private static List<Path> sources() throws IOException {
        try (var paths = Files.walk(ROOT)) {
            return paths.filter(path -> path.toString().endsWith(".java")).toList();
        }
    }

    /** The module a source belongs to, or null for data-hub sources. */
    private static String module(Path source) {
        var relative = ROOT.relativize(source);
        return relative.getNameCount() > 2 && relative.getName(0).toString().equals("modules")
                ? relative.getName(1).toString() : null;
    }

    private static List<String> imports(Path source) throws IOException {
        return IMPORT.matcher(Files.readString(source)).results().map(match -> match.group(1)).toList();
    }
}
