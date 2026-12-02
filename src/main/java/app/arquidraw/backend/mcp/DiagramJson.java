package app.arquidraw.backend.mcp;

import app.arquidraw.backend.model.ColumnReference;
import app.arquidraw.backend.model.DiagramData;
import app.arquidraw.backend.model.Relation;
import app.arquidraw.backend.model.TableColumn;
import app.arquidraw.backend.model.TableSchema;
import java.util.List;
import java.util.Map;
import java.util.Set;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.ObjectReader;

/**
 * Lectura tolerante del JSON del proyecto. A diferencia de la conversion
 * estricta, un campo numerico primitivo ausente o nulo no rompe la importacion:
 * se usa el valor por defecto (0) y el constructor del record lo normaliza.
 * Asi un fragmento parcial puede importarse con {@code merge: true}.
 */
final class DiagramJson {

    private DiagramJson() {
    }

    static DiagramData parse(ObjectMapper mapper, String json) {
        JsonNode root = mapper.readTree(json);
        JsonNode diagram = root.has("diagram") ? root.get("diagram") : root;
        return convert(mapper, diagram, DiagramData.class);
    }

    /** Acepta un String JSON o el objeto ya deserializado (util en {@code batch}). */
    static DiagramData parse(ObjectMapper mapper, Object value) {
        if (value instanceof String json) {
            return parse(mapper, json);
        }
        JsonNode root = mapper.valueToTree(value);
        JsonNode diagram = root.has("diagram") ? root.get("diagram") : root;
        return convert(mapper, diagram, DiagramData.class);
    }

    static <T> T convert(ObjectMapper mapper, Object value, Class<T> type) {
        ObjectReader reader = mapper.reader()
                .without(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                .forType(type);
        JsonNode node = mapper.valueToTree(value);
        return reader.readValue(node);
    }

    static TableSchema table(ObjectMapper mapper, Object value) {
        if (value == null) {
            return null;
        }
        if (!(value instanceof Map<?, ?> raw)) {
            throw new IllegalArgumentException("'table' debe ser un objeto { columns: [...] }.");
        }
        checkFields(raw, TableSchema.FIELDS, "table");
        Object columns = raw.get("columns");
        if (columns == null) {
            return convert(mapper, value, TableSchema.class);
        }
        if (!(columns instanceof List<?> list)) {
            throw new IllegalArgumentException("table.columns debe ser una lista.");
        }
        for (int i = 0; i < list.size(); i++) {
            Object column = list.get(i);
            if (!(column instanceof Map<?, ?> item)) {
                throw new IllegalArgumentException("table.columns[" + i + "] debe ser un objeto.");
            }
            checkFields(item, TableColumn.FIELDS, "table.columns[" + i + "]");
            Object reference = item.get("references");
            if (reference instanceof Map<?, ?> ref) {
                checkFields(ref, ColumnReference.FIELDS, "table.columns[" + i + "].references");
            } else if (reference != null) {
                throw new IllegalArgumentException(
                        "table.columns[" + i + "].references debe ser un objeto.");
            }
        }
        return convert(mapper, value, TableSchema.class);
    }

    static Relation relation(ObjectMapper mapper, Object value) {
        if (value == null) {
            return null;
        }
        if (!(value instanceof Map<?, ?> raw)) {
            throw new IllegalArgumentException(
                    "'relation' debe ser un objeto { cardinality, identifying }.");
        }
        checkFields(raw, Relation.FIELDS, "relation");
        return convert(mapper, value, Relation.class);
    }

    private static void checkFields(Map<?, ?> raw, Set<String> allowed, String label) {
        List<String> unknown = raw.keySet().stream()
                .map(String::valueOf)
                .filter(key -> !allowed.contains(key))
                .sorted()
                .toList();
        if (!unknown.isEmpty()) {
            throw new IllegalArgumentException(label + ": campos desconocidos "
                    + String.join(", ", unknown) + ". Aceptados: " + String.join(", ", allowed));
        }
    }
}
