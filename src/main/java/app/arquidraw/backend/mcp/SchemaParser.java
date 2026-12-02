package app.arquidraw.backend.mcp;

import app.arquidraw.backend.model.ColumnReference;
import app.arquidraw.backend.model.DiagramConnection;
import app.arquidraw.backend.model.DiagramNode;
import app.arquidraw.backend.model.NodeLinks;
import app.arquidraw.backend.model.Point;
import app.arquidraw.backend.model.PortRef;
import app.arquidraw.backend.model.Relation;
import app.arquidraw.backend.model.TableColumn;
import app.arquidraw.backend.model.TableSchema;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class SchemaParser {

    public record ParsedSchema(List<DiagramNode> nodes, List<DiagramConnection> connections) {
    }

    private static final Pattern CREATE_TABLE = Pattern.compile(
            "(?i)\\bCREATE\\s+TABLE\\s+(?:IF\\s+NOT\\s+EXISTS\\s+)?([`\"\\[]?[\\w.$]+[`\"\\]]?)");
    private static final Pattern ALTER_FK = Pattern.compile(
            "(?i)\\bALTER\\s+TABLE\\s+(?:IF\\s+EXISTS\\s+)?([`\"\\[]?[\\w.$]+[`\"\\]]?)\\s+ADD\\s+"
                    + "(?:CONSTRAINT\\s+\\S+\\s+)?FOREIGN\\s+KEY\\s*\\(\\s*([`\"\\[]?[\\w]+[`\"\\]]?)\\s*\\)"
                    + "\\s+REFERENCES\\s+([`\"\\[]?[\\w.$]+[`\"\\]]?)\\s*\\(\\s*([`\"\\[]?[\\w]+[`\"\\]]?)\\s*\\)");
    private static final Pattern REF = Pattern.compile(
            "(?i)\\bREFERENCES\\s+([`\"\\[]?[\\w.$]+[`\"\\]]?)\\s*\\(\\s*([`\"\\[]?[\\w]+[`\"\\]]?)\\s*\\)");
    private static final Pattern TABLE_FK = Pattern.compile(
            "(?i)\\bFOREIGN\\s+KEY\\s*\\(\\s*([`\"\\[]?[\\w]+[`\"\\]]?)\\s*\\)");
    private static final Pattern PRIMARY_KEY = Pattern.compile("(?i)^(?:CONSTRAINT\\s+\\S+\\s+)?PRIMARY\\s+KEY\\s*\\((.*)\\)$",
            Pattern.DOTALL);
    private static final Pattern UNIQUE_KEY = Pattern.compile("(?i)^(?:CONSTRAINT\\s+\\S+\\s+)?UNIQUE(?:\\s+KEY)?\\s*\\((.*)\\)$",
            Pattern.DOTALL);
    private static final Pattern DEFAULT_VALUE = Pattern.compile(
            "(?i)\\bDEFAULT\\s+('(?:[^']|'')*'|\"(?:[^\"]|\"\")*\"|\\([^)]*\\)|[\\w.]+)");
    private static final Pattern TYPE_END = Pattern.compile(
            "(?i)\\b(?:PRIMARY\\s+KEY|UNIQUE(?:\\s+KEY)?|NOT\\s+NULL|NULL|DEFAULT|REFERENCES|CONSTRAINT|COMMENT|CHECK|COLLATE|GENERATED|AUTO_INCREMENT|CHARACTER\\s+SET|ON\\s+(?:UPDATE|DELETE))\\b");
    private static final Pattern DBML_TABLE = Pattern.compile(
            "(?is)\\bTable\\s+([`\"]?[\\w.]+[`\"]?)(?:\\s*\\[[^\\]]*\\])?\\s*\\{");
    private static final Pattern DBML_REF = Pattern.compile(
            "(?im)^\\s*Ref\\s*:\\s*([`\"]?[\\w.]+[`\"]?)\\s*([<>\\-])\\s*([`\"]?[\\w.]+[`\"]?)\\s*(?:\\[[^\\]]*\\])?");
    private static final Pattern DBML_ATTR_REF = Pattern.compile(
            "(?i)\\bref\\s*:\\s*([<>\\-])\\s*([`\"]?[\\w.]+[`\"]?)\\.([`\"]?[\\w.]+[`\"]?)");

    private SchemaParser() {
    }

    public static ParsedSchema sql(String sql) {
        if (sql == null || sql.isBlank()) {
            throw new IllegalArgumentException("Indica el DDL SQL o el DBML a importar.");
        }
        String source = stripSqlComments(sql);
        Map<String, TableDef> byName = new LinkedHashMap<>();
        List<TableDef> tables = new ArrayList<>();
        String remaining = source;
        while (true) {
            Matcher matcher = CREATE_TABLE.matcher(remaining);
            if (!matcher.find()) {
                break;
            }
            int open = remaining.indexOf('(', matcher.end());
            if (open < 0) {
                break;
            }
            int close = findClosing(remaining, open);
            if (close < 0) {
                break;
            }
            TableDef table = table(byName, cleanName(matcher.group(1)));
            parseSqlBody(table, remaining.substring(open + 1, close));
            tables.add(table);
            remaining = remaining.substring(close + 1);
        }
        Matcher alterations = ALTER_FK.matcher(source);
        while (alterations.find()) {
            TableDef table = byName.get(cleanName(alterations.group(1)));
            if (table != null) {
                table.pending.add(new PendingRef(cleanName(alterations.group(2)),
                        cleanName(alterations.group(3)), cleanName(alterations.group(4)), "1:N", false));
            }
        }
        if (tables.isEmpty()) {
            throw new IllegalArgumentException("No se encontro ningun CREATE TABLE en el SQL.");
        }
        return build(tables, byName);
    }

    public static ParsedSchema dbml(String dbml) {
        if (dbml == null || dbml.isBlank()) {
            throw new IllegalArgumentException("Indica el DDL SQL o el DBML a importar.");
        }
        String source = stripDbmlComments(dbml);
        Map<String, TableDef> byName = new LinkedHashMap<>();
        List<TableDef> tables = new ArrayList<>();
        String remaining = source;
        while (true) {
            Matcher matcher = DBML_TABLE.matcher(remaining);
            if (!matcher.find()) {
                break;
            }
            int close = findBrace(remaining, matcher.end() - 1);
            if (close < 0) {
                break;
            }
            TableDef table = table(byName, cleanName(matcher.group(1)));
            parseDbmlBody(table, remaining.substring(matcher.end(), close));
            tables.add(table);
            remaining = remaining.substring(close + 1);
        }
        Matcher refs = DBML_REF.matcher(source);
        while (refs.find()) {
            String left = cleanIdent(refs.group(1));
            String right = cleanIdent(refs.group(3));
            if (left.contains(".") && right.contains(".")) {
                String[] a = left.split("\\.", 2);
                String[] b = right.split("\\.", 2);
                PendingRef ref = dbmlRef(a[0], a[1], b[0], b[1], refs.group(2), byName);
                String owner = ">".equals(refs.group(2)) ? a[0] : b[0];
                table(byName, owner).pending.add(ref);
            }
        }
        if (tables.isEmpty()) {
            throw new IllegalArgumentException("No se encontro ninguna Table en el DBML.");
        }
        return build(tables, byName);
    }

    private static PendingRef dbmlRef(String childTable, String childColumn, String parentTable,
            String parentColumn, String symbol, Map<String, TableDef> byName) {
        boolean identifying = isPrimaryKey(byName.get(childTable), childColumn);
        return switch (symbol) {
            case ">" -> new PendingRef(childColumn, parentTable, parentColumn, "1:N", identifying);
            case "<" -> new PendingRef(parentColumn, childTable, childColumn, "1:N", identifying);
            default -> new PendingRef(parentColumn, childTable, childColumn, "1:1", identifying);
        };
    }

    private static boolean isPrimaryKey(TableDef table, String column) {
        if (table == null) {
            return false;
        }
        for (TableColumn item : table.columns) {
            if (item.name().equalsIgnoreCase(column) && item.pk()) {
                return true;
            }
        }
        return false;
    }

    private static void parseSqlBody(TableDef table, String body) {
        for (String item : splitTopLevel(body)) {
            String line = item.trim();
            if (line.isEmpty()) {
                continue;
            }
            Matcher primary = PRIMARY_KEY.matcher(line);
            if (primary.matches()) {
                for (String name : splitTopLevel(primary.group(1))) {
                    mark(table, cleanName(name), true, null);
                }
                continue;
            }
            Matcher unique = UNIQUE_KEY.matcher(line);
            if (unique.matches()) {
                for (String name : splitTopLevel(unique.group(1))) {
                    mark(table, cleanName(name), null, true);
                }
                continue;
            }
            Matcher fk = TABLE_FK.matcher(line);
            if (fk.find()) {
                Matcher reference = REF.matcher(line);
                if (reference.find()) {
                    table.pending.add(new PendingRef(cleanName(fk.group(1)),
                            cleanName(reference.group(1)), cleanName(reference.group(2)), "1:N",
                            isPrimaryKey(table, cleanName(fk.group(1)))));
                }
                continue;
            }
            if (line.toUpperCase(Locale.ROOT).startsWith("CONSTRAINT ")) {
                continue;
            }
            parseColumn(table, line, true);
        }
    }

    private static void parseDbmlBody(TableDef table, String body) {
        for (String raw : body.split("\\r?\\n")) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("[") || line.toLowerCase(Locale.ROOT).startsWith("note")
                    || line.toLowerCase(Locale.ROOT).startsWith("indexes")) {
                continue;
            }
            int space = firstSpace(line);
            String name = cleanName(space < 0 ? line : line.substring(0, space));
            String rest = space < 0 ? "" : line.substring(space + 1).trim();
            if (name.equalsIgnoreCase("Ref")) {
                continue;
            }
            int bracket = rest.indexOf('[');
            String type = (bracket < 0 ? rest : rest.substring(0, bracket)).trim();
            String attrs = bracket < 0 ? "" : rest.substring(bracket);
            boolean pk = attrs.matches("(?is).*\\[[^\\]]*\\bpk\\b[^\\]]*\\].*");
            boolean unique = attrs.matches("(?is).*\\[[^\\]]*\\bunique\\b[^\\]]*\\].*");
            boolean notNull = attrs.matches("(?is).*\\[[^\\]]*\\bnot\\s+null\\b[^\\]]*\\].*");
            Matcher defaultAttr = Pattern.compile("(?is)\\bdefault\\s*:\\s*([^,\\]]+)").matcher(attrs);
            String defaultValue = defaultAttr.find() ? defaultAttr.group(1).trim() : null;
            TableColumn column = new TableColumn(name, type, pk, notNull ? false : null, unique,
                    defaultValue, null);
            table.columns.add(column);
            Matcher ref = DBML_ATTR_REF.matcher(attrs);
            if (ref.find()) {
                String targetTable = cleanName(ref.group(2));
                String targetColumn = cleanName(ref.group(3));
                if (">".equals(ref.group(1))) {
                    table.pending.add(new PendingRef(name, targetTable, targetColumn, "1:N", pk));
                } else {
                    table.pending.add(new PendingRef(targetColumn, table.name, name,
                            "-".equals(ref.group(1)) ? "1:1" : "1:N", pk));
                }
            }
        }
    }

    private static void parseColumn(TableDef table, String line, boolean sql) {
        int end = 0;
        while (end < line.length() && !Character.isWhitespace(line.charAt(end))) {
            end++;
        }
        String name = cleanName(line.substring(0, end));
        String rest = line.substring(Math.min(end, line.length())).trim();
        Matcher clause = TYPE_END.matcher(rest);
        String type = clause.find() ? rest.substring(0, clause.start()).trim() : rest.trim();
        Matcher defaultMatcher = DEFAULT_VALUE.matcher(rest);
        String defaultValue = defaultMatcher.find() ? defaultMatcher.group(1) : null;
        if (defaultValue != null && defaultValue.equalsIgnoreCase("NULL")) {
            defaultValue = null;
        }
        boolean pk = Pattern.compile("(?i)\\bPRIMARY\\s+KEY\\b").matcher(rest).find();
        boolean unique = Pattern.compile("(?i)\\bUNIQUE(?:\\s+KEY)?\\b").matcher(rest).find();
        boolean notNull = Pattern.compile("(?i)\\bNOT\\s+NULL\\b").matcher(rest).find();
        Matcher reference = REF.matcher(rest);
        ColumnReference target = null;
        if (reference.find()) {
            target = new ColumnReference(cleanName(reference.group(1)), cleanName(reference.group(2)));
            table.pending.add(new PendingRef(name, target.tableId(), target.column(), "1:N", pk));
        }
        table.columns.add(new TableColumn(name, type, pk, notNull ? false : null, unique, defaultValue,
                target));
    }

    private static void mark(TableDef table, String name, Boolean pk, Boolean unique) {
        for (int i = 0; i < table.columns.size(); i++) {
            TableColumn column = table.columns.get(i);
            if (!column.name().equalsIgnoreCase(name)) {
                continue;
            }
            table.columns.set(i, new TableColumn(column.name(), column.type(),
                    pk == null ? column.pk() : pk,
                    Boolean.TRUE.equals(pk) ? false : column.nullable(),
                    unique == null ? column.unique() : unique,
                    column.defaultValue(), column.references()));
        }
    }

    private static ParsedSchema build(List<TableDef> tables, Map<String, TableDef> byName) {
        List<String> ids = tables.stream().map(table -> table.id).toList();
        Map<String, String> idByName = new HashMap<>();
        for (TableDef table : tables) {
            idByName.put(table.name.toLowerCase(Locale.ROOT), table.id);
        }
        List<DiagramConnection> connections = new ArrayList<>();
        int counter = 0;
        for (TableDef table : tables) {
            for (PendingRef ref : table.pending) {
                Matcher qualified = Pattern.compile("^(.*)\\.([^.]+)$").matcher(ref.childColumn);
                String childColumnName = qualified.matches() ? qualified.group(2) : ref.childColumn;
                String parentId = idByName.get(ref.parentTable.toLowerCase(Locale.ROOT));
                if (parentId == null) {
                    parentId = "t_" + tableId(ref.parentTable);
                }
                String finalParentId = parentId;
                replaceReference(table, childColumnName, finalParentId, ref.parentColumn);
                if (ids.contains(parentId)) {
                    counter++;
                    connections.add(new DiagramConnection("c_" + counter,
                            new PortRef(parentId, "right"), new PortRef(table.id, "left"),
                            childColumnName, "orthogonal", "solid", "none", "end", "#7c8aa3", 2,
                            List.of(), new Relation(ref.cardinality, ref.identifying)));
                }
            }
        }
        List<DiagramNode> nodes = new ArrayList<>();
        for (int i = 0; i < tables.size(); i++) {
            nodes.add(tableNode(tables.get(i), i));
        }
        return new ParsedSchema(List.copyOf(nodes), List.copyOf(connections));
    }

    private static void replaceReference(TableDef table, String columnName, String parentId,
            String parentColumn) {
        for (int i = 0; i < table.columns.size(); i++) {
            TableColumn column = table.columns.get(i);
            if (!column.name().equalsIgnoreCase(columnName)) {
                continue;
            }
            ColumnReference reference = new ColumnReference(parentId, parentColumn);
            if (!reference.equals(column.references())) {
                table.columns.set(i, new TableColumn(column.name(), column.type(), column.pk(),
                        column.nullable(), column.unique(), column.defaultValue(), reference));
            }
        }
    }

    private static DiagramNode tableNode(TableDef table, int index) {
        int rows = Math.max(4, table.columns.size());
        double height = Math.max(100, 52 + rows * 16);
        double x = 60 + (index % 4) * 260;
        double y = 60 + (index / 4) * 220;
        return new DiagramNode(table.id, x, y, 200, height, table.name,
                table.columns.size() + " columnas", "", "", "", "", "table", "#ffffff",
                "#8a93a6", "#1f2430", "database", List.of("top", "right", "bottom", "left"), "",
                null, "", null, "", List.of(), NodeLinks.empty(), new TableSchema(table.columns));
    }

    private static TableDef table(Map<String, TableDef> byName, String name) {
        String key = name.toLowerCase(Locale.ROOT);
        TableDef existing = byName.get(key);
        if (existing != null) {
            return existing;
        }
        TableDef created = new TableDef(name, "t_" + tableId(name));
        byName.put(key, created);
        return created;
    }

    private static String tableId(String name) {
        StringBuilder out = new StringBuilder();
        for (char ch : name.toCharArray()) {
            if (Character.isLetterOrDigit(ch)) {
                out.append(ch);
            } else {
                out.append('_');
            }
        }
        String value = out.toString().toLowerCase(Locale.ROOT);
        return value.isEmpty() ? "tabla" : value;
    }

    private static String cleanName(String raw) {
        String value = cleanIdent(raw);
        int dot = value.lastIndexOf('.');
        return dot >= 0 && dot < value.length() - 1 ? value.substring(dot + 1) : value;
    }

    private static String cleanIdent(String raw) {
        String value = raw == null ? "" : raw.trim();
        if (value.length() >= 2 && ((value.startsWith("`") && value.endsWith("`"))
                || (value.startsWith("\"") && value.endsWith("\""))
                || (value.startsWith("[") && value.endsWith("]")))) {
            value = value.substring(1, value.length() - 1);
        }
        return value;
    }

    private static int firstSpace(String value) {
        for (int i = 0; i < value.length(); i++) {
            if (Character.isWhitespace(value.charAt(i))) {
                return i;
            }
        }
        return -1;
    }

    private static List<String> splitTopLevel(String value) {
        List<String> parts = new ArrayList<>();
        int depth = 0;
        char quote = 0;
        int start = 0;
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (quote != 0) {
                if (ch == quote) {
                    quote = 0;
                }
                continue;
            }
            if (ch == '\'' || ch == '"' || ch == '`') {
                quote = ch;
            } else if (ch == '(') {
                depth++;
            } else if (ch == ')') {
                depth--;
            } else if (ch == ',' && depth == 0) {
                parts.add(value.substring(start, i));
                start = i + 1;
            }
        }
        parts.add(value.substring(start));
        return parts;
    }

    private static int findClosing(String value, int open) {
        int depth = 0;
        char quote = 0;
        for (int i = open; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (quote != 0) {
                if (ch == quote) {
                    quote = 0;
                }
                continue;
            }
            if (ch == '\'' || ch == '"' || ch == '`') {
                quote = ch;
            } else if (ch == '(') {
                depth++;
            } else if (ch == ')' && --depth == 0) {
                return i;
            }
        }
        return -1;
    }

    private static int findBrace(String value, int open) {
        int depth = 0;
        for (int i = open; i < value.length(); i++) {
            if (value.charAt(i) == '{') {
                depth++;
            } else if (value.charAt(i) == '}' && --depth == 0) {
                return i;
            }
        }
        return -1;
    }

    private static String stripSqlComments(String value) {
        return value.replaceAll("(?s)/\\*.*?\\*/", " ").replaceAll("(?m)--[^\\r\\n]*", " ");
    }

    private static String stripDbmlComments(String value) {
        return value.replaceAll("(?s)/\\*.*?\\*/", " ").replaceAll("(?m)//[^\\r\\n]*", " ");
    }

    private static final class TableDef {
        private final String name;
        private final String id;
        private final List<TableColumn> columns = new ArrayList<>();
        private final List<PendingRef> pending = new ArrayList<>();

        private TableDef(String name, String id) {
            this.name = name;
            this.id = id;
        }
    }

    private record PendingRef(String childColumn, String parentTable, String parentColumn,
            String cardinality, boolean identifying) {
    }
}
