package app.arquidraw.backend.service;

import app.arquidraw.backend.model.Bounds;
import app.arquidraw.backend.model.DiagramConnection;
import app.arquidraw.backend.model.DiagramData;
import app.arquidraw.backend.model.DiagramNode;
import app.arquidraw.backend.model.Point;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import javax.imageio.ImageIO;

/**
 * Exportaciones de documentacion e imagenes para el MCP (fase 7).
 *
 * <p>Las fichas se entregan como {@code <label>.md}; el ZIP y las imagenes se
 * devuelven en base64 para que el agente pueda guardarlos o compartirlos sin
 * depender de archivos del servidor.
 */
public final class DiagramExporter {

    private static final double PAD = 40;
    private static final double MAX_IMAGE_PIXELS = 8000;
    private static final String DEFAULT_LIGHT = "#ffffff";
    private static final String DEFAULT_DARK = "#0f1720";

    private DiagramExporter() {
    }

    /** Fichas Markdown del nivel (y sus subniveles) indexadas por nombre de archivo. */
    public static Map<String, String> docs(DiagramData data) {
        Map<String, String> files = new LinkedHashMap<>();
        Set<String> used = new LinkedHashSet<>();
        collectDocs(data, files, used);
        return files;
    }

    private static void collectDocs(DiagramData level, Map<String, String> files,
            Set<String> used) {
        for (DiagramNode node : level.nodes()) {
            String content = docContent(node);
            if (content == null) {
                continue;
            }
            String base = slug(node.label());
            if (base.isBlank()) {
                base = slug(node.id());
            }
            if (base.isBlank()) {
                base = "componente";
            }
            String name = unique(base, used) + ".md";
            files.put(name, content);
        }
        for (DiagramData child : level.levels().values()) {
            collectDocs(child, files, used);
        }
    }

    private static String docContent(DiagramNode node) {
        String doc = node.doc();
        if (doc != null && !doc.isBlank()) {
            return doc.endsWith("\n") ? doc : doc + "\n";
        }
        String url = node.docUrl();
        if (url != null && !url.isBlank()) {
            return "# " + node.label() + "\n\n[Documentacion](" + url + ")\n";
        }
        return null;
    }

    private static String unique(String base, Set<String> used) {
        String candidate = base;
        int suffix = 2;
        while (used.contains(candidate.toLowerCase(Locale.ROOT))) {
            candidate = base + "-" + suffix++;
        }
        used.add(candidate.toLowerCase(Locale.ROOT));
        return candidate;
    }

    /** Nombre de archivo seguro a partir del titulo del diagrama. */
    public static String safeName(String value) {
        String out = slug(value);
        return out.isBlank() ? "arquidraw" : out;
    }

    private static String slug(String value) {
        String out = value == null ? "" : value.trim();
        out = out.replaceAll("[\\\\/:*?\"<>|]", "-");
        out = out.replaceAll("\\s+", "-");
        out = out.replaceAll("[^\\p{L}\\p{N}._-]", "");
        out = out.replaceAll("-{2,}", "-");
        out = out.replaceAll("^[-.]+|[-.]+$", "");
        return out;
    }

    /** Empaqueta las fichas en un ZIP y lo devuelve en base64. */
    public static String zipBase64(Map<String, String> files) {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(buffer, StandardCharsets.UTF_8)) {
            for (Map.Entry<String, String> entry : files.entrySet()) {
                zip.putNextEntry(new ZipEntry(entry.getKey()));
                zip.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        } catch (IOException ex) {
            throw new IllegalStateException("No se pudo generar el ZIP: " + ex.getMessage(), ex);
        }
        return Base64.getEncoder().encodeToString(buffer.toByteArray());
    }

    /** Imagen renderizada (bytes, mime y dimensiones). */
    public record Image(byte[] data, String mime, int width, int height) {
    }

    public static Image image(DiagramData data, String format, String theme) {
        boolean png = format != null && format.equalsIgnoreCase("png");
        if (png) {
            return png(data, theme);
        }
        byte[] svg = svg(data, theme).getBytes(StandardCharsets.UTF_8);
        Bounds bounds = bounds(data);
        double w = bounds == null ? 320 : bounds.width() + PAD * 2;
        double h = bounds == null ? 200 : bounds.height() + PAD * 2;
        return new Image(svg, "image/svg+xml", (int) Math.round(w), (int) Math.round(h));
    }

    // ------------------------------------------------------------------ SVG

    public static String svg(DiagramData data, String theme) {
        boolean dark = isDark(theme);
        Bounds bounds = bounds(data);
        double width = bounds == null ? 320 : bounds.width() + PAD * 2;
        double height = bounds == null ? 200 : bounds.height() + PAD * 2;
        double ox = bounds == null ? 0 : bounds.x() - PAD;
        double oy = bounds == null ? 0 : bounds.y() - PAD;
        StringBuilder svg = new StringBuilder();
        svg.append("<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"").append(num(width))
                .append("\" height=\"").append(num(height)).append("\" viewBox=\"0 0 ")
                .append(num(width)).append(' ').append(num(height)).append("\">");
        svg.append("<defs><marker id=\"arrow\" viewBox=\"0 0 10 10\" refX=\"9\" refY=\"5\" ")
                .append("markerWidth=\"7\" markerHeight=\"7\" orient=\"auto-start-reverse\">")
                .append("<path d=\"M 0 0 L 10 5 L 0 10 z\" fill=\"context-stroke\"/></marker></defs>");
        svg.append("<rect width=\"100%\" height=\"100%\" fill=\"")
                .append(dark ? DEFAULT_DARK : DEFAULT_LIGHT).append("\"/>");
        svg.append("<g transform=\"translate(").append(num(-ox)).append(',')
                .append(num(-oy)).append(")\">");
        for (DiagramConnection connection : data.connections()) {
            appendConnection(svg, data, connection);
        }
        for (DiagramNode node : data.nodes()) {
            appendNode(svg, node, dark);
        }
        svg.append("</g></svg>");
        return svg.toString();
    }

    private static void appendConnection(StringBuilder svg, DiagramData data,
            DiagramConnection connection) {
        DiagramNode from = data.node(connection.from().nodeId());
        DiagramNode to = data.node(connection.to().nodeId());
        if (from == null || to == null) {
            return;
        }
        List<Point> points;
        if ("straight".equalsIgnoreCase(connection.routing())) {
            points = List.of(DiagramRouter.portPoint(from, connection.from().side()),
                    DiagramRouter.portPoint(to, connection.to().side()));
        } else {
            try {
                points = DiagramRouter.route(from, to, connection.from().side(),
                        connection.to().side(), data.nodes()).points();
            } catch (IllegalArgumentException ex) {
                points = List.of(DiagramRouter.portPoint(from, connection.from().side()),
                        DiagramRouter.portPoint(to, connection.to().side()));
            }
        }
        if (points.size() < 2) {
            return;
        }
        StringBuilder path = new StringBuilder();
        path.append("M ").append(num(points.get(0).x())).append(' ')
                .append(num(points.get(0).y()));
        for (int i = 1; i < points.size(); i++) {
            path.append(" L ").append(num(points.get(i).x())).append(' ')
                    .append(num(points.get(i).y()));
        }
        svg.append("<path d=\"").append(path).append("\" fill=\"none\" stroke=\"")
                .append(escape(connection.color())).append("\" stroke-width=\"")
                .append(num(connection.width())).append('"');
        if ("dashed".equalsIgnoreCase(connection.stroke())) {
            svg.append(" stroke-dasharray=\"10 7\"");
        } else if ("dotted".equalsIgnoreCase(connection.stroke())) {
            svg.append(" stroke-dasharray=\"2 6\"");
        }
        if ("end".equalsIgnoreCase(connection.arrow())
                || "both".equalsIgnoreCase(connection.arrow())) {
            svg.append(" marker-end=\"url(#arrow)\"");
        }
        if ("both".equalsIgnoreCase(connection.arrow())) {
            svg.append(" marker-start=\"url(#arrow)\"");
        }
        svg.append("/>");
    }

    private static void appendNode(StringBuilder svg, DiagramNode node, boolean dark) {
        String fill = escape(node.fill());
        String stroke = escape(node.stroke());
        String text = escape(node.textColor());
        svg.append("<g>");
        switch (node.shape()) {
            case "circle" -> svg.append("<ellipse cx=\"").append(num(node.x() + node.width() / 2))
                    .append("\" cy=\"").append(num(node.y() + node.height() / 2)).append("\" rx=\"")
                    .append(num(node.width() / 2)).append("\" ry=\"")
                    .append(num(node.height() / 2)).append("\" fill=\"").append(fill)
                    .append("\" stroke=\"").append(stroke).append("\"/>");
            case "diamond" -> svg.append("<polygon points=\"")
                    .append(polyDiamond(node)).append("\" fill=\"").append(fill)
                    .append("\" stroke=\"").append(stroke).append("\"/>");
            case "hexagon" -> svg.append("<polygon points=\"")
                    .append(polyHexagon(node)).append("\" fill=\"").append(fill)
                    .append("\" stroke=\"").append(stroke).append("\"/>");
            case "pill" -> svg.append("<rect x=\"").append(num(node.x())).append("\" y=\"")
                    .append(num(node.y())).append("\" width=\"").append(num(node.width()))
                    .append("\" height=\"").append(num(node.height())).append("\" rx=\"")
                    .append(num(node.height() / 2)).append("\" fill=\"").append(fill)
                    .append("\" stroke=\"").append(stroke).append("\"/>");
            default -> {
                double radius = "rounded".equalsIgnoreCase(node.shape()) ? 10 : 0;
                svg.append("<rect x=\"").append(num(node.x())).append("\" y=\"")
                        .append(num(node.y())).append("\" width=\"").append(num(node.width()))
                        .append("\" height=\"").append(num(node.height())).append("\" rx=\"")
                        .append(num(radius)).append("\" fill=\"").append(fill)
                        .append("\" stroke=\"").append(stroke).append("\"/>");
            }
        }
        appendText(svg, node, text);
        svg.append("</g>");
    }

    private static void appendText(StringBuilder svg, DiagramNode node, String color) {
        List<String> lines = textLines(node);
        if (lines.isEmpty()) {
            return;
        }
        double cx = node.x() + node.width() / 2;
        double lineHeight = 16;
        double total = lines.size() * lineHeight;
        double start = node.y() + node.height() / 2 - total / 2 + lineHeight * 0.8;
        svg.append("<text x=\"").append(num(cx)).append("\" y=\"").append(num(start))
                .append("\" text-anchor=\"middle\" font-family=\"SansSerif, Arial, sans-serif\" ")
                .append("fill=\"").append(color).append("\">");
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            int size = i == 0 ? 14 : 11;
            String weight = i == 0 ? "600" : "400";
            double dy = i == 0 ? 0 : lineHeight;
            svg.append("<tspan x=\"").append(num(cx)).append("\" dy=\"")
                    .append(i == 0 ? "0" : num(dy)).append("\" font-size=\"").append(size)
                    .append("\" font-weight=\"").append(weight).append("\">")
                    .append(escape(line)).append("</tspan>");
        }
        svg.append("</text>");
    }

    private static String polyDiamond(DiagramNode node) {
        double cx = node.x() + node.width() / 2;
        double cy = node.y() + node.height() / 2;
        return num(cx) + "," + num(node.y()) + " " + num(node.x() + node.width()) + "," + num(cy)
                + " " + num(cx) + "," + num(node.y() + node.height()) + " " + num(node.x()) + ","
                + num(cy);
    }

    private static String polyHexagon(DiagramNode node) {
        double x0 = node.x();
        double y0 = node.y();
        double w = node.width();
        double h = node.height();
        return num(x0 + 0.16 * w) + "," + num(y0) + " " + num(x0 + 0.84 * w) + "," + num(y0) + " "
                + num(x0 + w) + "," + num(y0 + h / 2) + " " + num(x0 + 0.84 * w) + ","
                + num(y0 + h) + " " + num(x0 + 0.16 * w) + "," + num(y0 + h) + " " + num(x0) + ","
                + num(y0 + h / 2);
    }

    // ------------------------------------------------------------------ PNG

    public static Image png(DiagramData data, String theme) {
        boolean dark = isDark(theme);
        Bounds bounds = bounds(data);
        double worldW = bounds == null ? 320 : bounds.width() + PAD * 2;
        double worldH = bounds == null ? 200 : bounds.height() + PAD * 2;
        double scale = Math.min(2.0, MAX_IMAGE_PIXELS / Math.max(worldW, worldH));
        if (scale < 0.5) {
            scale = 0.5;
        }
        int pxW = Math.max(1, (int) Math.round(worldW * scale));
        int pxH = Math.max(1, (int) Math.round(worldH * scale));
        BufferedImage image = new BufferedImage(pxW, pxH, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                    RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setColor(dark ? Color.decode(DEFAULT_DARK) : Color.WHITE);
            g.fillRect(0, 0, pxW, pxH);
            double ox = bounds == null ? 0 : bounds.x() - PAD;
            double oy = bounds == null ? 0 : bounds.y() - PAD;
            g.scale(scale, scale);
            g.translate(-ox, -oy);
            for (DiagramConnection connection : data.connections()) {
                drawConnection(g, data, connection);
            }
            for (DiagramNode node : data.nodes()) {
                drawNode(g, node);
            }
        } finally {
            g.dispose();
        }
        try {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            ImageIO.write(image, "png", buffer);
            return new Image(buffer.toByteArray(), "image/png", pxW, pxH);
        } catch (IOException ex) {
            throw new IllegalStateException("No se pudo generar el PNG: " + ex.getMessage(), ex);
        }
    }

    private static void drawConnection(Graphics2D g, DiagramData data,
            DiagramConnection connection) {
        DiagramNode from = data.node(connection.from().nodeId());
        DiagramNode to = data.node(connection.to().nodeId());
        if (from == null || to == null) {
            return;
        }
        List<Point> points;
        if ("straight".equalsIgnoreCase(connection.routing())) {
            points = List.of(DiagramRouter.portPoint(from, connection.from().side()),
                    DiagramRouter.portPoint(to, connection.to().side()));
        } else {
            try {
                points = DiagramRouter.route(from, to, connection.from().side(),
                        connection.to().side(), data.nodes()).points();
            } catch (IllegalArgumentException ex) {
                points = List.of(DiagramRouter.portPoint(from, connection.from().side()),
                        DiagramRouter.portPoint(to, connection.to().side()));
            }
        }
        if (points.size() < 2) {
            return;
        }
        Path2D path = new Path2D.Double();
        path.moveTo(points.get(0).x(), points.get(0).y());
        for (int i = 1; i < points.size(); i++) {
            path.lineTo(points.get(i).x(), points.get(i).y());
        }
        Color color = color(connection.color(), Color.decode("#7c8aa3"));
        float width = (float) Math.max(1, connection.width());
        if ("dashed".equalsIgnoreCase(connection.stroke())) {
            g.setStroke(new BasicStroke(width, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER,
                    10, new float[] { 10f, 7f }, 0));
        } else if ("dotted".equalsIgnoreCase(connection.stroke())) {
            g.setStroke(new BasicStroke(width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_MITER,
                    10, new float[] { 2f, 6f }, 0));
        } else {
            g.setStroke(new BasicStroke(width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        }
        g.setColor(color);
        g.draw(path);
        boolean both = "both".equalsIgnoreCase(connection.arrow());
        if ("end".equalsIgnoreCase(connection.arrow()) || both) {
            arrowHead(g, points.get(points.size() - 2), points.get(points.size() - 1), color);
        }
        if (both) {
            arrowHead(g, points.get(1), points.get(0), color);
        }
    }

    private static void arrowHead(Graphics2D g, Point from, Point to, Color color) {
        double angle = Math.atan2(to.y() - from.y(), to.x() - from.x());
        double size = 9;
        double spread = Math.PI / 7;
        Point left = new Point(to.x() - size * Math.cos(angle - spread),
                to.y() - size * Math.sin(angle - spread));
        Point right = new Point(to.x() - size * Math.cos(angle + spread),
                to.y() - size * Math.sin(angle + spread));
        Polygon head = new Polygon();
        head.addPoint((int) Math.round(to.x()), (int) Math.round(to.y()));
        head.addPoint((int) Math.round(left.x()), (int) Math.round(left.y()));
        head.addPoint((int) Math.round(right.x()), (int) Math.round(right.y()));
        g.setColor(color);
        g.fill(head);
    }

    private static void drawNode(Graphics2D g, DiagramNode node) {
        Shape shape = nodeShape(node);
        g.setColor(color(node.fill(), Color.WHITE));
        g.fill(shape);
        g.setColor(color(node.stroke(), Color.decode("#8a93a6")));
        g.setStroke(new BasicStroke(1.5f));
        g.draw(shape);

        List<String> lines = textLines(node);
        if (lines.isEmpty()) {
            return;
        }
        Shape clip = g.getClip();
        g.clip(shape);
        Color text = color(node.textColor(), Color.decode("#1f2430"));
        g.setColor(text);
        double cx = node.x() + node.width() / 2;
        double cy = node.y() + node.height() / 2;
        Font title = new Font(Font.SANS_SERIF, Font.BOLD, 13);
        Font small = new Font(Font.SANS_SERIF, Font.PLAIN, 11);
        FontMetrics titleMetrics = g.getFontMetrics(title);
        int lineHeight = 15;
        int total = lines.size() * lineHeight;
        int baseline = (int) Math.round(cy - total / 2.0 + titleMetrics.getAscent());
        for (int i = 0; i < lines.size(); i++) {
            Font font = i == 0 ? title : small;
            g.setFont(font);
            FontMetrics metrics = g.getFontMetrics(font);
            String line = lines.get(i);
            int textWidth = metrics.stringWidth(line);
            g.drawString(line, (int) Math.round(cx - textWidth / 2.0),
                    baseline + i * lineHeight);
        }
        g.setClip(clip);
    }

    private static Shape nodeShape(DiagramNode node) {
        double x = node.x();
        double y = node.y();
        double w = node.width();
        double h = node.height();
        return switch (node.shape()) {
            case "circle" -> new Ellipse2D.Double(x, y, w, h);
            case "diamond" -> polygon(new double[] { x + w / 2, x + w, x + w / 2, x },
                    new double[] { y, y + h / 2, y + h, y + h / 2 });
            case "hexagon" -> polygon(new double[] { x + 0.16 * w, x + 0.84 * w, x + w,
                    x + 0.84 * w, x + 0.16 * w, x },
                    new double[] { y, y, y + h / 2, y + h, y + h, y + h / 2 });
            case "pill" -> new RoundRectangle2D.Double(x, y, w, h, h, h);
            case "rounded" -> new RoundRectangle2D.Double(x, y, w, h, 20, 20);
            default -> new RoundRectangle2D.Double(x, y, w, h, 0, 0);
        };
    }

    private static Polygon polygon(double[] xs, double[] ys) {
        Polygon polygon = new Polygon();
        for (int i = 0; i < xs.length; i++) {
            polygon.addPoint((int) Math.round(xs[i]), (int) Math.round(ys[i]));
        }
        return polygon;
    }

    // ------------------------------------------------------------------ comunes

    private static List<String> textLines(DiagramNode node) {
        List<String> lines = new ArrayList<>();
        if (node.label() != null && !node.label().isBlank()) {
            lines.add(node.label());
        }
        if (node.sublabel() != null && !node.sublabel().isBlank()) {
            lines.add(node.sublabel());
        }
        if (node.technology() != null && !node.technology().isBlank()) {
            lines.add(node.technology());
        }
        return lines;
    }

    private static Bounds bounds(DiagramData data) {
        if (data.nodes().isEmpty()) {
            return null;
        }
        double minX = Double.POSITIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY;
        double maxY = Double.NEGATIVE_INFINITY;
        for (DiagramNode node : data.nodes()) {
            minX = Math.min(minX, node.x());
            minY = Math.min(minY, node.y());
            maxX = Math.max(maxX, node.x() + node.width());
            maxY = Math.max(maxY, node.y() + node.height());
        }
        return new Bounds(minX, minY, maxX - minX, maxY - minY);
    }

    private static boolean isDark(String theme) {
        return theme != null && theme.equalsIgnoreCase("dark");
    }

    private static Color color(String value, Color fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        try {
            return Color.decode(value.trim());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private static String num(double value) {
        if (value == Math.rint(value)) {
            return Long.toString((long) value);
        }
        return String.format(Locale.ROOT, "%.1f", value);
    }

    private static String escape(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }
}
