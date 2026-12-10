package zeenea.common.properties.datasource;

import java.util.List;

public enum DataSourceType {
  AWS_GLUE_DATACATALOG("region", "account"),
  AWS_GLUE_ETL("region", "account"),
  BIGQUERY,
  DATABRICKS("host"),
  DB2("host", "port"),
  DBT_CLOUD("host"),
  DBT_ETL,
  INFORMIX("host", "port"),
  INGRES("host", "port"),
  JASPERSOFT("host", "port"),
  MARIADB("host", "port"),
  MATILLION_DPC,
  MATILLION_ETL("host", "port"),
  MSFABRIC,
  MYSQL("host", "port"),
  ORACLE("host", "port"),
  PALANTIR_FOUNDRY("host"),
  POSTGRESQL("host", "port"),
  QLIK_CLOUD("host"),
  QLIK_SENSE("host"),
  REDSHIFT("host", "port"),
  SNOWFLAKE("account_id"),
  SQLSERVER("host", "port"),
  SSIS,
  STRATEGY("host", "port"),
  TABLEAU("host", "site"),
  ZEN("host", "port");

  private final List<String> matchingKeys;

  DataSourceType(String... matchingKeys) {
    this.matchingKeys = List.of(matchingKeys);
  }

  public List<String> getMatchingKeys() {
    return matchingKeys;
  }
}
