package app.arquidraw.backend.model;

import java.util.List;

/**
 * Metadatos de arquitectura de un nodo. En una actualizacion, un campo
 * {@code null} significa "no cambiar"; una cadena vacia, una lista vacia o un
 * objeto de enlaces vacio borran el valor.
 */
public record NodeMetadata(
        String status,
        Integer priority,
        String owner,
        List<String> tags,
        NodeLinks links) {

    public static final NodeMetadata EMPTY = new NodeMetadata(null, null, null, null, null);

    public NodeMetadata {
        if (priority != null && priority < 0) {
            throw new IllegalArgumentException("priority debe ser 0 (sin prioridad) o mayor que 0.");
        }
    }

    public static NodeMetadata of(String status, Integer priority, String owner, List<String> tags,
            NodeLinks links) {
        return new NodeMetadata(status, priority, owner, tags, links);
    }

    public boolean isEmpty() {
        return status == null && priority == null && owner == null && tags == null && links == null;
    }
}
