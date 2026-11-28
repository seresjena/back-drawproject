package app.arquidraw.backend.service;

import app.arquidraw.backend.model.Bounds;
import app.arquidraw.backend.model.DiagramNode;
import app.arquidraw.backend.model.Point;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Calculo de rutas ortogonales y posiciones libres para el MCP (fase 7).
 *
 * <p>Replica los invariantes de {@code frontend/src/app/core/geometry/rules.ts}:
 * salida y entrada perpendiculares, como mucho dos angulos, forma H-V-H / V-H-V
 * (o una L) y sin atravesar los nodos extremos. Entre rutas validas se prefiere
 * la que no cruza otros nodos y, a igualdad, la mas corta.
 */
public final class DiagramRouter {

    /** Distancia del primer tramo antes de girar (igual que el frontend). */
    public static final double STUB = 24;

    private static final double EPS = 0.5;
    /** Peso de un pixel de cruce sobre un nodo intermedio (evitacion blanda). */
    private static final double OBSTACLE_WEIGHT = 1e9;
    private static final double CHANGE_SIDE_PENALTY = 1e15;
    /** Separacion entre un nodo y la posicion sugerida. */
    private static final double PLACE_GAP = 60;
    private static final Set<String> SIDES = Set.of("top", "right", "bottom", "left");

    private DiagramRouter() {
    }

    /** Ruta elegida: polilinea, puntos de paso manuales (0 o 1) y cruces con nodos. */
    public record Route(List<Point> points, List<Point> waypoints, int bends,
            double obstacleLength) {

        public boolean crossesNodes() {
            return obstacleLength > EPS;
        }
    }

    /** Posicion sugerida y si se encontro libre de superposicion. */
    public record Placement(Point point, boolean free) {
    }

    private record SidePair(String aSide, String bSide) {
    }

    private record Candidate(List<Point> points, double score, double obstacleLength) {
    }

    /**
     * Calcula la mejor ruta ortogonal entre dos nodos. {@code aSide}/{@code bSide}
     * admiten {@code auto}; {@code obstacles} son los nodos del nivel (se
     * descartan los extremos).
     */
    public static Route route(DiagramNode a, DiagramNode b, String aSide, String bSide,
            List<DiagramNode> obstacles) {
        Bounds ar = rect(a);
        Bounds br = rect(b);
        List<Bounds> obs = new ArrayList<>();
        if (obstacles != null) {
            for (DiagramNode node : obstacles) {
                if (!node.id().equals(a.id()) && !node.id().equals(b.id())) {
                    obs.add(rect(node));
                }
            }
        }
        String aPreferred = normalizeSide(aSide);
        String bPreferred = normalizeSide(bSide);
        SidePair pair = chooseSides(ar, br, aPreferred, bPreferred, obs);
        Candidate best = bestRoute(ar, br, pair.aSide, pair.bSide, obs);
        if (best == null) {
            throw new IllegalArgumentException("No se pudo calcular una ruta valida entre "
                    + a.id() + " y " + b.id() + " con los lados " + pair.aSide + "/"
                    + pair.bSide + ".");
        }
        // Con dos angulos se guarda un unico punto de paso para que el editor
        // reproduzca exactamente esta ruta (util cuando rodea un obstaculo).
        List<Point> waypoints = deriveWaypoints(best.points(), pair.aSide);
        return new Route(best.points(), waypoints, bendCount(best.points()),
                best.obstacleLength());
    }

    /**
     * Busca una esquina libre al lado de {@code near}. Empieza a la separacion
     * {@link #PLACE_GAP} y se aleja en pasos de cuadricula hasta no superponerse
     * con ningun otro nodo.
     */
    public static Placement suggestPosition(DiagramNode near, String sideRaw, double width,
            double height, List<DiagramNode> others, double grid) {
        String side = normalizeSide(sideRaw);
        if (side == null) {
            side = "right";
        }
        double w = width > 0 ? width : 160;
        double h = height > 0 ? height : 80;
        double step = grid > 0 ? grid : 10;
        double cx = near.x() + near.width() / 2;
        double cy = near.y() + near.height() / 2;
        double baseX;
        double baseY;
        switch (side) {
            case "left" -> {
                baseX = near.x() - PLACE_GAP - w;
                baseY = cy - h / 2;
            }
            case "top" -> {
                baseX = cx - w / 2;
                baseY = near.y() - PLACE_GAP - h;
            }
            case "bottom" -> {
                baseX = cx - w / 2;
                baseY = near.y() + near.height() + PLACE_GAP;
            }
            default -> {
                baseX = near.x() + near.width() + PLACE_GAP;
                baseY = cy - h / 2;
            }
        }
        baseX = snap(baseX, step);
        baseY = snap(baseY, step);
        boolean horizontal = side.equals("left") || side.equals("right");
        for (int ring = 0; ring <= 24; ring++) {
            double outward = ring * step;
            int limit = 60;
            for (int i = 0; i <= limit; i++) {
                int sign = i == 0 ? 1 : (i % 2 == 1 ? 1 : -1);
                int slot = (i + 1) / 2;
                double along = sign * slot * step;
                double x = baseX;
                double y = baseY;
                if (horizontal) {
                    y = snap(baseY + along, step);
                    x = snap(baseX + (side.equals("right") ? outward : -outward), step);
                } else {
                    x = snap(baseX + along, step);
                    y = snap(baseY + (side.equals("bottom") ? outward : -outward), step);
                }
                if (isFree(x, y, w, h, others, step / 2)) {
                    return new Placement(new Point(x, y), true);
                }
            }
        }
        double fallbackX = baseX;
        double fallbackY = baseY;
        if (others != null && !others.isEmpty()) {
            double maxX = Double.NEGATIVE_INFINITY;
            double maxY = Double.NEGATIVE_INFINITY;
            for (DiagramNode node : others) {
                maxX = Math.max(maxX, node.x() + node.width());
                maxY = Math.max(maxY, node.y() + node.height());
            }
            if (horizontal) {
                fallbackX = snap(maxX + PLACE_GAP, step);
                fallbackY = baseY;
            } else {
                fallbackY = snap(maxY + PLACE_GAP, step);
                fallbackX = baseX;
            }
        }
        return new Placement(new Point(fallbackX, fallbackY), false);
    }

    /** Punto medio del lado de un nodo (extremo de la conexion). */
    public static Point portPoint(DiagramNode node, String sideRaw) {
        String side = normalizeSide(sideRaw);
        if (side == null) {
            side = "right";
        }
        double cx = node.x() + node.width() / 2;
        double cy = node.y() + node.height() / 2;
        return switch (side) {
            case "top" -> new Point(cx, node.y());
            case "bottom" -> new Point(cx, node.y() + node.height());
            case "left" -> new Point(node.x(), cy);
            default -> new Point(node.x() + node.width(), cy);
        };
    }

    /** Devuelve el lado si es valido; {@code null} para auto/desconocido. */
    public static String normalizeSide(String side) {
        if (side == null) {
            return null;
        }
        String value = side.trim().toLowerCase();
        return SIDES.contains(value) ? value : null;
    }

    // ------------------------------------------------------------------ rutas

    private static SidePair chooseSides(Bounds ar, Bounds br, String aPreferred,
            String bPreferred, List<Bounds> obstacles) {
        if (aPreferred != null && bPreferred != null
                && !axisOf(aPreferred).equals(axisOf(bPreferred))) {
            return new SidePair(aPreferred, bPreferred);
        }
        SidePair naturalH = centerX(br) >= centerX(ar)
                ? new SidePair("right", "left")
                : new SidePair("left", "right");
        SidePair naturalV = centerY(br) >= centerY(ar)
                ? new SidePair("bottom", "top")
                : new SidePair("top", "bottom");
        List<SidePair> pairs = new ArrayList<>();
        addPair(pairs, naturalH);
        addPair(pairs, naturalV);
        if (aPreferred != null) {
            addPair(pairs, new SidePair(aPreferred,
                    axisOf(aPreferred).equals("h") ? naturalH.bSide() : naturalV.bSide()));
        }
        if (bPreferred != null) {
            addPair(pairs, new SidePair(
                    axisOf(bPreferred).equals("h") ? naturalH.aSide() : naturalV.aSide(),
                    bPreferred));
        }
        if (aPreferred != null && bPreferred != null) {
            addPair(pairs, new SidePair(aPreferred, bPreferred));
        }

        SidePair[] best = new SidePair[1];
        double[] bestScore = { Double.POSITIVE_INFINITY };
        double[] bestObstacle = { Double.POSITIVE_INFINITY };
        evaluate(pairs, ar, br, aPreferred, bPreferred, obstacles, best, bestScore, bestObstacle);

        if (bestObstacle[0] > EPS) {
            List<SidePair> extra = new ArrayList<>();
            for (String aSide : SIDES) {
                for (String bSide : SIDES) {
                    addPair(extra, new SidePair(aSide, bSide));
                }
            }
            extra.removeIf(pair -> pairs.stream().anyMatch(p -> p.aSide().equals(pair.aSide())
                    && p.bSide().equals(pair.bSide())));
            evaluate(extra, ar, br, aPreferred, bPreferred, obstacles, best, bestScore,
                    bestObstacle);
        }
        if (best[0] != null) {
            return best[0];
        }
        if (aPreferred != null && bPreferred != null
                && axisOf(aPreferred).equals(axisOf(bPreferred))) {
            return new SidePair(aPreferred, bPreferred);
        }
        return naturalH;
    }

    private static void evaluate(List<SidePair> pairs, Bounds ar, Bounds br, String aPreferred,
            String bPreferred, List<Bounds> obstacles, SidePair[] best, double[] bestScore,
            double[] bestObstacle) {
        for (SidePair pair : pairs) {
            Candidate candidate = bestRoute(ar, br, pair.aSide(), pair.bSide(), obstacles);
            if (candidate == null) {
                continue;
            }
            double changePenalty = 0;
            if (aPreferred != null && !aPreferred.equals(pair.aSide())) {
                changePenalty += CHANGE_SIDE_PENALTY;
            }
            if (bPreferred != null && !bPreferred.equals(pair.bSide())) {
                changePenalty += CHANGE_SIDE_PENALTY;
            }
            double score = candidate.score() + changePenalty;
            if (score < bestScore[0]) {
                bestScore[0] = score;
                bestObstacle[0] = candidate.obstacleLength();
                best[0] = pair;
            }
        }
    }

    private static void addPair(List<SidePair> pairs, SidePair pair) {
        if (!axisOf(pair.aSide()).equals(axisOf(pair.bSide()))) {
            return;
        }
        boolean exists = pairs.stream().anyMatch(p -> p.aSide().equals(pair.aSide())
                && p.bSide().equals(pair.bSide()));
        if (!exists) {
            pairs.add(pair);
        }
    }

    private static Candidate bestRoute(Bounds ar, Bounds br, String aSide, String bSide,
            List<Bounds> obstacles) {
        Candidate best = null;
        for (List<Point> candidate : candidateRoutes(ar, br, aSide, bSide, obstacles)) {
            List<Point> points = clean(candidate);
            if (points.size() < 2 || !isValid(points, ar, br, aSide, bSide)
                    || hasSelfOverlap(points)) {
                continue;
            }
            double obstacle = obstacleLength(points, obstacles);
            double score = obstacle * OBSTACLE_WEIGHT + length(points) + bendCount(points) * 4;
            if (best == null || score < best.score()) {
                best = new Candidate(points, score, obstacle);
            }
        }
        return best;
    }

    private static List<List<Point>> candidateRoutes(Bounds ar, Bounds br, String aSide,
            String bSide, List<Bounds> obstacles) {
        String aAxis = axisOf(aSide);
        String bAxis = axisOf(bSide);
        Point a = portPoint(ar, aSide);
        Point b = portPoint(br, bSide);
        List<List<Point>> out = new ArrayList<>();
        if (aAxis.equals("h") && bAxis.equals("h")) {
            Point aStub = offset(a, aSide, STUB);
            Point bStub = offset(b, bSide, STUB);
            Set<Double> xs = new LinkedHashSet<>();
            xs.add(aStub.x());
            xs.add(bStub.x());
            xs.add((aStub.x() + bStub.x()) / 2);
            xs.addAll(outsideCoords(true, ar, br));
            if (obstacles != null) {
                for (Bounds rect : obstacles) {
                    xs.add(rect.x() - STUB);
                    xs.add(rect.x() + rect.width() + STUB);
                }
            }
            for (double x : xs) {
                out.add(List.of(a, new Point(x, a.y()), new Point(x, b.y()), b));
            }
            return out;
        }
        if (aAxis.equals("v") && bAxis.equals("v")) {
            Point aStub = offset(a, aSide, STUB);
            Point bStub = offset(b, bSide, STUB);
            Set<Double> ys = new LinkedHashSet<>();
            ys.add(aStub.y());
            ys.add(bStub.y());
            ys.add((aStub.y() + bStub.y()) / 2);
            ys.addAll(outsideCoords(false, ar, br));
            if (obstacles != null) {
                for (Bounds rect : obstacles) {
                    ys.add(rect.y() - STUB);
                    ys.add(rect.y() + rect.height() + STUB);
                }
            }
            for (double y : ys) {
                out.add(List.of(a, new Point(a.x(), y), new Point(b.x(), y), b));
            }
            return out;
        }
        out.add(List.of(a, new Point(b.x(), a.y()), b));
        out.add(List.of(a, new Point(a.x(), b.y()), b));
        return out;
    }

    private static List<Double> outsideCoords(boolean xAxis, Bounds ar, Bounds br) {
        double aLo = xAxis ? ar.x() : ar.y();
        double aHi = xAxis ? ar.x() + ar.width() : ar.y() + ar.height();
        double bLo = xAxis ? br.x() : br.y();
        double bHi = xAxis ? br.x() + br.width() : br.y() + br.height();
        List<Double> out = new ArrayList<>();
        out.add(aLo - STUB);
        out.add(aHi + STUB);
        out.add(bLo - STUB);
        out.add(bHi + STUB);
        out.add(Math.min(aLo, bLo) - STUB);
        out.add(Math.max(aHi, bHi) + STUB);
        return out;
    }

    private static boolean isValid(List<Point> points, Bounds ar, Bounds br, String aSide,
            String bSide) {
        if (bendCount(points) > 2) {
            return false;
        }
        String shape = shape(points);
        if (shape == null || shape.length() > 3) {
            return false;
        }
        if (!startsPerpendicular(points, aSide) || !endsPerpendicular(points, bSide)) {
            return false;
        }
        int last = points.size() - 2;
        boolean firstOut = startsPerpendicular(points, aSide);
        boolean lastIn = endsPerpendicular(points, bSide);
        for (int i = 0; i < points.size() - 1; i++) {
            Point p = points.get(i);
            Point q = points.get(i + 1);
            if (!(i == 0 && firstOut) && overlapLength(p, q, ar) > EPS) {
                return false;
            }
            if (!(i == last && lastIn) && overlapLength(p, q, br) > EPS) {
                return false;
            }
        }
        return true;
    }

    private static boolean startsPerpendicular(List<Point> points, String side) {
        Point n = normal(side);
        return alongDir(points.get(0), points.get(1), n);
    }

    private static boolean endsPerpendicular(List<Point> points, String side) {
        Point n = normal(side);
        return alongDir(points.get(points.size() - 2), points.get(points.size() - 1),
                new Point(-n.x(), -n.y()));
    }

    private static boolean alongDir(Point p, Point q, Point n) {
        double dx = q.x() - p.x();
        double dy = q.y() - p.y();
        double dot = dx * n.x() + dy * n.y();
        double cross = dx * n.y() - dy * n.x();
        return dot > EPS && Math.abs(cross) <= EPS;
    }

    private static Point normal(String side) {
        return switch (side) {
            case "top" -> new Point(0, -1);
            case "bottom" -> new Point(0, 1);
            case "left" -> new Point(-1, 0);
            default -> new Point(1, 0);
        };
    }

    private static Point offset(Point point, String side, double distance) {
        Point n = normal(side);
        return new Point(point.x() + n.x() * distance, point.y() + n.y() * distance);
    }

    private static String axisOf(String side) {
        return side.equals("left") || side.equals("right") ? "h" : "v";
    }

    private static String shape(List<Point> points) {
        StringBuilder shape = new StringBuilder();
        for (int i = 0; i < points.size() - 1; i++) {
            String axis = segmentAxis(points.get(i), points.get(i + 1));
            if (axis == null) {
                return null;
            }
            if (shape.length() == 0 || shape.charAt(shape.length() - 1) != axis.charAt(0)) {
                shape.append(axis);
            }
        }
        return shape.toString();
    }

    private static int bendCount(List<Point> points) {
        return Math.max(0, clean(points).size() - 2);
    }

    private static String segmentAxis(Point a, Point b) {
        if (Math.abs(a.y() - b.y()) <= EPS) {
            return "h";
        }
        if (Math.abs(a.x() - b.x()) <= EPS) {
            return "v";
        }
        return null;
    }

    private static List<Point> clean(List<Point> points) {
        List<Point> out = new ArrayList<>();
        for (Point point : points) {
            Point last = out.isEmpty() ? null : out.get(out.size() - 1);
            if (last == null || Math.abs(last.x() - point.x()) > EPS
                    || Math.abs(last.y() - point.y()) > EPS) {
                out.add(new Point(point.x(), point.y()));
            }
        }
        int i = 1;
        while (i < out.size() - 1) {
            Point a = out.get(i - 1);
            Point b = out.get(i);
            Point c = out.get(i + 1);
            String ab = segmentAxis(a, b);
            if (ab != null && ab.equals(segmentAxis(b, c))) {
                out.remove(i);
                i = Math.max(1, i - 1);
            } else {
                i++;
            }
        }
        return out;
    }

    private static boolean hasSelfOverlap(List<Point> points) {
        List<String> axes = new ArrayList<>();
        for (int i = 0; i < points.size() - 1; i++) {
            String axis = segmentAxis(points.get(i), points.get(i + 1));
            if (axis == null) {
                return true;
            }
            axes.add(axis);
        }
        for (int i = 0; i < axes.size(); i++) {
            for (int j = i + 2; j < axes.size(); j++) {
                if (!axes.get(i).equals(axes.get(j))) {
                    continue;
                }
                Point a = points.get(i);
                Point b = points.get(i + 1);
                Point c = points.get(j);
                Point d = points.get(j + 1);
                if (axes.get(i).equals("h")) {
                    if (Math.abs(a.y() - c.y()) > EPS) {
                        continue;
                    }
                    double lo = Math.max(Math.min(a.x(), b.x()), Math.min(c.x(), d.x()));
                    double hi = Math.min(Math.max(a.x(), b.x()), Math.max(c.x(), d.x()));
                    if (hi - lo > EPS) {
                        return true;
                    }
                } else {
                    if (Math.abs(a.x() - c.x()) > EPS) {
                        continue;
                    }
                    double lo = Math.max(Math.min(a.y(), b.y()), Math.min(c.y(), d.y()));
                    double hi = Math.min(Math.max(a.y(), b.y()), Math.max(c.y(), d.y()));
                    if (hi - lo > EPS) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static double obstacleLength(List<Point> points, List<Bounds> obstacles) {
        if (obstacles == null || obstacles.isEmpty()) {
            return 0;
        }
        double total = 0;
        for (int i = 0; i < points.size() - 1; i++) {
            for (Bounds rect : obstacles) {
                total += overlapLength(points.get(i), points.get(i + 1), rect);
            }
        }
        return total;
    }

    private static double overlapLength(Point p, Point q, Bounds rect) {
        if (Math.abs(p.y() - q.y()) <= EPS) {
            if (p.y() < rect.y() - EPS || p.y() > rect.y() + rect.height() + EPS) {
                return 0;
            }
            double lo = Math.max(Math.min(p.x(), q.x()), rect.x());
            double hi = Math.min(Math.max(p.x(), q.x()), rect.x() + rect.width());
            return Math.max(0, hi - lo);
        }
        if (Math.abs(p.x() - q.x()) <= EPS) {
            if (p.x() < rect.x() - EPS || p.x() > rect.x() + rect.width() + EPS) {
                return 0;
            }
            double lo = Math.max(Math.min(p.y(), q.y()), rect.y());
            double hi = Math.min(Math.max(p.y(), q.y()), rect.y() + rect.height());
            return Math.max(0, hi - lo);
        }
        return 0;
    }

    private static double length(List<Point> points) {
        double total = 0;
        for (int i = 1; i < points.size(); i++) {
            total += Math.hypot(points.get(i).x() - points.get(i - 1).x(),
                    points.get(i).y() - points.get(i - 1).y());
        }
        return total;
    }

    private static List<Point> deriveWaypoints(List<Point> points, String aSide) {
        if (points.size() < 4) {
            return List.of();
        }
        Point first = points.get(0);
        Point last = points.get(points.size() - 1);
        Point bend = points.get(1);
        if (axisOf(aSide).equals("h")) {
            return List.of(new Point(round(bend.x()), round((first.y() + last.y()) / 2)));
        }
        return List.of(new Point(round((first.x() + last.x()) / 2), round(bend.y())));
    }

    private static boolean isFree(double x, double y, double width, double height,
            List<DiagramNode> others, double margin) {
        if (others == null) {
            return true;
        }
        for (DiagramNode node : others) {
            boolean intersects = x - margin < node.x() + node.width()
                    && x + width + margin > node.x()
                    && y - margin < node.y() + node.height()
                    && y + height + margin > node.y();
            if (intersects) {
                return false;
            }
        }
        return true;
    }

    private static double snap(double value, double step) {
        if (step <= 0) {
            return Math.round(value);
        }
        return Math.round(value / step) * step;
    }

    private static double round(double value) {
        return Math.round(value * 10.0) / 10.0;
    }

    private static Point portPoint(Bounds rect, String side) {
        double cx = rect.x() + rect.width() / 2;
        double cy = rect.y() + rect.height() / 2;
        return switch (side) {
            case "top" -> new Point(cx, rect.y());
            case "bottom" -> new Point(cx, rect.y() + rect.height());
            case "left" -> new Point(rect.x(), cy);
            default -> new Point(rect.x() + rect.width(), cy);
        };
    }

    private static double centerX(Bounds rect) {
        return rect.x() + rect.width() / 2;
    }

    private static double centerY(Bounds rect) {
        return rect.y() + rect.height() / 2;
    }

    private static Bounds rect(DiagramNode node) {
        return new Bounds(node.x(), node.y(), node.width(), node.height());
    }
}
