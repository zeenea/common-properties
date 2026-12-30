package zeenea.common.properties.odcs;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The ODCS schema check of a spec's {@code odcs:} section, for one ODCS version, against its Bitol
 * JSON Schema.
 *
 * <p>It fails when the section resolves a {@code server.type} outside the schema's {@code
 * Server.type} enum, maps a field that does not exist for that server type (or for a schema object,
 * or a custom property), or leaves a field the schema requires neither mapped nor a constant.
 * Optional fields may stay unmapped.
 *
 * <p>A {@code v<major>_<minor>:} block of the section ({@code v3_1:}) replaces its default {@code
 * server} or {@code schema} for that version only, as {@code zeenea/dip-identifiers} reads it.
 *
 * <p>The structural rules of the mapping (every identification key mapped once, references to
 * declared keys, scalar styles, unknown keys of the section) and the conversion of constants to
 * their field's JSON type are checked by the {@code zeenea/dip-identifiers} generator, not here.
 */
final class OdcsSectionCheck {

  private static final String DATASOURCE_REFERENCE = "datasource.";
  private static final String DATASET_REFERENCE = "dataset.";

  private OdcsSectionCheck() {}

  /**
   * The violations of a spec's {@code odcs:} section for an ODCS version, each naming the spec file
   * and the path in the section; none for a spec without {@code odcs:} section.
   */
  static List<String> check(String specName, Map<String, Object> spec, String odcsVersion) {
    Object odcs = spec.get("odcs");
    if (!(odcs instanceof Map)) {
      return List.of();
    }
    BitolSchema schema = BitolSchema.of(odcsVersion);
    Map<String, Object> section = asMap(odcs);
    String blockKey = versionBlockKey(odcsVersion);
    Map<String, Object> block = asMap(section.get(blockKey));

    List<String> violations = new ArrayList<>();
    Part server = part(section, block, blockKey, "server");
    Part schemaObject = part(section, block, blockKey, "schema");
    checkServer(spec, server, schema, violations);
    checkSchemaObject(schemaObject, schema, violations);

    List<String> named = new ArrayList<>();
    for (String violation : violations) {
      named.add(specName + ": " + violation);
    }
    return named;
  }

  private static void checkServer(
      Map<String, Object> spec, Part server, BitolSchema schema, List<String> violations) {
    Object type = server.fields.get("type");
    if (type == null) {
      violations.add(server.path + ".type is missing");
      return;
    }
    Optional<String> serverType = resolve(spec, String.valueOf(type));
    if (serverType.isEmpty()) {
      violations.add(
          String.format(
              "%s.type is %s, which no value of the spec fixes: it must resolve to a constant"
                  + " server type",
              server.path, type));
      return;
    }
    String resolved = serverType.get();
    if (!schema.serverTypes().contains(resolved)) {
      violations.add(
          String.format(
              "%s.type resolves to '%s', not a server type of the Bitol schema v%s",
              server.path, resolved, schema.version()));
      return;
    }

    for (Map.Entry<String, Object> field : server.fields.entrySet()) {
      if (!schema.serverFields(resolved).contains(field.getKey())) {
        violations.add(
            String.format(
                "%s.%s is not a field of a '%s' server in the Bitol schema v%s",
                server.path, field.getKey(), resolved, schema.version()));
      } else if ("customProperties".equals(field.getKey())) {
        checkCustomProperties(
            server.path + ".customProperties", field.getValue(), schema, violations);
      }
    }
    for (String required : schema.requiredServerFields(resolved)) {
      if (server.fields.get(required) == null) {
        violations.add(
            String.format(
                "%s.%s is required for a '%s' server by the Bitol schema v%s, but is neither"
                    + " mapped nor a constant",
                server.path, required, resolved, schema.version()));
      }
    }
  }

  private static void checkCustomProperties(
      String path, Object customProperties, BitolSchema schema, List<String> violations) {
    if (!(customProperties instanceof List)) {
      violations.add(path + " is not a list of custom properties");
      return;
    }
    List<?> properties = (List<?>) customProperties;
    for (int i = 0; i < properties.size(); i++) {
      for (String key : asMap(properties.get(i)).keySet()) {
        if (!schema.customPropertyFields().contains(key)) {
          violations.add(
              String.format(
                  "%s[%d].%s is not a field of a custom property in the Bitol schema v%s",
                  path, i, key, schema.version()));
        }
      }
    }
  }

  private static void checkSchemaObject(
      Part schemaObject, BitolSchema schema, List<String> violations) {
    for (String field : schemaObject.fields.keySet()) {
      if (!schema.schemaObjectFields().contains(field)) {
        violations.add(
            String.format(
                "%s.%s is not a field of a schema object in the Bitol schema v%s",
                schemaObject.path, field, schema.version()));
      }
    }
    for (String required : schema.requiredSchemaObjectFields()) {
      if (schemaObject.fields.get(required) == null) {
        violations.add(
            String.format(
                "%s.%s is required for a schema object by the Bitol schema v%s, but is neither"
                    + " mapped nor a constant",
                schemaObject.path, required, schema.version()));
      }
    }
  }

  /**
   * The constant a value resolves to: the value itself for a constant, the value the spec fixes for
   * a reference ({@code datasource.values} or a dataset's {@code identification.values}), empty for
   * a reference to a key no value fixes.
   */
  private static Optional<String> resolve(Map<String, Object> spec, String value) {
    if (value.startsWith(DATASOURCE_REFERENCE)) {
      String key = value.substring(DATASOURCE_REFERENCE.length());
      return fixedValue(asMap(spec.get("datasource")), key);
    }
    if (value.startsWith(DATASET_REFERENCE)) {
      String key = value.substring(DATASET_REFERENCE.length());
      Object datasets = spec.get("datasets");
      if (datasets instanceof List) {
        for (Object dataset : (List<?>) datasets) {
          Optional<String> fixed = fixedValue(asMap(asMap(dataset).get("identification")), key);
          if (fixed.isPresent()) {
            return fixed;
          }
        }
      }
      return Optional.empty();
    }
    return Optional.of(value);
  }

  private static Optional<String> fixedValue(Map<String, Object> keysAndValues, String key) {
    Object fixed = asMap(keysAndValues.get("values")).get(key);
    return fixed == null ? Optional.empty() : Optional.of(String.valueOf(fixed));
  }

  /** The part of the section a version reads: its version block's, else the default one. */
  private static Part part(
      Map<String, Object> section, Map<String, Object> block, String blockKey, String name) {
    if (block.containsKey(name)) {
      return new Part("odcs." + blockKey + "." + name, asMap(block.get(name)));
    }
    return new Part("odcs." + name, asMap(section.get(name)));
  }

  /** The key of a version's block in the section: {@code v3_1} for ODCS 3.1.0. */
  private static String versionBlockKey(String odcsVersion) {
    String[] parts = odcsVersion.split("\\.");
    return "v" + parts[0] + "_" + parts[1];
  }

  @SuppressWarnings("unchecked")
  private static Map<String, Object> asMap(Object value) {
    return value instanceof Map ? (Map<String, Object>) value : Map.of();
  }

  /** A server or schema object mapping, with its path in the spec. */
  private static final class Part {
    final String path;
    final Map<String, Object> fields;

    Part(String path, Map<String, Object> fields) {
      this.path = path;
      this.fields = fields;
    }
  }
}
