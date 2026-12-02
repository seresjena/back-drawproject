package app.arquidraw.backend.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.arquidraw.backend.model.ColumnReference;
import app.arquidraw.backend.model.DiagramConnection;
import app.arquidraw.backend.model.DiagramData;
import app.arquidraw.backend.model.DiagramNode;
import app.arquidraw.backend.model.PortRef;
import app.arquidraw.backend.model.Relation;
import app.arquidraw.backend.model.TableColumn;
import app.arquidraw.backend.model.TableSchema;
import app.arquidraw.backend.service.DiagramMerger;
import app.arquidraw.backend.service.DiagramValidator;
import app.arquidraw.backend.service.RevisionConflictException;
import app.arquidraw.backend.service.RoomManager;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class DiagramMcpToolsPhase8Test {

    private final ObjectMapper mapper = new ObjectMapper();
    private RoomManager rooms;
    private DiagramMcpTools tools;

    @BeforeEach
    void setUp() {
        rooms = new RoomManager(event -> {
        });
        tools = new DiagramMcpTools(rooms, mapper);
        rooms.defaultRoom().replace(new DiagramData("Demo", "grid", 10,
                List.of(node("n_users", 20, 20, "users"), node("n_roles", 320, 20, "roles")),
                List.of(), Map.of()), "test");
    }

    @Test
    void addNodeGuardaTableYAddConnectionGuardaRelation() {
        Map<String, Object> result = tools.addNode("pagos", "", "PostgreSQL", "Tabla de pagos", null,
                20d, 220d, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, table(
                        Map.of("name", "id", "type", "INT", "pk", true),
                        Map.of("name", "importe"),
                        Map.of("name", "estado", "type", "VARCHAR(40)", "default", "'pendiente'")),
                null, false, null, null);
        String id = (String) result.get("id");

        Map<String, Object> relation = Map.of("cardinality", "1:N", "identifying", true);
        Map<String, Object> connection = tools.addConnection("n_users", id, null, null, "fk_pago",
                null, null, null, null, null, null, null, relation, null, false, null, null);

        DiagramNode added = rooms.defaultRoom().current().node(id);
        assertThat(added.table()).isNotNull();
        assertThat(added.table().columns()).hasSize(3);
        assertThat(added.table().columns().get(0).pk()).isTrue();
        assertThat(added.table().columns().get(1).type()).isEqualTo("VARCHAR(255)");
        assertThat(added.table().columns().get(2).defaultValue()).isEqualTo("'pendiente'");
        DiagramConnection created =
                rooms.defaultRoom().current().connection((String) connection.get("id"));
        assertThat(created.relation().cardinality()).isEqualTo("1:N");
        assertThat(created.relation().identifying()).isTrue();
    }

    @Test
    void updateNodeYUpdateConnectionConservanOObliganSegunElObjeto() {
        DiagramNode base = rooms.defaultRoom().current().node("n_users")
                .withTable(new TableSchema(List.of(new TableColumn("id", "INT", true, false, false,
                        null, null))));
        DiagramConnection connection = new DiagramConnection("c_fk", new PortRef("n_users", "right"),
                new PortRef("n_roles", "left"), "fk", null, null, null, null, null, 2, List.of(),
                new Relation("1:N", false));
        rooms.defaultRoom().replace(new DiagramData("Demo", "grid", 10,
                List.of(base, rooms.defaultRoom().current().node("n_roles")), List.of(connection),
                Map.of()), "test");

        tools.updateNode("n_users", null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null,
                null, false, null, null);
        assertThat(rooms.defaultRoom().current().node("n_users").table()).isNotNull();

        tools.updateNode("n_users", null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, Map.of(),
                null, false, null, null);
        assertThat(rooms.defaultRoom().current().node("n_users").table()).isNull();

        tools.updateConnection("c_fk", null, null, null, null, null, null, null, null, null, null,
                false, null, null);
        assertThat(rooms.defaultRoom().current().connection("c_fk").relation()).isNotNull();

        tools.updateConnection("c_fk", null, null, null, null, null, null, null, null, Map.of(),
                null, false, null, null);
        assertThat(rooms.defaultRoom().current().connection("c_fk").relation()).isNull();
    }

    @Test
    void batchAplicaTableYRelationEnUnaSolaRevision() {
        long before = rooms.defaultRoom().revision();
        Map<String, Object> addNode = new LinkedHashMap<>();
        addNode.put("tool", "add_node");
        addNode.put("id", "n_batch");
        addNode.put("label", "audit");
        addNode.put("table", Map.of("columns", List.of(Map.of("name", "id", "pk", true))));
        Map<String, Object> addConnection = new LinkedHashMap<>();
        addConnection.put("tool", "add_connection");
        addConnection.put("id", "c_batch");
        addConnection.put("from", "n_users");
        addConnection.put("to", "n_batch");
        addConnection.put("relation", Map.of("cardinality", "N:M"));
        Map<String, Object> updateNodes = new LinkedHashMap<>();
        updateNodes.put("tool", "update_nodes");
        updateNodes.put("ids", List.of("n_batch"));
        updateNodes.put("table", Map.of("columns", List.of(Map.of("name", "otro", "type", "TEXT"))));
        Map<String, Object> updateConnections = new LinkedHashMap<>();
        updateConnections.put("tool", "update_connections");
        updateConnections.put("ids", List.of("c_batch"));
        updateConnections.put("relation", Map.of("cardinality", "1:1", "identifying", true));

        Map<String, Object> result = tools.batch(List.of(addNode, addConnection, updateNodes,
                updateConnections), false, null, null);

        assertThat(result).containsEntry("ok", true);
        assertThat(((Number) result.get("revision")).longValue()).isEqualTo(before + 1);
        assertThat(rooms.defaultRoom().current().node("n_batch").table().columns().get(0).name())
                .isEqualTo("otro");
        assertThat(rooms.defaultRoom().current().connection("c_batch").relation().cardinality())
                .isEqualTo("1:1");
    }

    @Test
    void importSchemaSqlCreaTablasColumnasYFk() {
        String sql = "CREATE TABLE roles (id INT PRIMARY KEY, name VARCHAR(80) UNIQUE NOT NULL);"
                + "CREATE TABLE users (id INT PRIMARY KEY, email VARCHAR(120) DEFAULT 'x',"
                + " role_id INT, CONSTRAINT fk_role FOREIGN KEY (role_id) REFERENCES roles(id),"
                + " manager_id INT);"
                + "ALTER TABLE users ADD CONSTRAINT fk_manager FOREIGN KEY (manager_id)"
                + " REFERENCES roles(id);";

        Map<String, Object> result = tools.importSchema(sql, null, null, false, null, null);

        assertThat(result).containsEntry("ok", true).containsEntry("tables", 2)
                .containsEntry("relations", 2);
        DiagramNode roles = nodeByLabel("roles");
        DiagramNode users = nodeByLabel("users");
        assertThat(roles.shape()).isEqualTo("table");
        assertThat(users.shape()).isEqualTo("table");
        assertThat(roles.table().columns().get(0).pk()).isTrue();
        assertThat(roles.table().columns().get(1).unique()).isTrue();
        assertThat(roles.table().columns().get(1).nullable()).isFalse();
        assertThat(users.table().columns().get(1).defaultValue()).isEqualTo("'x'");
        assertThat(users.table().columns().get(2).references())
                .isEqualTo(new ColumnReference(roles.id(), "id"));
        assertThat(rooms.defaultRoom().current().connections()).hasSize(2);
        assertThat(rooms.defaultRoom().snapshots()).anySatisfy(
                snapshot -> assertThat(snapshot.auto()).isTrue());
    }

    @Test
    void importSchemaDbmlCreaRelaciones() {
        String dbml = "Table roles {\n"
                + "  id int [pk]\n"
                + "  name varchar(80) [unique]\n"
                + "}\n"
                + "Table users {\n"
                + "  id int [pk]\n"
                + "  role_id int\n"
                + "}\n"
                + "Ref: users.role_id > roles.id\n";

        Map<String, Object> result = tools.importSchema(null, dbml, null, false, null, null);

        assertThat(result).containsEntry("tables", 2).containsEntry("relations", 1);
        DiagramNode roles = nodeByLabel("roles");
        DiagramNode users = nodeByLabel("users");
        assertThat(users.table().columns().get(1).references())
                .isEqualTo(new ColumnReference(roles.id(), "id"));
        DiagramConnection connection = rooms.defaultRoom().current().connections().get(0);
        assertThat(connection.from().nodeId()).isEqualTo(roles.id());
        assertThat(connection.to().nodeId()).isEqualTo(users.id());
        assertThat(connection.relation().cardinality()).isEqualTo("1:N");
    }

    @Test
    void exportSchemaDevuelveSqlDbmlYMermaid() {
        String sql = "CREATE TABLE roles (id INT PRIMARY KEY, name VARCHAR(80));"
                + "CREATE TABLE users (id INT PRIMARY KEY, role_id INT,"
                + " FOREIGN KEY (role_id) REFERENCES roles(id));";
        tools.importSchema(sql, null, null, false, null, null);

        String sqlText = (String) tools.exportSchema("sql", null, null).get("data");
        String dbmlText = (String) tools.exportSchema("dbml", null, null).get("data");
        String mermaidText = (String) tools.exportSchema("mermaid", null, null).get("data");

        assertThat(sqlText).contains("CREATE TABLE `roles`").contains("PRIMARY KEY (`id`)")
                .contains("FOREIGN KEY (`role_id`) REFERENCES `roles` (`id`)");
        assertThat(dbmlText).contains("Table \"roles\"").contains("Ref: \"users\" > \"roles\"");
        assertThat(mermaidText).startsWith("erDiagram").contains("ROLES||..o{USERS");
        Map<String, Object> roundTrip = tools.importSchema(sqlText, null, null, false, null, null);
        assertThat(roundTrip).containsEntry("tables", 2).containsEntry("relations", 1);
    }

    @Test
    void validateDetectaErroresERNoCorregibles() {
        TableColumn duplicatedId = new TableColumn("id", "INT", true, false, false, null, null);
        TableSchema broken = new TableSchema(List.of(duplicatedId,
                new TableColumn("ID", "INT", true, false, false, null,
                        new ColumnReference("n_missing", "id"))));
        TableSchema orphanColumn = new TableSchema(List.of(new TableColumn("parent_id", "INT", false,
                null, false, null, new ColumnReference("n_a", "inexistente"))));
        rooms.defaultRoom().replace(new DiagramData("Demo", "grid", 10,
                List.of(node("n_a", 20, 20, "A").withTable(broken),
                        node("n_b", 320, 20, "B").withTable(orphanColumn)),
                List.of(), Map.of()), "test");

        Map<String, Object> result = tools.validate(false, false, null, null);

        assertThat(result).containsEntry("valid", false);
        List<?> issues = (List<?>) result.get("issues");
        assertThat(issues).hasSize(4).allSatisfy(issue ->
                assertThat(((DiagramValidator.Issue) issue).fixable()).isFalse());
        assertThat(issues.stream().map(issue -> ((DiagramValidator.Issue) issue).code()).toList())
                .contains("duplicate_column", "multiple_primary_keys", "fk_missing_table",
                        "fk_missing_column");
    }

    @Test
    void mergeConservaTableYRelationCuandoIncomingEsNulo() {
        DiagramNode base = node("n_a", 20, 20, "A").withTable(new TableSchema(List.of(
                new TableColumn("id", "INT", true, false, false, null, null))));
        DiagramConnection connection = new DiagramConnection("c_fk", new PortRef("n_a", "right"),
                new PortRef("n_b", "left"), "fk", null, null, null, null, null, 2, List.of(),
                new Relation("1:N", true));
        DiagramData current = new DiagramData("Demo", "grid", 10,
                List.of(base, node("n_b", 320, 20, "B")), List.of(connection), Map.of());
        DiagramData incoming = new DiagramData("Otro", "grid", 10,
                List.of(node("n_a", 99, 99, "A"), node("n_b", 400, 99, "B")),
                List.of(new DiagramConnection("c_fk", new PortRef("n_a", "right"),
                        new PortRef("n_b", "left"), "otra", null, null, null, null, null, 2)),
                Map.of());

        DiagramData merged = DiagramMerger.merge(current, incoming);

        assertThat(merged.node("n_a").table()).isEqualTo(base.table());
        assertThat(merged.connection("c_fk").relation()).isEqualTo(new Relation("1:N", true));
    }

    @Test
    void expectedRevisionViejoDaConflictoYSinCambios() {
        String sql = "CREATE TABLE nueva (id INT PRIMARY KEY);";
        long revision = rooms.defaultRoom().revision();

        assertThatThrownBy(() -> tools.importSchema(sql, null, null, false, revision - 1, null))
                .isInstanceOf(RevisionConflictException.class);
        assertThat(rooms.defaultRoom().revision()).isEqualTo(revision);
        assertThat(rooms.defaultRoom().current().nodes()).hasSize(2);
    }

    @Test
    void listNodesProyectaTableYRechazaCamposYOpcionesInvalidas() {
        rooms.defaultRoom().replace(new DiagramData("Demo", "grid", 10,
                List.of(node("n_a", 20, 20, "A").withTable(new TableSchema(List.of(
                        new TableColumn("id", "INT", true, false, false, null, null))))),
                List.of(), Map.of()), "test");

        List<Map<String, Object>> listed = tools.listNodes(null, List.of("id", "table"), false,
                null, null);

        assertThat(listed).hasSize(1);
        assertThat(listed.get(0).get("table")).isEqualTo(rooms.defaultRoom()
                .current().node("n_a").table());
        assertThatThrownBy(() -> tools.listNodes(null, List.of("inventado"), false, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Campos desconocidos");
        assertThatThrownBy(() -> new Relation("X:N", false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Cardinalidad invalida");
        assertThatThrownBy(() -> tools.importSchema(null, null, null, false, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Indica sql o dbml");
        assertThatThrownBy(() -> tools.exportSchema("pdf", null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Formato invalido");
    }

    @Test
    void jsonUsaDefaultComoNombreDeCampo() throws Exception {
        TableSchema schema = new TableSchema(List.of(new TableColumn("estado", "VARCHAR(20)", false,
                false, false, "'pendiente'", null)));

        String json = mapper.writeValueAsString(schema);

        assertThat(json).contains("\"default\":\"'pendiente'\"").doesNotContain("defaultValue");
        TableSchema leido = mapper.readValue(
                "{\"columns\":[{\"name\":\"estado\",\"type\":\"VARCHAR(20)\",\"default\":\"'x'\"}]}",
                TableSchema.class);
        assertThat(leido.columns().get(0).defaultValue()).isEqualTo("'x'");
    }

    private DiagramNode nodeByLabel(String label) {
        return rooms.defaultRoom().current().nodes().stream()
                .filter(node -> node.label().equals(label))
                .findFirst()
                .orElseThrow();
    }

    private static DiagramNode node(String id, double x, double y, String label) {
        return new DiagramNode(id, x, y, 160, 80, label, "", "", "", "rounded", "#ffffff",
                "#8a93a6", "#1f2430", "", List.of("top", "right", "bottom", "left"));
    }

    @SafeVarargs
    private static Map<String, Object> table(Map<String, Object>... columns) {
        return Map.of("columns", List.of(columns));
    }
}
