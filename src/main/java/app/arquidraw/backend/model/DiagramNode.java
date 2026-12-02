package app.arquidraw.backend.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Un componente del diagrama. Espejo de DiagramNode en arquidraw.schema.json.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record DiagramNode(
        String id,
        double x,
        double y,
        double width,
        double height,
        String label,
        String sublabel,
        String technology,
        String summary,
        String docUrl,
        String doc,
        String shape,
        String fill,
        String stroke,
        String textColor,
        String icon,
        List<String> ports,
        String childLevelId,
        DiagramPortal portal,
        String status,
        Integer priority,
        String owner,
        List<String> tags,
        NodeLinks links,
        TableSchema table) {

    public static final String DEFAULT_SHAPE = "rounded";
    public static final String DEFAULT_FILL = "#ffffff";
    public static final String DEFAULT_STROKE = "#8a93a6";
    public static final String DEFAULT_TEXT = "#1f2430";
    public static final String DEFAULT_PORTS = "left";
    public static final List<String> STATUS_VALUES = List.of("planned", "in_progress", "test",
            "staging", "production", "deprecated");
    public static final Set<String> STATUSES = Set.copyOf(STATUS_VALUES);

    public DiagramNode {
        label = label == null ? "" : label;
        sublabel = sublabel == null ? "" : sublabel;
        technology = technology == null ? "" : technology;
        summary = summary == null ? "" : summary;
        docUrl = docUrl == null ? "" : docUrl;
        doc = doc == null ? "" : doc;
        shape = (shape == null || shape.isBlank()) ? DEFAULT_SHAPE : shape;
        fill = (fill == null || fill.isBlank()) ? DEFAULT_FILL : fill;
        stroke = (stroke == null || stroke.isBlank()) ? DEFAULT_STROKE : stroke;
        textColor = (textColor == null || textColor.isBlank()) ? DEFAULT_TEXT : textColor;
        icon = icon == null ? "" : icon;
        ports = ports == null ? List.of() : List.copyOf(ports);
        childLevelId = childLevelId == null ? "" : childLevelId;
        status = normalizeStatus(status);
        priority = priority == null || priority <= 0 ? null : priority;
        owner = owner == null ? "" : owner.trim();
        tags = normalizeTags(tags);
        links = links == null ? NodeLinks.empty() : links;
        table = table == null || table.isEmpty() ? null : table;
    }

    /**
     * Constructor sin metadatos de arquitectura (compatibilidad con llamadas
     * antiguas que solo pasaban los 19 campos originales).
     */
    public DiagramNode(String id, double x, double y, double width, double height, String label,
            String sublabel, String technology, String summary, String docUrl, String doc,
            String shape, String fill, String stroke, String textColor, String icon,
            List<String> ports, String childLevelId, DiagramPortal portal) {
        this(id, x, y, width, height, label, sublabel, technology, summary, docUrl, doc, shape, fill,
                stroke, textColor, icon, ports, childLevelId, portal, "", null, "", List.of(),
                NodeLinks.empty(), null);
    }

    /**
     * Constructor sin documentacion ni nivel interno/portal
     * (compatibilidad con llamadas antiguas).
     */
    public DiagramNode(String id, double x, double y, double width, double height, String label,
            String sublabel, String technology, String summary, String shape, String fill, String stroke,
            String textColor, String icon, List<String> ports) {
        this(id, x, y, width, height, label, sublabel, technology, summary, "", "", shape, fill, stroke,
                textColor, icon, ports, null, null);
    }

    /** Constructor sin documentacion pero con nivel interno/portal (llamadas antiguas). */
    public DiagramNode(String id, double x, double y, double width, double height, String label,
            String sublabel, String technology, String summary, String shape, String fill, String stroke,
            String textColor, String icon, List<String> ports, String childLevelId, DiagramPortal portal) {
        this(id, x, y, width, height, label, sublabel, technology, summary, "", "", shape, fill, stroke,
                textColor, icon, ports, childLevelId, portal);
    }

    /**
     * Constructor sin tecnologia (compatibilidad con diagramas y llamadas antiguas).
     */
    public DiagramNode(String id, double x, double y, double width, double height, String label,
            String sublabel, String summary, String shape, String fill, String stroke, String textColor,
            String icon, List<String> ports) {
        this(id, x, y, width, height, label, sublabel, "", summary, "", "", shape, fill, stroke, textColor,
                icon, ports, null, null);
    }

    /**
     * Constructor sin tecnologia ni resumen (compatibilidad con diagramas y llamadas antiguas).
     */
    public DiagramNode(String id, double x, double y, double width, double height, String label,
            String sublabel, String shape, String fill, String stroke, String textColor, String icon,
            List<String> ports) {
        this(id, x, y, width, height, label, sublabel, "", "", "", "", shape, fill, stroke, textColor,
                icon, ports, null, null);
    }

    public DiagramNode movedTo(double nx, double ny) {
        return new DiagramNode(id, nx, ny, width, height, label, sublabel, technology, summary, docUrl,
                doc, shape, fill, stroke, textColor, icon, ports, childLevelId, portal, status, priority,
                owner, tags, links, table);
    }

    public DiagramNode resizedTo(double nw, double nh) {
        return new DiagramNode(id, x, y, nw, nh, label, sublabel, technology, summary, docUrl, doc, shape,
                fill, stroke, textColor, icon, ports, childLevelId, portal, status, priority, owner,
                tags, links, table);
    }

    public DiagramNode relabeled(String newLabel, String newSublabel) {
        return new DiagramNode(id, x, y, width, height, newLabel, newSublabel, technology, summary, docUrl,
                doc, shape, fill, stroke, textColor, icon, ports, childLevelId, portal, status, priority,
                owner, tags, links, table);
    }

    public DiagramNode withSummary(String newSummary) {
        return new DiagramNode(id, x, y, width, height, label, sublabel, technology, newSummary, docUrl,
                doc, shape, fill, stroke, textColor, icon, ports, childLevelId, portal, status, priority,
                owner, tags, links, table);
    }

    public DiagramNode withTechnology(String newTechnology) {
        return new DiagramNode(id, x, y, width, height, label, sublabel, newTechnology, summary, docUrl,
                doc, shape, fill, stroke, textColor, icon, ports, childLevelId, portal, status, priority,
                owner, tags, links, table);
    }

    public DiagramNode withDocumentation(String newDocUrl, String newDoc) {
        return new DiagramNode(id, x, y, width, height, label, sublabel, technology, summary, newDocUrl,
                newDoc, shape, fill, stroke, textColor, icon, ports, childLevelId, portal, status,
                priority, owner, tags, links, table);
    }

    public DiagramNode withChildLevel(String levelId) {
        return new DiagramNode(id, x, y, width, height, label, sublabel, technology, summary, docUrl, doc,
                shape, fill, stroke, textColor, icon, ports, levelId, portal, status, priority, owner,
                tags, links, table);
    }

    public DiagramNode withPortal(DiagramPortal newPortal) {
        return new DiagramNode(id, x, y, width, height, label, sublabel, technology, summary, docUrl, doc,
                shape, fill, stroke, textColor, icon, ports, childLevelId, newPortal, status, priority,
                owner, tags, links, table);
    }

    /**
     * Aplica metadatos: {@code null} conserva el valor actual; una cadena vacia,
     * una lista vacia o enlaces vacios lo borran.
     */
    public DiagramNode withMetadata(String newStatus, Integer newPriority, String newOwner,
            List<String> newTags, NodeLinks newLinks) {
        return new DiagramNode(id, x, y, width, height, label, sublabel, technology, summary, docUrl, doc,
                shape, fill, stroke, textColor, icon, ports, childLevelId, portal,
                newStatus != null ? newStatus : status,
                newPriority != null ? newPriority : priority,
                newOwner != null ? newOwner : owner,
                newTags != null ? newTags : tags,
                newLinks != null ? newLinks : links, table);
    }

    public DiagramNode withTable(TableSchema newTable) {
        if (newTable == null) {
            return this;
        }
        return new DiagramNode(id, x, y, width, height, label, sublabel, technology, summary, docUrl, doc,
                shape, fill, stroke, textColor, icon, ports, childLevelId, portal, status, priority,
                owner, tags, links, newTable);
    }

    private static String normalizeStatus(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        if (!STATUSES.contains(normalized)) {
            throw new IllegalArgumentException("status invalido: " + value + ". Valores: "
                    + String.join(", ", STATUS_VALUES));
        }
        return normalized;
    }

    private static List<String> normalizeTags(List<String> values) {
        if (values == null) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                String tag = value.trim();
                if (!out.contains(tag)) {
                    out.add(tag);
                }
            }
        }
        return List.copyOf(out);
    }
}
