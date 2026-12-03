import java.io.BufferedReader;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

/**
 * Serveur MCP (stdio, JSON-RPC 2.0) qui donne à Claude Code un accès en LECTURE SEULE à PostgreSQL.
 *
 * <p>Lancement : {@code java tools/pg-mcp/PgReadOnlyMcp.java} (Java 21, aucune dépendance à la
 * compilation). Le driver JDBC PostgreSQL est chargé depuis le dépôt Maven local (~/.m2), ou depuis
 * {@code PG_MCP_DRIVER_JAR}.
 *
 * <p>Configuration par variables d'environnement : {@code PG_MCP_URL} (défaut
 * jdbc:postgresql://localhost:5432/taskdb), {@code PG_MCP_USER} (défaut task_readonly), {@code
 * PG_MCP_PASSWORD}.
 *
 * <p>Lecture seule, en trois couches : 1) le rôle PostgreSQL n'a que SELECT (voir
 * create-readonly-role.sql), c'est la vraie garantie ; 2) chaque appel tourne dans une transaction
 * READ ONLY annulée à la fin ; 3) l'outil query n'accepte qu'une seule instruction
 * SELECT/WITH/EXPLAIN/SHOW/VALUES/TABLE.
 */
public class PgReadOnlyMcp {

  static final String NAME = "postgres-readonly";
  static final String VERSION = "1.0.0";
  static final String DEFAULT_PROTOCOL = "2025-06-18";
  static final int MAX_ROWS = 500;
  static final int QUERY_TIMEOUT_SECONDS = 15;
  static final Set<String> ALLOWED_FIRST_KEYWORDS =
      Set.of("select", "with", "explain", "show", "values", "table");

  static PrintStream out;
  static Driver driver;

  public static void main(String[] args) throws IOException {
    out = new PrintStream(new FileOutputStream(FileDescriptor.out), true, StandardCharsets.UTF_8);
    BufferedReader in =
        new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
    String line;
    while ((line = in.readLine()) != null) {
      if (!line.isBlank()) {
        dispatch(line);
      }
    }
  }

  static void dispatch(String line) {
    Object id = null;
    Map<String, Object> msg;
    try {
      msg = Json.obj(Json.parse(line));
      id = msg.get("id");
    } catch (RuntimeException e) {
      send(error(null, -32700, "Parse error: " + e.getMessage()));
      return;
    }
    Object method = msg.get("method");
    if (!(method instanceof String m)) {
      return; // réponse du client à une requête serveur : rien à faire
    }
    boolean notification = !msg.containsKey("id");
    try {
      Object params = msg.get("params");
      Object result = handle(m, params == null ? Map.of() : Json.obj(params));
      if (!notification && result != null) {
        send(map("jsonrpc", "2.0", "id", id, "result", result));
      }
    } catch (RpcError e) {
      if (!notification) {
        send(error(id, e.code, e.getMessage()));
      }
    } catch (RuntimeException e) {
      if (!notification) {
        send(error(id, -32603, "Internal error: " + e));
      }
    }
  }

  static Object handle(String method, Map<String, Object> params) {
    switch (method) {
      case "initialize" -> {
        Object requested = params.get("protocolVersion");
        return map(
            "protocolVersion",
            requested instanceof String s ? s : DEFAULT_PROTOCOL,
            "capabilities",
            map("tools", map()),
            "serverInfo",
            map("name", NAME, "version", VERSION),
            "instructions",
            "Accès en lecture seule à PostgreSQL. list_tables puis describe_table pour lire le"
                + " schéma réel ; query pour un SELECT ponctuel.");
      }
      case "ping" -> {
        return map();
      }
      case "tools/list" -> {
        return map("tools", tools());
      }
      case "tools/call" -> {
        return callTool(params);
      }
      default -> {
        if (method.startsWith("notifications/")) {
          return null;
        }
        throw new RpcError(-32601, "Method not found: " + method);
      }
    }
  }

  // ---------------------------------------------------------------- outils

  static List<Object> tools() {
    Map<String, Object> schemaProp =
        map("type", "string", "description", "Schéma PostgreSQL (défaut : public)");
    Map<String, Object> readOnly = map("readOnlyHint", true, "openWorldHint", false);
    return List.of(
        map(
            "name", "list_tables",
            "description", "Liste les tables et vues d'un schéma.",
            "inputSchema", map("type", "object", "properties", map("schema", schemaProp)),
            "annotations", readOnly),
        map(
            "name", "describe_table",
            "description",
                "Décrit une table : colonnes (type, longueur, nullabilité, défaut, identité),"
                    + " contraintes (PK, FK, UNIQUE, CHECK) et index, tels qu'ils existent en base.",
            "inputSchema",
                map(
                    "type", "object",
                    "properties",
                        map(
                            "table", map("type", "string", "description", "Nom de la table"),
                            "schema", schemaProp),
                    "required", List.of("table")),
            "annotations", readOnly),
        map(
            "name", "query",
            "description",
                "Exécute UNE requête en lecture seule (SELECT, WITH, EXPLAIN, SHOW, VALUES, TABLE)"
                    + " dans une transaction READ ONLY. " + MAX_ROWS + " lignes au plus, timeout "
                    + QUERY_TIMEOUT_SECONDS + " s.",
            "inputSchema",
                map(
                    "type", "object",
                    "properties", map("sql", map("type", "string", "description", "Requête SQL")),
                    "required", List.of("sql")),
            "annotations", readOnly));
  }

  static Object callTool(Map<String, Object> params) {
    Object name = params.get("name");
    Object rawArgs = params.get("arguments");
    Map<String, Object> args = rawArgs == null ? Map.of() : Json.obj(rawArgs);
    String text;
    try {
      text =
          switch (String.valueOf(name)) {
            case "list_tables" -> listTables(stringArg(args, "schema", "public"));
            case "describe_table" ->
                describeTable(stringArg(args, "schema", "public"), stringArg(args, "table", null));
            case "query" -> query(stringArg(args, "sql", null));
            default -> throw new RpcError(-32602, "Outil inconnu : " + name);
          };
    } catch (RpcError e) {
      throw e;
    } catch (Exception e) {
      String detail =
          e instanceof SQLException sql && sql.getSQLState() != null
              ? "[SQLState " + sql.getSQLState() + "] " + e.getMessage()
              : e.getMessage();
      return map("content", List.of(map("type", "text", "text", detail)), "isError", true);
    }
    return map("content", List.of(map("type", "text", "text", text)), "isError", false);
  }

  static String stringArg(Map<String, Object> args, String key, String fallback) {
    Object v = args.get(key);
    if (v instanceof String s && !s.isBlank()) {
      return s;
    }
    if (fallback == null) {
      throw new IllegalArgumentException("Argument obligatoire manquant : " + key);
    }
    return fallback;
  }

  static String listTables(String schema) throws Exception {
    try (Connection c = connect()) {
      return Json.write(
          rows(
              c,
              "select table_name, table_type from information_schema.tables"
                  + " where table_schema = ? order by table_name",
              schema));
    }
  }

  static String describeTable(String schema, String table) throws Exception {
    try (Connection c = connect()) {
      List<Map<String, Object>> columns =
          rows(
              c,
              "select column_name, data_type, character_maximum_length, numeric_precision,"
                  + " numeric_scale, datetime_precision, is_nullable, column_default, is_identity,"
                  + " identity_generation from information_schema.columns"
                  + " where table_schema = ? and table_name = ? order by ordinal_position",
              schema,
              table);
      if (columns.isEmpty()) {
        throw new IllegalArgumentException(
            "Table introuvable (ou non visible par ce rôle) : " + schema + "." + table);
      }
      List<Map<String, Object>> constraints =
          rows(
              c,
              "select con.conname as name, con.contype as type,"
                  + " pg_get_constraintdef(con.oid) as definition from pg_constraint con"
                  + " join pg_class rel on rel.oid = con.conrelid"
                  + " join pg_namespace ns on ns.oid = rel.relnamespace"
                  + " where ns.nspname = ? and rel.relname = ? order by con.conname",
              schema,
              table);
      List<Map<String, Object>> indexes =
          rows(
              c,
              "select indexname, indexdef from pg_indexes"
                  + " where schemaname = ? and tablename = ? order by indexname",
              schema,
              table);
      return Json.write(
          map(
              "table", schema + "." + table,
              "columns", columns,
              "constraints", constraints,
              "indexes", indexes));
    }
  }

  static String query(String sql) throws Exception {
    String s = sql.strip();
    while (s.endsWith(";")) {
      s = s.substring(0, s.length() - 1).strip();
    }
    if (s.contains(";")) {
      throw new IllegalArgumentException("Une seule instruction par appel (pas de « ; » interne).");
    }
    String first = s.split("\\s+", 2)[0].toLowerCase(Locale.ROOT);
    if (!ALLOWED_FIRST_KEYWORDS.contains(first)) {
      throw new IllegalArgumentException(
          "Refusé : seules les requêtes SELECT, WITH, EXPLAIN, SHOW, VALUES et TABLE sont"
              + " acceptées.");
    }
    try (Connection c = connect();
        Statement st = c.createStatement()) {
      st.setQueryTimeout(QUERY_TIMEOUT_SECONDS);
      st.setMaxRows(MAX_ROWS + 1);
      if (!st.execute(s)) {
        return "Requête exécutée, aucun résultat.";
      }
      try (ResultSet rs = st.getResultSet()) {
        List<Map<String, Object>> rows = read(rs);
        boolean truncated = rows.size() > MAX_ROWS;
        if (truncated) {
          rows = rows.subList(0, MAX_ROWS);
        }
        return Json.write(map("rows", rows, "rowCount", rows.size(), "truncated", truncated));
      }
    }
  }

  // ------------------------------------------------------------ connexion

  /** Connexion dans une transaction READ ONLY, annulée (rollback) à la fermeture. */
  static Connection connect() throws Exception {
    String url = env("PG_MCP_URL", "jdbc:postgresql://localhost:5432/taskdb");
    Properties props = new Properties();
    props.setProperty("user", env("PG_MCP_USER", "task_readonly"));
    String password = System.getenv("PG_MCP_PASSWORD");
    if (password != null && !password.isEmpty()) {
      props.setProperty("password", password);
    }
    props.setProperty("readOnly", "true");
    props.setProperty("readOnlyMode", "always");
    props.setProperty("ApplicationName", NAME);
    props.setProperty("connectTimeout", "10");
    Connection raw = driver().connect(url, props);
    if (raw == null) {
      throw new SQLException("URL JDBC non reconnue par le driver PostgreSQL : " + url);
    }
    raw.setAutoCommit(false);
    raw.setReadOnly(true);
    try (Statement st = raw.createStatement()) {
      st.execute("SET TRANSACTION READ ONLY");
    }
    return (Connection)
        java.lang.reflect.Proxy.newProxyInstance(
            PgReadOnlyMcp.class.getClassLoader(),
            new Class<?>[] {Connection.class},
            (proxy, m, a) -> {
              if (m.getName().equals("close")) {
                try {
                  raw.rollback();
                } finally {
                  raw.close();
                }
                return null;
              }
              try {
                return m.invoke(raw, a);
              } catch (java.lang.reflect.InvocationTargetException e) {
                throw e.getCause();
              }
            });
  }

  static synchronized Driver driver() throws Exception {
    if (driver == null) {
      Path jar = locateDriverJar();
      URLClassLoader loader =
          new URLClassLoader(
              new URL[] {jar.toUri().toURL()}, PgReadOnlyMcp.class.getClassLoader());
      driver =
          (Driver)
              Class.forName("org.postgresql.Driver", true, loader)
                  .getDeclaredConstructor()
                  .newInstance();
    }
    return driver;
  }

  static Path locateDriverJar() throws IOException {
    String explicit = System.getenv("PG_MCP_DRIVER_JAR");
    if (explicit != null && !explicit.isBlank()) {
      return Path.of(explicit);
    }
    Path base =
        Path.of(
            System.getProperty("user.home"), ".m2", "repository", "org", "postgresql", "postgresql");
    String hint =
        "Driver PostgreSQL introuvable dans "
            + base
            + " : lancez une fois ./mvnw test, ou définissez PG_MCP_DRIVER_JAR.";
    try (var dirs = Files.list(base)) {
      return dirs.filter(Files::isDirectory)
          .map(d -> d.resolve("postgresql-" + d.getFileName() + ".jar"))
          .filter(Files::isRegularFile)
          .max(Comparator.comparing(p -> p.getParent().getFileName().toString(), VERSION_ORDER))
          .orElseThrow(() -> new IOException(hint));
    } catch (NoSuchFileException e) {
      throw new IOException(hint);
    }
  }

  static final Comparator<String> VERSION_ORDER =
      (a, b) -> {
        String[] x = a.split("\\D+");
        String[] y = b.split("\\D+");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
          long u = i < x.length && !x[i].isEmpty() ? Long.parseLong(x[i]) : 0;
          long v = i < y.length && !y[i].isEmpty() ? Long.parseLong(y[i]) : 0;
          if (u != v) {
            return Long.compare(u, v);
          }
        }
        return a.compareTo(b);
      };

  static List<Map<String, Object>> rows(Connection c, String sql, String... params)
      throws SQLException {
    try (PreparedStatement ps = c.prepareStatement(sql)) {
      ps.setQueryTimeout(QUERY_TIMEOUT_SECONDS);
      for (int i = 0; i < params.length; i++) {
        ps.setString(i + 1, params[i]);
      }
      try (ResultSet rs = ps.executeQuery()) {
        return read(rs);
      }
    }
  }

  static List<Map<String, Object>> read(ResultSet rs) throws SQLException {
    ResultSetMetaData md = rs.getMetaData();
    List<Map<String, Object>> rows = new ArrayList<>();
    while (rs.next()) {
      Map<String, Object> row = new LinkedHashMap<>();
      for (int i = 1; i <= md.getColumnCount(); i++) {
        Object v = rs.getObject(i);
        if (v instanceof byte[] bytes) {
          v = "bytea(" + bytes.length + " octets)";
        } else if (v != null
            && !(v instanceof Number)
            && !(v instanceof Boolean)
            && !(v instanceof String)) {
          v = v.toString();
        }
        row.put(md.getColumnLabel(i), v);
      }
      rows.add(row);
    }
    return rows;
  }

  static String env(String key, String fallback) {
    String v = System.getenv(key);
    return v == null || v.isBlank() ? fallback : v;
  }

  // -------------------------------------------------------------- JSON-RPC

  static void send(Map<String, Object> message) {
    synchronized (out) {
      out.print(Json.write(message));
      out.print('\n');
      out.flush();
    }
  }

  static Map<String, Object> error(Object id, int code, String message) {
    return map("jsonrpc", "2.0", "id", id, "error", map("code", code, "message", message));
  }

  static Map<String, Object> map(Object... kv) {
    Map<String, Object> m = new LinkedHashMap<>();
    for (int i = 0; i < kv.length; i += 2) {
      m.put((String) kv[i], kv[i + 1]);
    }
    return m;
  }

  static final class RpcError extends RuntimeException {
    final int code;

    RpcError(int code, String message) {
      super(message);
      this.code = code;
    }
  }

  /** JSON minimal (RFC 8259) : pas de dépendance externe. */
  static final class Json {

    static Object parse(String s) {
      Parser p = new Parser(s);
      Object v = p.value();
      p.ws();
      if (p.i != s.length()) {
        throw p.err("contenu en trop");
      }
      return v;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> obj(Object o) {
      if (o instanceof Map<?, ?> m) {
        return (Map<String, Object>) m;
      }
      throw new IllegalArgumentException("objet JSON attendu");
    }

    static String write(Object v) {
      StringBuilder b = new StringBuilder();
      write(b, v);
      return b.toString();
    }

    static void write(StringBuilder b, Object v) {
      if (v == null) {
        b.append("null");
      } else if (v instanceof String s) {
        string(b, s);
      } else if (v instanceof Boolean) {
        b.append(v);
      } else if (v instanceof Double || v instanceof Float) {
        double d = ((Number) v).doubleValue();
        if (Double.isFinite(d)) {
          b.append(v);
        } else {
          string(b, v.toString());
        }
      } else if (v instanceof Number) {
        b.append(v);
      } else if (v instanceof Map<?, ?> m) {
        b.append('{');
        boolean first = true;
        for (Map.Entry<?, ?> e : m.entrySet()) {
          if (!first) {
            b.append(',');
          }
          first = false;
          string(b, String.valueOf(e.getKey()));
          b.append(':');
          write(b, e.getValue());
        }
        b.append('}');
      } else if (v instanceof Collection<?> c) {
        b.append('[');
        boolean first = true;
        for (Object o : c) {
          if (!first) {
            b.append(',');
          }
          first = false;
          write(b, o);
        }
        b.append(']');
      } else {
        string(b, v.toString());
      }
    }

    static void string(StringBuilder b, String s) {
      b.append('"');
      for (int i = 0; i < s.length(); i++) {
        char c = s.charAt(i);
        switch (c) {
          case '"' -> b.append("\\\"");
          case '\\' -> b.append("\\\\");
          case '\n' -> b.append("\\n");
          case '\r' -> b.append("\\r");
          case '\t' -> b.append("\\t");
          case '\b' -> b.append("\\b");
          case '\f' -> b.append("\\f");
          default -> {
            if (c < 0x20) {
              b.append(String.format("\\u%04x", (int) c));
            } else {
              b.append(c);
            }
          }
        }
      }
      b.append('"');
    }

    static final class Parser {
      final String s;
      int i;

      Parser(String s) {
        this.s = s;
      }

      IllegalArgumentException err(String what) {
        return new IllegalArgumentException("JSON invalide (" + what + ") à la position " + i);
      }

      void ws() {
        while (i < s.length() && " \t\r\n".indexOf(s.charAt(i)) >= 0) {
          i++;
        }
      }

      Object value() {
        ws();
        if (i >= s.length()) {
          throw err("fin inattendue");
        }
        char c = s.charAt(i);
        return switch (c) {
          case '{' -> object();
          case '[' -> array();
          case '"' -> string();
          case 't' -> literal("true", Boolean.TRUE);
          case 'f' -> literal("false", Boolean.FALSE);
          case 'n' -> literal("null", null);
          default -> number();
        };
      }

      Object literal(String word, Object v) {
        if (!s.startsWith(word, i)) {
          throw err("littéral");
        }
        i += word.length();
        return v;
      }

      Map<String, Object> object() {
        Map<String, Object> m = new LinkedHashMap<>();
        i++;
        ws();
        if (i < s.length() && s.charAt(i) == '}') {
          i++;
          return m;
        }
        while (true) {
          ws();
          if (i >= s.length() || s.charAt(i) != '"') {
            throw err("clé attendue");
          }
          String key = string();
          ws();
          expect(':');
          m.put(key, value());
          ws();
          if (i < s.length() && s.charAt(i) == ',') {
            i++;
          } else {
            expect('}');
            return m;
          }
        }
      }

      List<Object> array() {
        List<Object> list = new ArrayList<>();
        i++;
        ws();
        if (i < s.length() && s.charAt(i) == ']') {
          i++;
          return list;
        }
        while (true) {
          list.add(value());
          ws();
          if (i < s.length() && s.charAt(i) == ',') {
            i++;
          } else {
            expect(']');
            return list;
          }
        }
      }

      String string() {
        StringBuilder b = new StringBuilder();
        i++;
        while (true) {
          if (i >= s.length()) {
            throw err("chaîne non terminée");
          }
          char c = s.charAt(i++);
          if (c == '"') {
            return b.toString();
          }
          if (c != '\\') {
            b.append(c);
            continue;
          }
          if (i >= s.length()) {
            throw err("échappement");
          }
          char e = s.charAt(i++);
          switch (e) {
            case '"', '\\', '/' -> b.append(e);
            case 'b' -> b.append('\b');
            case 'f' -> b.append('\f');
            case 'n' -> b.append('\n');
            case 'r' -> b.append('\r');
            case 't' -> b.append('\t');
            case 'u' -> {
              if (i + 4 > s.length()) {
                throw err("\\u");
              }
              b.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
              i += 4;
            }
            default -> throw err("échappement inconnu");
          }
        }
      }

      BigDecimal number() {
        int start = i;
        while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) {
          i++;
        }
        if (start == i) {
          throw err("valeur inattendue");
        }
        try {
          return new BigDecimal(s.substring(start, i));
        } catch (NumberFormatException ex) {
          throw err("nombre");
        }
      }

      void expect(char c) {
        if (i >= s.length() || s.charAt(i) != c) {
          throw err("'" + c + "' attendu");
        }
        i++;
      }
    }
  }
}
