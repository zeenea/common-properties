package zeenea.common.properties.odcs;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.yaml.snakeyaml.Yaml;

/**
 * Every {@code odcs:} section of the data source specs is valid for each ODCS version the
 * identifier libraries convert to, against its Bitol JSON Schema fetched at test time.
 */
class OdcsSectionsTest {

  private static final List<Path> SPEC_FOLDERS =
      List.of(
          Paths.get("src/main/resources/datasources"),
          Paths.get("src/main/resources/draft-datasources"));

  @ParameterizedTest
  @ValueSource(strings = {"3.1.0", "3.2.0"})
  void everyOdcsSectionIsValidForTheOdcsVersion(String odcsVersion) throws IOException {
    List<String> violations = new ArrayList<>();
    for (Path file : specFiles()) {
      violations.addAll(
          OdcsSectionCheck.check(file.getFileName().toString(), load(file), odcsVersion));
    }

    assertThat(violations).isEmpty();
  }

  @Test
  void theSpecsCarryTheOdcsSectionsOfTheFiveMappedTypes() throws IOException {
    List<String> mapped = new ArrayList<>();
    for (Path file : specFiles()) {
      if (load(file).containsKey("odcs")) {
        mapped.add(file.getFileName().toString());
      }
    }

    assertThat(mapped)
        .contains(
            "bigquery.yml",
            "databricks.yml",
            "palantir-foundry.yml",
            "postgresql.yml",
            "snowflake.yml");
  }

  private static List<Path> specFiles() throws IOException {
    List<Path> files = new ArrayList<>();
    for (Path folder : SPEC_FOLDERS) {
      try (Stream<Path> stream = Files.list(folder)) {
        files.addAll(
            stream
                .filter(path -> path.toString().endsWith(".yml"))
                .sorted()
                .collect(Collectors.toList()));
      }
    }
    return files;
  }

  private static Map<String, Object> load(Path file) throws IOException {
    try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
      Map<String, Object> spec = new Yaml().load(reader);
      return spec == null ? Map.of() : spec;
    }
  }
}
