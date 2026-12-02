package app.arquidraw.backend.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.Set;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record TableSchema(List<TableColumn> columns) {

    public static final Set<String> FIELDS = Set.of("columns");
    public static final TableSchema EMPTY = new TableSchema(List.of());

    public TableSchema {
        columns = columns == null ? List.of() : List.copyOf(columns);
    }

    public static TableSchema of(TableColumn... values) {
        return new TableSchema(List.of(values));
    }

    public boolean isEmpty() {
        return columns.isEmpty();
    }
}
