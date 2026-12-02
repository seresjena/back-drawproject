package app.arquidraw.backend.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Set;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ColumnReference(String tableId, String column) {

    public static final Set<String> FIELDS = Set.of("tableId", "column");

    public ColumnReference {
        tableId = clean(tableId);
        column = clean(column);
    }

    public boolean isBlank() {
        return tableId == null || column == null;
    }

    private static String clean(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
