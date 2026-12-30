package zeenea.common.properties.odcs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

/**
 * The ODCS schema check of an {@code odcs:} section, on synthetic specs, against the Bitol JSON
 * Schema v3.1.0 fetched at test time.
 */
class OdcsSectionCheckTest {

  private static final String V3_1 = "3.1.0";

  private static final String SNOWFLAKE_KEYS =
      "datasource:\n"
          + "  keys:\n"
          + "    - type\n"
          + "    - account_id\n"
          + "  values:\n"
          + "    type: snowflake\n"
          + "datasets:\n"
          + "  - name: Table\n"
          + "    identification:\n"
          + "      keys:\n"
          + "        - catalog\n"
          + "        - schema\n"
          + "        - table\n";

  @Test
  void acceptsAMappingOfEveryRequiredFieldOfItsServerType() {
    assertThat(check(SNOWFLAKE_KEYS + snowflakeOdcs())).isEmpty();
  }

  @Test
  void aSpecWithoutOdcsSectionHasNothingToCheck() {
    assertThat(check(SNOWFLAKE_KEYS)).isEmpty();
  }

  @Test
  void rejectsAServerTypeOutsideTheBitolEnum() {
    String spec = SNOWFLAKE_KEYS.replace("type: snowflake", "type: snowflakes") + snowflakeOdcs();

    assertThat(check(spec))
        .containsExactly(
            "test.yml: odcs.server.type resolves to 'snowflakes', not a server type of the Bitol"
                + " schema v3.1.0");
  }

  @Test
  void rejectsAServerTypeConstantOutsideTheBitolEnum() {
    String spec = SNOWFLAKE_KEYS + snowflakeOdcs().replace("datasource.type", "\"snow\"");

    assertThat(check(spec))
        .containsExactly(
            "test.yml: odcs.server.type resolves to 'snow', not a server type of the Bitol schema"
                + " v3.1.0");
  }

  @Test
  void rejectsAServerTypeThatResolvesToNoConstant() {
    String spec =
        SNOWFLAKE_KEYS + snowflakeOdcs().replace("datasource.type", "datasource.account_id");

    assertThat(check(spec))
        .containsExactly(
            "test.yml: odcs.server.type is datasource.account_id, which no value of the spec fixes:"
                + " it must resolve to a constant server type");
  }

  @Test
  void rejectsAMissingServerType() {
    String spec = SNOWFLAKE_KEYS + snowflakeOdcs().replace("    type: datasource.type\n", "");

    assertThat(check(spec)).containsExactly("test.yml: odcs.server.type is missing");
  }

  @Test
  void rejectsAServerFieldTheServerTypeDoesNotHave() {
    String spec =
        SNOWFLAKE_KEYS
            + snowflakeOdcs()
                .replace(
                    "    schema: dataset.schema\n",
                    "    schema: dataset.schema\n    project: dataset.catalog\n");

    assertThat(check(spec))
        .containsExactly(
            "test.yml: odcs.server.project is not a field of a 'snowflake' server in the Bitol"
                + " schema v3.1.0");
  }

  @Test
  void acceptsTheFieldsCommonToEveryServer() {
    String spec =
        SNOWFLAKE_KEYS
            + snowflakeOdcs()
                .replace(
                    "    schema: dataset.schema\n",
                    "    schema: dataset.schema\n    environment: \"prod\"\n");

    assertThat(check(spec)).isEmpty();
  }

  @Test
  void rejectsASchemaObjectFieldTheSchemaDoesNotHave() {
    String spec =
        SNOWFLAKE_KEYS
            + snowflakeOdcs().replace("physicalName: dataset.table", "tableName: dataset.table");

    assertThat(check(spec))
        .containsExactly(
            "test.yml: odcs.schema.tableName is not a field of a schema object in the Bitol schema"
                + " v3.1.0");
  }

  @Test
  void rejectsARequiredServerFieldNeitherMappedNorAConstant() {
    String spec = SNOWFLAKE_KEYS + snowflakeOdcs().replace("    schema: dataset.schema\n", "");

    assertThat(check(spec))
        .containsExactly(
            "test.yml: odcs.server.schema is required for a 'snowflake' server by the Bitol schema"
                + " v3.1.0, but is neither mapped nor a constant");
  }

  @Test
  void acceptsAConstantForARequiredField() {
    String spec =
        SNOWFLAKE_KEYS + snowflakeOdcs().replace("schema: dataset.schema", "schema: \"public\"");

    assertThat(check(spec)).isEmpty();
  }

  @Test
  void acceptsOptionalFieldsLeftUnmapped() {
    // databricks: host is optional, catalog and schema required
    String spec =
        "datasource:\n"
            + "  keys:\n"
            + "    - type\n"
            + "  values:\n"
            + "    type: databricks\n"
            + "datasets:\n"
            + "  - name: Table\n"
            + "    identification:\n"
            + "      keys:\n"
            + "        - catalog\n"
            + "        - schema\n"
            + "        - table\n"
            + "odcs:\n"
            + "  server:\n"
            + "    type: datasource.type\n"
            + "    catalog: dataset.catalog\n"
            + "    schema: dataset.schema\n"
            + "  schema:\n"
            + "    physicalName: dataset.table\n";

    assertThat(check(spec)).isEmpty();
  }

  @Test
  void resolvesAServerTypeFixedByTheDatasetIdentification() {
    String spec =
        "datasource:\n"
            + "  keys:\n"
            + "    - host\n"
            + "datasets:\n"
            + "  - name: Table\n"
            + "    identification:\n"
            + "      keys:\n"
            + "        - kind\n"
            + "        - project\n"
            + "        - dataset\n"
            + "        - table\n"
            + "      values:\n"
            + "        kind: bigquery\n"
            + "odcs:\n"
            + "  server:\n"
            + "    type: dataset.kind\n"
            + "    project: dataset.project\n"
            + "    dataset: dataset.dataset\n"
            + "  schema:\n"
            + "    physicalName: dataset.table\n";

    assertThat(check(spec)).isEmpty();
  }

  @Test
  void acceptsTheCustomPropertiesOfACustomServer() {
    assertThat(check(palantir("value"))).isEmpty();
  }

  @Test
  void rejectsACustomPropertyKeyTheBitolSchemaDoesNotHave() {
    assertThat(check(palantir("val")))
        .containsExactly(
            "test.yml: odcs.server.customProperties[0].val is not a field of a custom property in"
                + " the Bitol schema v3.1.0");
  }

  @Test
  void aVersionBlockReplacesTheDefaultServerForItsVersion() {
    // the default server is not a valid 3.1.0 snowflake server, the v3_1 block is
    String spec =
        SNOWFLAKE_KEYS
            + snowflakeOdcs().replace("    schema: dataset.schema\n", "")
            + "  v3_1:\n"
            + "    server:\n"
            + "      type: datasource.type\n"
            + "      account: datasource.account_id\n"
            + "      database: dataset.catalog\n"
            + "      schema: dataset.schema\n";

    assertThat(check(spec)).isEmpty();
  }

  @Test
  void aVersionBlockIsCheckedWithItsPath() {
    String spec =
        SNOWFLAKE_KEYS
            + snowflakeOdcs()
            + "  v3_1:\n"
            + "    schema:\n"
            + "      tableName: dataset.table\n";

    assertThat(check(spec))
        .containsExactly(
            "test.yml: odcs.v3_1.schema.tableName is not a field of a schema object in the Bitol"
                + " schema v3.1.0");
  }

  @Test
  void theBlockOfAnotherVersionIsNotCheckedAgainstThisOne() {
    String spec =
        SNOWFLAKE_KEYS
            + snowflakeOdcs()
            + "  v3_2:\n"
            + "    schema:\n"
            + "      tableName: dataset.table\n";

    assertThat(check(spec)).isEmpty();
  }

  @Test
  void reportsEveryViolationOfASpec() {
    String spec =
        SNOWFLAKE_KEYS
            + snowflakeOdcs()
                .replace("    schema: dataset.schema\n", "    project: dataset.schema\n")
                .replace("physicalName: dataset.table", "tableName: dataset.table");

    assertThat(check(spec))
        .containsExactly(
            "test.yml: odcs.server.project is not a field of a 'snowflake' server in the Bitol"
                + " schema v3.1.0",
            "test.yml: odcs.server.schema is required for a 'snowflake' server by the Bitol schema"
                + " v3.1.0, but is neither mapped nor a constant",
            "test.yml: odcs.schema.tableName is not a field of a schema object in the Bitol schema"
                + " v3.1.0");
  }

  @Test
  void anOdcsVersionWithoutARecordedSchemaIsRejected() {
    assertThatThrownBy(() -> BitolSchema.of("9.9.9"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("9.9.9");
  }

  @Test
  void aSchemaWhoseChecksumDiffersFromTheRecordedOneIsRejected() {
    byte[] changed = "{}".getBytes(StandardCharsets.UTF_8);

    assertThatThrownBy(() -> BitolSchema.load(V3_1, changed))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("v3.1.0")
        .hasMessageContaining("SHA-256");
  }

  private static String snowflakeOdcs() {
    return "odcs:\n"
        + "  server:\n"
        + "    type: datasource.type\n"
        + "    account: datasource.account_id\n"
        + "    database: dataset.catalog\n"
        + "    schema: dataset.schema\n"
        + "  schema:\n"
        + "    physicalName: dataset.table\n";
  }

  private static String palantir(String valueKey) {
    return "datasource:\n"
        + "  keys:\n"
        + "    - type\n"
        + "    - host\n"
        + "  values:\n"
        + "    type: palantir-foundry\n"
        + "datasets:\n"
        + "  - name: Dataset\n"
        + "    identification:\n"
        + "      keys:\n"
        + "        - rid\n"
        + "odcs:\n"
        + "  server:\n"
        + "    type: \"custom\"\n"
        + "    host: datasource.host\n"
        + "    customProperties:\n"
        + "      - property: \"custom-server-type\"\n"
        + "        "
        + valueKey
        + ": datasource.type\n"
        + "  schema:\n"
        + "    physicalName: dataset.rid\n";
  }

  private static List<String> check(String yaml) {
    Map<String, Object> spec = new Yaml().load(yaml);
    return OdcsSectionCheck.check("test.yml", spec, V3_1);
  }
}
