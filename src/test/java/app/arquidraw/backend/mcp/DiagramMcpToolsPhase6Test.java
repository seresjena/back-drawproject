package app.arquidraw.backend.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.arquidraw.backend.model.DiagramData;
import app.arquidraw.backend.model.DiagramNode;
import app.arquidraw.backend.model.NodeLinks;
import app.arquidraw.backend.service.RoomManager;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

/** Fase 6: metadatos de arquitectura y filtros de list_nodes. */
class DiagramMcpToolsPhase6Test {

    private final ObjectMapper mapper = new ObjectMapper();
    private RoomManager rooms;
    private DiagramMcpTools tools;

    @BeforeEach
    void setUp() {
        rooms = new RoomManager(event -> {
        });
        tools = new DiagramMcpTools(rooms, mapper);
        rooms.defaultRoom().replace(new DiagramData("Demo", "grid", 10,
                List.of(node("n_api", "API", "production", 1, List.of("api", "critico")),
                        node("n_db", "Base de datos", "test", 2, List.of("db")),
                        node("n_web", "Web", "planned", null, List.of("front"))),
                List.of(), Map.of()), "test");
    }

    @Test
    void addNodeGuardaYProyectaMetadatos() {
        Map<String, Object> result = tools.addNode("Pagos", null, "Java", null, null,
                20d, 20d, null, null, null, null, null, null, null, null, null, null,
                "production", 1, "Ana", List.of("pagos", "critico"),
                Map.of("repo", "https://example.com/repo", "docs", "https://example.com/docs"),
                null, null, null, null);

        String id = (String) result.get("id");
        DiagramNode added = rooms.defaultRoom().current().node(id);
        assertThat(added.status()).isEqualTo("production");
        assertThat(added.priority()).isEqualTo(1);
        assertThat(added.owner()).isEqualTo("Ana");
        assertThat(added.tags()).containsExactly("pagos", "critico");
        assertThat(added.links()).isEqualTo(new NodeLinks("https://example.com/repo", null,
                "https://example.com/docs", null));

        List<Map<String, Object>> listed = tools.listNodes(null,
                List.of("id", "status", "priority", "owner", "tags", "links"), false, null, null);
        assertThat(listed).anySatisfy(node -> {
            if (id.equals(node.get("id"))) {
                assertThat(node).containsEntry("status", "production")
                        .containsEntry("priority", 1)
                        .containsEntry("owner", "Ana");
                assertThat(node.get("tags")).isEqualTo(List.of("pagos", "critico"));
            }
        });
    }

    @Test
    void updateNodeModificaYBorraMetadatos() {
        tools.updateNode("n_api", null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, "staging", 3, "Bea", List.of("api-v2"),
                Map.of("service", "https://service.example.com"), null, null, null, null);
        DiagramNode updated = rooms.defaultRoom().current().node("n_api");
        assertThat(updated.status()).isEqualTo("staging");
        assertThat(updated.priority()).isEqualTo(3);
        assertThat(updated.owner()).isEqualTo("Bea");
        assertThat(updated.tags()).containsExactly("api-v2");
        assertThat(updated.links()).isEqualTo(new NodeLinks(null,
                "https://service.example.com", null, null));

        tools.updateNode("n_api", null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, "", 0, "", List.of(), Map.of(), null, null,
                null, null);
        DiagramNode cleared = rooms.defaultRoom().current().node("n_api");
        assertThat(cleared.status()).isEmpty();
        assertThat(cleared.priority()).isNull();
        assertThat(cleared.owner()).isEmpty();
        assertThat(cleared.tags()).isEmpty();
        assertThat(cleared.links().noValues()).isTrue();
    }

    @Test
    void listNodesFiltraPorEstadoPrioridadYEtiqueta() {
        assertThat(ids(tools.listNodes(null, List.of("id"), false,
                Map.of("status", "production"), null))).containsExactly("n_api");
        assertThat(ids(tools.listNodes(null, List.of("id"), false,
                Map.of("priority", 2), null))).containsExactly("n_db");
        assertThat(ids(tools.listNodes(null, List.of("id"), false,
                Map.of("tag", "critico"), null))).containsExactly("n_api");
        assertThat(ids(tools.listNodes(null, List.of("id"), false,
                Map.of("status", "planned", "tag", "front"), null))).containsExactly("n_web");
    }

    @Test
    void rechazaEstadoOFiltrosInvalidos() {
        assertThatThrownBy(() -> tools.addNode("Roto", null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, "inventado", null, null,
                null, null, null, null, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("status invalido");

        assertThatThrownBy(() -> tools.listNodes(null, null, false,
                Map.of("priority", "alta"), null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("priority");

        assertThatThrownBy(() -> tools.listNodes(null, null, false,
                Map.of("inventado", "x"), null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Filtro desconocido");
    }

    @Test
    void batchAplicaMetadatosYRechazaEnlacesDesconocidos() {
        Map<String, Object> add = new LinkedHashMap<>();
        add.put("tool", "add_node");
        add.put("id", "n_batch");
        add.put("label", "Batch");
        add.put("status", "staging");
        add.put("priority", 3);
        add.put("owner", "Bea");
        add.put("tags", List.of("batch"));
        add.put("links", Map.of("service", "https://service.example.com"));

        tools.batch(List.of(add), false, null, null);
        DiagramNode created = rooms.defaultRoom().current().node("n_batch");
        assertThat(created.status()).isEqualTo("staging");
        assertThat(created.priority()).isEqualTo(3);
        assertThat(created.owner()).isEqualTo("Bea");
        assertThat(created.tags()).containsExactly("batch");
        assertThat(created.links().service()).isEqualTo("https://service.example.com");

        Map<String, Object> bad = new LinkedHashMap<>();
        bad.put("tool", "add_node");
        bad.put("label", "Malo");
        bad.put("links", Map.of("inventado", "x"));
        assertThatThrownBy(() -> tools.batch(List.of(bad), false, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Enlace desconocido");
    }

    private static List<String> ids(List<Map<String, Object>> nodes) {
        return nodes.stream().map(node -> (String) node.get("id")).toList();
    }

    private static DiagramNode node(String id, String label, String status, Integer priority,
            List<String> tags) {
        DiagramNode base = new DiagramNode(id, 20, 20, 160, 64, label, "", "", "", "", "",
                "rounded", "#ffffff", "#8a93a6", "#1f2430", "",
                List.of("top", "right", "bottom", "left"), "", null);
        return base.withMetadata(status, priority, "Ana", tags, NodeLinks.empty());
    }
}
