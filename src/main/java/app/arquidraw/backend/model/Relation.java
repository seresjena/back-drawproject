package app.arquidraw.backend.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record Relation(String cardinality, Boolean identifying) {

    public static final List<String> CARDINALITIES = List.of("1:1", "1:N", "N:M");
    public static final Set<String> VALID_CARDINALITIES = Set.copyOf(CARDINALITIES);
    public static final Set<String> FIELDS = Set.of("cardinality", "identifying");
    public static final Relation EMPTY = new Relation(null, null);

    public Relation {
        cardinality = cardinality == null || cardinality.isBlank()
                ? "" : cardinality.trim().toUpperCase(Locale.ROOT);
        if (!cardinality.isEmpty() && !VALID_CARDINALITIES.contains(cardinality)) {
            throw new IllegalArgumentException("Cardinalidad invalida: " + cardinality
                    + ". Valores: " + String.join(", ", CARDINALITIES));
        }
        identifying = Boolean.TRUE.equals(identifying);
    }

    public static Relation of(String cardinality, boolean identifying) {
        return new Relation(cardinality, identifying);
    }

    @JsonIgnore
    public boolean isEmpty() {
        return cardinality.isBlank();
    }
}
