package app.arquidraw.backend.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.arquidraw.backend.model.DiagramConnection;
import app.arquidraw.backend.model.DiagramData;
import app.arquidraw.backend.model.DiagramNode;
import app.arquidraw.backend.model.Point;
import app.arquidraw.backend.model.PortRef;
import app.arquidraw.backend.service.RoomManager;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

/** Fase 7: ayudas de diseno y exportaciones. */
class DiagramMcpToolsPhase7Test {

    private final ObjectMapper mapper = new ObjectMapper();
    private RoomManager rooms;
    private DiagramMcpTools tools;

    @BeforeEach
    void setUp() {
        rooms = new RoomManager(event -> {
        });
        tools = new DiagramMcpTools(rooms, mapper);
    }

    @Test
    void suggestPositionEvitaNodosOcupadosYSnapARejilla() {
        DiagramData data = new DiagramData("Demo", "grid", 10,
                List.of(node("n_a", 100, 100, "A"), node("n_b", 320, 100, "B")),
                List.of(), Map.of());
        rooms.defaultRoom().replace(data, "test");

        Map<String, Object> result = tools.suggestPosition("n_a", "right",
                Map.of("width", 160, "height", 80), null, null);

        double x = ((Number) result.get("x")).doubleValue();
        double y = ((Number) result.get("y")).doubleValue();
        assertThat(result).containsEntry("free", true).containsEntry("side", "right");
        assertThat(x).isGreaterThanOrEqualTo(260);
        assertThat(x % 10).isZero();
        assertThat(y % 10).isZero();
        assertThat(overlaps(x, y, 160, 80, 100, 100, 160, 80)).isFalse();
        assertThat(overlaps(x, y, 160, 80, 320, 100, 160, 80)).isFalse();
    }

    @Test
    void suggestPositionValidaLadoYTamano() {
        rooms.defaultRoom().replace(new DiagramData("Demo", "grid", 10,
                List.of(node("n_a", 100, 100, "A")), List.of(), Map.of()), "test");

        assertThatThrownBy(() -> tools.suggestPosition("n_a", "diagonal", null, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Lado invalido");
        assertThatThrownBy(() -> tools.suggestPosition("n_a", "right",
                Map.of("width", 0), null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("mayor que 0");
        assertThatThrownBy(() -> tools.suggestPosition("n_a", "right",
                Map.of("depth", 10), null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("width y height");
        assertThatThrownBy(() -> tools.suggestPosition("n_x", "right", null, null, null))
                .isInstanceOf(java.util.NoSuchElementException.class);
    }

    @Test
    void routeConnectionRodeaObstaculoYGuardaWaypoint() {
        DiagramNode a = node("n_a", 100, 100, "A");
        DiagramNode b = node("n_b", 600, 300, "B");
        DiagramNode obstacle = node("n_obs", 350, 150, "Obstaculo");
        obstacle = new DiagramNode(obstacle.id(), obstacle.x(), obstacle.y(), obstacle.width(),
                150, obstacle.label(), "", "", "", "rounded", "#ffffff", "#8a93a6", "#1f2430", "",
                obstacle.ports());
        DiagramConnection connection = new DiagramConnection("c_1", new PortRef("n_a", "right"),
                new PortRef("n_b", "left"), "", "orthogonal", "solid", "none", "end", "#7c8aa3",
                2);
        rooms.defaultRoom().replace(new DiagramData("Demo", "grid", 10,
                List.of(a, b, obstacle), List.of(connection), Map.of()), "test");

        Map<String, Object> result = tools.routeConnection("c_1", null, false, null, null);

        assertThat(result).containsEntry("ok", true).containsEntry("crossesNodes", false);
        assertThat((List<?>) result.get("waypoints")).hasSize(1);
        assertThat((List<?>) result.get("points")).hasSize(4);
        assertThat((Integer) result.get("bends")).isEqualTo(2);
        List<Point> points = rooms.defaultRoom().current().connection("c_1").waypoints();
        assertThat(points).hasSize(1);
        double laneX = points.get(0).x();
        assertThat(laneX < 350 || laneX > 470).isTrue();
        assertThat((List<?>) result.get("waypoints")).hasSize(1);
    }

    @Test
    void routeConnectionLimpiaWaypointsCuandoEsRecta() {
        DiagramConnection connection = new DiagramConnection("c_1", new PortRef("n_a", "right"),
                new PortRef("n_b", "left"), "", "orthogonal", "solid", "none", "end", "#7c8aa3",
                2, List.of(new Point(300, 130)));
        rooms.defaultRoom().replace(new DiagramData("Demo", "grid", 10,
                List.of(node("n_a", 100, 100, "A"), node("n_b", 500, 100, "B")),
                List.of(connection), Map.of()), "test");

        Map<String, Object> result = tools.routeConnection("c_1", null, false, null, null);

        assertThat(result).containsEntry("crossesNodes", false);
        assertThat((List<?>) result.get("waypoints")).isEmpty();
        assertThat((List<?>) result.get("points")).hasSize(2);
        assertThat(rooms.defaultRoom().current().connection("c_1").waypoints()).isEmpty();
    }

    @Test
    void exportDocsDevuelveArchivosMdUnicosEIncluyeSubniveles() {
        DiagramNode api = node("n_api", 20, 20, "API Gateway").withDocumentation("",
                "# API\n\nPuerta de entrada.\n");
        DiagramNode db = node("n_db", 220, 20, "Base de Datos").withDocumentation("",
                "# Base\n");
        DiagramNode api2 = node("n_api2", 420, 20, "API Gateway").withDocumentation("",
                "# Otra API\n");
        DiagramNode link = node("n_link", 620, 20, "Servicio externo")
                .withDocumentation("https://example.com/docs", "");
        DiagramNode child = node("n_child", 20, 20, "Interno").withDocumentation("",
                "# Interno\n");
        DiagramData childLevel = new DiagramData("Interno", "grid", 10, List.of(child),
                List.of(), Map.of());
        rooms.defaultRoom().replace(new DiagramData("Demo", "grid", 10,
                List.of(api, db, api2, link), List.of(),
                Map.of("lv_child", childLevel)), "test");

        Map<String, Object> result = tools.exportDocs("md", null, null);

        assertThat(result).containsEntry("format", "md").containsEntry("count", 5);
        @SuppressWarnings("unchecked")
        Map<String, String> files = (Map<String, String>) result.get("files");
        assertThat(files).containsKeys("API-Gateway.md", "API-Gateway-2.md",
                "Base-de-Datos.md", "Servicio-externo.md", "Interno.md");
        assertThat(files.get("API-Gateway.md")).contains("Puerta de entrada");
        assertThat(files.get("Servicio-externo.md")).contains("https://example.com/docs");
    }

    @Test
    void exportDocsZipContieneLasMismasFichas() throws Exception {
        DiagramNode api = node("n_api", 20, 20, "API Gateway").withDocumentation("", "# API\n");
        rooms.defaultRoom().replace(new DiagramData("Demo", "grid", 10, List.of(api),
                List.of(), Map.of()), "test");

        Map<String, Object> result = tools.exportDocs("zip", null, null);

        assertThat(result).containsEntry("format", "zip").containsEntry("count", 1);
        byte[] zip = Base64.getDecoder().decode((String) result.get("data"));
        List<String> names = new ArrayList<>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            ZipEntry entry;
            while ((entry = in.getNextEntry()) != null) {
                names.add(entry.getName());
            }
        }
        assertThat(names).containsExactly("API-Gateway.md");
    }

    @Test
    void exportImageDevuelveSvgYPngEnBase64() {
        DiagramConnection connection = new DiagramConnection("c_1", new PortRef("n_a", "right"),
                new PortRef("n_b", "left"), "", "orthogonal", "solid", "none", "end", "#7c8aa3",
                2);
        rooms.defaultRoom().replace(new DiagramData("Demo", "grid", 10,
                List.of(node("n_a", 100, 100, "A"), node("n_b", 500, 100, "B")),
                List.of(connection), Map.of()), "test");

        Map<String, Object> svgResult = tools.exportImage("svg", null, "dark", null);
        String svg = new String(Base64.getDecoder().decode((String) svgResult.get("data")),
                StandardCharsets.UTF_8);
        assertThat(svgResult).containsEntry("mime", "image/svg+xml")
                .containsEntry("format", "svg");
        assertThat(svg).startsWith("<svg").contains("#0f1720").contains(">A<")
                .contains(">B<");

        Map<String, Object> pngResult = tools.exportImage("png", null, "light", null);
        byte[] png = Base64.getDecoder().decode((String) pngResult.get("data"));
        assertThat(pngResult).containsEntry("mime", "image/png");
        assertThat(png[0] & 0xFF).isEqualTo(0x89);
        assertThat(png[1]).isEqualTo((byte) 'P');
        assertThat(png[2]).isEqualTo((byte) 'N');
        assertThat(png[3]).isEqualTo((byte) 'G');
    }

    @Test
    void exportImageValidaFormatoYTema() {
        rooms.defaultRoom().replace(new DiagramData("Demo", "grid", 10,
                List.of(node("n_a", 100, 100, "A")), List.of(), Map.of()), "test");

        assertThatThrownBy(() -> tools.exportImage("pdf", null, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Formato invalido");
        assertThatThrownBy(() -> tools.exportImage("svg", null, "neon", null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Tema invalido");
        assertThatThrownBy(() -> tools.exportDocs("pdf", null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Formato invalido");
    }

    private static DiagramNode node(String id, double x, double y, String label) {
        return new DiagramNode(id, x, y, 160, 80, label, "", "", "", "rounded", "#ffffff",
                "#8a93a6", "#1f2430", "", List.of("top", "right", "bottom", "left"));
    }

    private static boolean overlaps(double x, double y, double w, double h, double ox, double oy,
            double ow, double oh) {
        return x < ox + ow && x + w > ox && y < oy + oh && y + h > oy;
    }
}
