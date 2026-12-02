package app.arquidraw.backend.service;

import app.arquidraw.backend.model.DiagramConnection;
import app.arquidraw.backend.model.DiagramData;
import app.arquidraw.backend.model.DiagramNode;
import app.arquidraw.backend.model.Relation;
import app.arquidraw.backend.model.TableColumn;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class SchemaExporter {

    private SchemaExporter() {
    }

    public static String sql(DiagramData data) {
        List<DiagramNode> nodes = tables(data);
        StringBuilder out = new StringBuilder();
        out.append("-- Esquema SQL de ").append(data.name()).append('\n');
        for (DiagramNode node : nodes) {
            out.append("CREATE TABLE ").append(backtick(node.label())).append(" (\n");
            List<String> lines = new ArrayList<>();
            for (TableColumn column : node.table().columns()) {
                StringBuilder line = new StringBuilder();
                line.append("  ").append(backtick(column.name())).append(' ').append(column.type());
                if (column.pk()) {
                    line.append(" NOT NULL");
                } else {
                    line.append(column.nullable() ? " NULL" : " NOT NULL");
                }
                if (column.defaultValue() != null) {
                    line.append(" DEFAULT ").append(column.defaultValue());
                }
                lines.add(line.toString());
            }
            List<TableColumn> primary = node.table().columns().stream().filter(TableColumn::pk).toList();
            if (!primary.isEmpty()) {
                lines.add("  PRIMARY KEY (" + names(primary) + ")");
            }
            List<TableColumn> unique = node.table().columns().stream()
                    .filter(TableColumn::unique).toList();
            if (!unique.isEmpty()) {
                lines.add("  UNIQUE (" + names(unique) + ")");
            }
            for (TableColumn column : node.table().columns()) {
                if (column.references() != null && !column.references().isBlank()) {
                    lines.add("  FOREIGN KEY (" + backtick(column.name()) + ") REFERENCES "
                            + backtick(tableName(nodes, column.references().tableId())) + " ("
                            + backtick(column.references().column()) + ")");
                }
            }
            out.append(String.join(",\n", lines)).append("\n);\n");
        }
        for (DiagramConnection connection : relations(data)) {
            Relation relation = connection.relation();
            if (relation == null || relation.isEmpty()) {
                continue;
            }
            String parent = tableName(nodes, connection.from().nodeId());
            String child = tableName(nodes, connection.to().nodeId());
            out.append("-- Relacion: ").append(parent).append(" -> ").append(child).append(" (")
                    .append(relation.cardinality()).append(relation.identifying()
                            ? ", identificativa" : ", no identificativa").append(")\n");
        }
        return out.toString();
    }

    public static String dbml(DiagramData data) {
        List<DiagramNode> nodes = tables(data);
        StringBuilder out = new StringBuilder();
        out.append("// Esquema DBML de ").append(data.name()).append('\n');
        for (DiagramNode node : nodes) {
            out.append("Table ").append(quote(node.label())).append(" {\n");
            for (TableColumn column : node.table().columns()) {
                out.append("  ").append(quote(column.name())).append(' ').append(column.type());
                List<String> attrs = new ArrayList<>();
                if (column.pk()) {
                    attrs.add("pk");
                }
                if (!column.nullable()) {
                    attrs.add("not null");
                }
                if (column.unique()) {
                    attrs.add("unique");
                }
                if (column.defaultValue() != null) {
                    attrs.add("default: " + column.defaultValue());
                }
                if (!attrs.isEmpty()) {
                    out.append(" [").append(String.join(", ", attrs)).append(']');
                }
                out.append('\n');
            }
            out.append("}\n\n");
        }
        for (DiagramConnection connection : relations(data)) {
            Relation relation = connection.relation();
            if (relation == null || relation.isEmpty()) {
                continue;
            }
            String parent = quote(tableName(nodes, connection.from().nodeId()));
            String child = quote(tableName(nodes, connection.to().nodeId()));
            String symbol = "1:1".equals(relation.cardinality()) ? "-" : ">";
            out.append("Ref: ").append(child).append(' ').append(symbol).append(' ')
                    .append(parent).append('\n');
        }
        return out.toString();
    }

    public static String mermaid(DiagramData data) {
        List<DiagramNode> nodes = tables(data);
        StringBuilder out = new StringBuilder("erDiagram\n");
        for (DiagramNode node : nodes) {
            String name = entity(node.label());
            out.append("  ").append(name).append(" {\n");
            for (TableColumn column : node.table().columns()) {
                String marker = column.pk() ? " PK" : (column.unique() ? " UK" : "");
                out.append("    ").append(column.type()).append(' ')
                        .append(entity(column.name())).append(marker).append('\n');
            }
            out.append("  }\n");
        }
        for (DiagramConnection connection : relations(data)) {
            Relation relation = connection.relation();
            if (relation == null || relation.isEmpty()) {
                continue;
            }
            String cardinality = relation.cardinality() == null ? "1:N" : relation.cardinality();
            String left = switch (cardinality) {
                case "1:1" -> "||";
                case "N:M" -> "}o";
                default -> "||";
            };
            String right = switch (cardinality) {
                case "1:1" -> "||";
                case "N:M" -> "o{";
                default -> "o{";
            };
            String line = relation.identifying() ? "--" : "..";
            out.append("  ").append(entity(tableName(nodes, connection.from().nodeId())))
                    .append(left).append(line).append(right)
                    .append(entity(tableName(nodes, connection.to().nodeId())))
                    .append(" : \"").append(entity(connection.label().isBlank() ? "relation" : connection.label()))
                    .append("\"\n");
        }
        return out.toString();
    }

    private static List<DiagramNode> tables(DiagramData data) {
        List<DiagramNode> out = new ArrayList<>();
        collect(data, out, null);
        return out;
    }

    private static List<DiagramConnection> relations(DiagramData data) {
        List<DiagramConnection> out = new ArrayList<>();
        collect(data, null, out);
        return out;
    }

    private static void collect(DiagramData data, List<DiagramNode> nodes,
            List<DiagramConnection> connections) {
        if (nodes != null) {
            for (DiagramNode node : data.nodes()) {
                if (node.table() != null) {
                    nodes.add(node);
                }
            }
        }
        if (connections != null) {
            for (DiagramConnection connection : data.connections()) {
                if (connection.relation() != null && !connection.relation().isEmpty()) {
                    connections.add(connection);
                }
            }
        }
        for (Map.Entry<String, DiagramData> entry : data.levels().entrySet()) {
            collect(entry.getValue(), nodes, connections);
        }
    }

    private static String tableName(List<DiagramNode> nodes, String id) {
        for (DiagramNode node : nodes) {
            if (node.id().equals(id)) {
                return node.label();
            }
        }
        return id;
    }

    private static String names(List<TableColumn> columns) {
        List<String> out = new ArrayList<>();
        for (TableColumn column : columns) {
            out.add(backtick(column.name()));
        }
        return String.join(", ", out);
    }

    private static String backtick(String value) {
        return "`" + (value == null ? "" : value.replace("`", "``")) + "`";
    }

    private static String quote(String value) {
        return "\"" + (value == null ? "" : value.replace("\"", "\\\"")) + "\"";
    }

    private static String entity(String value) {
        StringBuilder out = new StringBuilder();
        for (char ch : (value == null ? "" : value).toUpperCase(Locale.ROOT).toCharArray()) {
            out.append(Character.isLetterOrDigit(ch) ? ch : '_');
        }
        return out.length() == 0 ? "TABLA" : out.toString();
    }
}
