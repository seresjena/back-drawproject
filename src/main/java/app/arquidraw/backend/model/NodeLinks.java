package app.arquidraw.backend.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Map;
import java.util.Set;

/**
 * Enlaces externos de un componente (repositorio, servicio desplegado,
 * documentacion y panel). Todos los campos son opcionales.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record NodeLinks(String repo, String service, String docs, String dashboard) {

    public static final Set<String> FIELDS = Set.of("repo", "service", "docs", "dashboard");

    public NodeLinks {
        repo = clean(repo);
        service = clean(service);
        docs = clean(docs);
        dashboard = clean(dashboard);
    }

    public static NodeLinks empty() {
        return new NodeLinks(null, null, null, null);
    }

    /** Construye los enlaces desde el objeto JSON, rechazando claves desconocidas. */
    public static NodeLinks fromMap(Map<String, String> values) {
        if (values == null) {
            return null;
        }
        for (String key : values.keySet()) {
            if (!FIELDS.contains(key)) {
                throw new IllegalArgumentException("Enlace desconocido: " + key
                        + ". Usa repo, service, docs o dashboard.");
            }
        }
        return new NodeLinks(values.get("repo"), values.get("service"), values.get("docs"),
                values.get("dashboard"));
    }

    public boolean noValues() {
        return repo == null && service == null && docs == null && dashboard == null;
    }

    private static String clean(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
