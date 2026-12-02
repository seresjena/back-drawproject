package app.arquidraw.backend.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Locale;
import java.util.Set;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record TableColumn(
        String name,
        String type,
        Boolean pk,
        Boolean nullable,
        Boolean unique,
        @JsonProperty("default") String defaultValue,
        ColumnReference references) {

    public static final String DEFAULT_TYPE = "VARCHAR(255)";
    public static final Set<String> FIELDS =
            Set.of("name", "type", "pk", "nullable", "unique", "default", "references");

    public TableColumn {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("El nombre de la columna no puede estar vacio.");
        }
        name = name.trim();
        type = type == null || type.isBlank() ? DEFAULT_TYPE : type.trim();
        pk = Boolean.TRUE.equals(pk);
        unique = Boolean.TRUE.equals(unique);
        nullable = nullable == null ? !pk : nullable;
        defaultValue = clean(defaultValue);
    }

    public static TableColumn of(String name, String type) {
        return new TableColumn(name, type, false, null, false, null, null);
    }

    public String normalizedName() {
        return name.toLowerCase(Locale.ROOT);
    }

    private static String clean(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
