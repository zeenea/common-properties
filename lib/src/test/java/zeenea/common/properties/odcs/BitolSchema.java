package zeenea.common.properties.odcs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A Bitol ODCS JSON Schema ({@code odcs-json-schema-v<version>.json}), fetched at test time from
 * its release tag in {@code bitol-io/open-data-contract-standard}, with no copy in the repo.
 *
 * <p>Each version has a recorded SHA-256, the same as the schema {@code zeenea/dip-identifiers}
 * bundles: a schema changed upstream, or a corrupt download, fails the test instead of silently
 * changing what is checked.
 */
final class BitolSchema {

  /** The ODCS versions the identifier libraries convert to, with their recorded SHA-256. */
  private static final Map<String, String> RECORDED_SHA256 =
      Map.of(
          "3.1.0", "2cb7dd6fe43344d2233e0406438622681dc3ebadcf8f0d606a15b40c8f6752c0",
          "3.2.0", "edb41f33ec46e84780e99872ab2bd67f074959d2bf3e9c9fc54e61f8982b0d93");

  private static final String URL =
      "https://raw.githubusercontent.com/bitol-io/open-data-contract-standard/v%1$s/schema/odcs-json-schema-v%1$s.json";

  private static final Map<String, BitolSchema> FETCHED = new ConcurrentHashMap<>();

  private final String version;
  private final JsonNode root;

  private BitolSchema(String version, JsonNode root) {
    this.version = version;
    this.root = root;
  }

  /** The schema of an ODCS version, fetched once per test run. */
  static BitolSchema of(String version) {
    if (!RECORDED_SHA256.containsKey(version)) {
      throw new IllegalArgumentException(
          "No Bitol schema recorded for ODCS version "
              + version
              + "; recorded versions: "
              + RECORDED_SHA256.keySet());
    }
    return FETCHED.computeIfAbsent(version, v -> load(v, fetch(v)));
  }

  /** Parses a schema, after checking it against the recorded SHA-256 of its version. */
  static BitolSchema load(String version, byte[] bytes) {
    String sha256 = sha256(bytes);
    String recorded = RECORDED_SHA256.get(version);
    if (!sha256.equals(recorded)) {
      throw new IllegalStateException(
          String.format(
              "The Bitol schema v%s has SHA-256 %s, not the recorded %s: it changed upstream or"
                  + " its download is corrupt",
              version, sha256, recorded));
    }
    try {
      return new BitolSchema(version, new ObjectMapper().readTree(bytes));
    } catch (IOException e) {
      throw new UncheckedIOException("The Bitol schema v" + version + " is not valid JSON", e);
    }
  }

  String version() {
    return version;
  }

  /** The server types of {@code Server.type} ({@code snowflake}, {@code custom}, …). */
  Set<String> serverTypes() {
    Set<String> types = new LinkedHashSet<>();
    server().path("properties").path("type").path("enum").forEach(t -> types.add(t.asText()));
    return types;
  }

  /** The fields of a server of a type: those common to every server, then those of its type. */
  Set<String> serverFields(String serverType) {
    Set<String> fields = fieldNames(server());
    fields.addAll(fieldNames(serverTypeDefinition(serverType)));
    return fields;
  }

  /**
   * The fields a server of a type requires, but {@code server}: the server's key in the contract,
   * which the converter names, not a location of the data source.
   */
  Set<String> requiredServerFields(String serverType) {
    Set<String> required = requiredNames(server());
    required.addAll(requiredNames(serverTypeDefinition(serverType)));
    required.remove("server");
    return required;
  }

  /** The fields of a schema object: its own and those of the schema element it extends. */
  Set<String> schemaObjectFields() {
    JsonNode schemaObject = def("SchemaObject");
    Set<String> fields = fieldNames(schemaObject);
    schemaObject.path("allOf").forEach(parent -> fields.addAll(fieldNames(resolve(parent))));
    return fields;
  }

  /**
   * The fields a schema object requires, but {@code name}: the contract's name of the schema
   * object, which the converter sets, not an identification of the dataset.
   */
  Set<String> requiredSchemaObjectFields() {
    JsonNode schemaObject = def("SchemaObject");
    Set<String> required = requiredNames(schemaObject);
    schemaObject.path("allOf").forEach(parent -> required.addAll(requiredNames(resolve(parent))));
    required.remove("name");
    return required;
  }

  /** The fields of a custom property ({@code property}, {@code value}, …). */
  Set<String> customPropertyFields() {
    return fieldNames(def("CustomProperty"));
  }

  private JsonNode server() {
    return def("Server");
  }

  /** The definition {@code Server.allOf} selects for a server type; missing if it has none. */
  private JsonNode serverTypeDefinition(String serverType) {
    for (JsonNode condition : server().path("allOf")) {
      if (serverType.equals(
          condition.path("if").path("properties").path("type").path("const").asText())) {
        return resolve(condition.path("then"));
      }
    }
    return com.fasterxml.jackson.databind.node.MissingNode.getInstance();
  }

  private JsonNode def(String name) {
    JsonNode definition = root.path("$defs").path(name);
    if (definition.isMissingNode()) {
      throw new IllegalStateException(
          "The Bitol schema v" + version + " has no definition $defs/" + name);
    }
    return definition;
  }

  /** Follows {@code $ref}s within the schema ({@code #/$defs/ServerSource/SnowflakeServer}). */
  private JsonNode resolve(JsonNode node) {
    JsonNode ref = node.get("$ref");
    if (ref == null) {
      return node;
    }
    return resolve(root.at(ref.asText().replaceFirst("^#", "")));
  }

  private static Set<String> fieldNames(JsonNode definition) {
    Set<String> names = new LinkedHashSet<>();
    definition.path("properties").fieldNames().forEachRemaining(names::add);
    return names;
  }

  private static Set<String> requiredNames(JsonNode definition) {
    Set<String> names = new LinkedHashSet<>();
    definition.path("required").forEach(name -> names.add(name.asText()));
    return names;
  }

  private static byte[] fetch(String version) {
    String url = String.format(URL, version);
    HttpClient client =
        HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(20))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    HttpRequest request =
        HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30)).GET().build();
    try {
      HttpResponse<byte[]> response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
      if (response.statusCode() != 200) {
        throw new IllegalStateException(
            "Fetching the Bitol schema v"
                + version
                + " from "
                + url
                + " gave HTTP "
                + response.statusCode());
      }
      return response.body();
    } catch (IOException e) {
      throw new UncheckedIOException(
          "Cannot fetch the Bitol schema v"
              + version
              + " from "
              + url
              + ": the test needs the network",
          e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("Interrupted fetching the Bitol schema v" + version, e);
    }
  }

  private static String sha256(byte[] bytes) {
    try {
      StringBuilder hex = new StringBuilder();
      for (byte b : MessageDigest.getInstance("SHA-256").digest(bytes)) {
        hex.append(String.format("%02x", b));
      }
      return hex.toString();
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 is not available", e);
    }
  }
}
