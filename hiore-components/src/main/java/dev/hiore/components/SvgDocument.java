package dev.hiore.components;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/** A static vector scene. Geometry is parsed once and kept private for reuse at any scale. */
public final class SvgDocument {
    private static final Set<String> ATTRIBUTES = Set.of("id", "width", "height", "viewBox", "version",
            "fill", "stroke", "stroke-width", "stroke-linecap", "stroke-linejoin", "fill-rule",
            "x", "y", "x1", "x2", "y1", "y2", "cx", "cy", "r", "rx", "ry", "d", "points",
            "aria-hidden", "role", "aria-label", "focusable", "transform", "fill-opacity", "stroke-opacity", "opacity");

    private final String source;
    private final boolean usesCurrentColor;
    private final List<Layer> layers = new ArrayList<>();
    private final double x, y, width, height;

    private record Layer(Shape shape, String paint, float opacity) {
    }

    SvgDocument(String source) {
        this.source = source;
        if (source.length() > 65536) {
            throw new IllegalArgumentException("SVG icon exceeds 65536 characters");
        }
        var factory = XMLInputFactory.newDefaultFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        factory.setXMLResolver((publicId, systemId, base, namespace) -> {
            throw new XMLStreamException("External resources are forbidden");
        });
        try {
            var reader = factory.createXMLStreamReader(new StringReader(source));
            try {
                if (reader.nextTag() != XMLStreamConstants.START_ELEMENT || !"svg".equals(reader.getLocalName())) {
                    throw new IllegalArgumentException("Expected SVG root");
                }
                var box = new SvgPath(attr(reader, "viewBox", ""));
                if (box.more()) {
                    x = box.next();
                    y = box.next();
                    width = box.next();
                    height = box.next();
                } else {
                    x = y = 0;
                    width = value(reader, "width", 0);
                    height = value(reader, "height", 0);
                }
                if (box.more() || width <= 0 || height <= 0 || Math.max(width, height) < 0.000001) {
                    throw new IllegalArgumentException("Expected a positive SVG viewBox or width and height");
                }
                read(reader, Style.DEFAULT, new AffineTransform(), 0);
                usesCurrentColor = layers.stream().anyMatch(layer -> layer.paint.equals("currentcolor"));
                while (reader.hasNext()) {
                    reader.next();
                }
            } finally {
                reader.close();
            }
        } catch (XMLStreamException e) {
            throw new IllegalArgumentException("Invalid SVG XML", e);
        }
    }

    public boolean usesCurrentColor() {
        return usesCurrentColor;
    }

    boolean matches(String other) {
        return source.equals(other);
    }

    /** Device-resolution ARGB for the adapter texture preparation stage. */
    public int[] rasterize(int w, int h, int currentColor) {
        if (w < 1 || h < 1 || w > 4096 || h > 4096) {
            throw new IllegalArgumentException("Invalid SVG surface");
        }
        var image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        var g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            double scale = Math.min(w / width, h / height);
            g.translate((w - width * scale) / 2, (h - height * scale) / 2);
            g.scale(scale, scale);
            g.translate(-x, -y);
            for (Layer layer : layers) {
                Color color = color(layer.paint, currentColor);
                g.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(),
                        Math.round(color.getAlpha() * layer.opacity)));
                g.fill(layer.shape);
            }
        } finally {
            g.dispose();
        }
        return ((java.awt.image.DataBufferInt) image.getRaster().getDataBuffer()).getData();
    }

    private void read(XMLStreamReader r, Style parent, AffineTransform outer, int depth) throws XMLStreamException {
        String tag = r.getLocalName();
        String ns = r.getNamespaceURI();
        if (depth > 24 || ns != null && !"http://www.w3.org/2000/svg".equals(ns)) {
            throw new IllegalArgumentException("Invalid SVG depth or namespace");
        }
        for (int i = 0; i < r.getAttributeCount(); i++) {
            if (r.getAttributeNamespace(i) != null || !ATTRIBUTES.contains(r.getAttributeLocalName(i))) {
                throw new IllegalArgumentException("Unsupported SVG attribute " + r.getAttributeName(i));
            }
        }
        Style style = parent.derive(r);
        var matrix = new AffineTransform(outer);
        transform(matrix, attr(r, "transform", ""));
        if (depth == 0 || tag.equals("g")) {
            while (r.nextTag() == XMLStreamConstants.START_ELEMENT) {
                read(r, style, matrix, depth + 1);
            }
            return;
        }
        if (tag.equals("title") || tag.equals("desc")) {
            r.getElementText();
            return;
        }
        Shape shape = shape(r, tag);
        if (shape instanceof Path2D path) {
            path.setWindingRule(style.rule);
        }
        if (!tag.equals("line") && !style.fill.equals("none")) {
            layers.add(new Layer(matrix.createTransformedShape(shape), style.fill, style.opacity * style.fillAlpha));
        }
        if (!style.stroke.equals("none") && style.width > 0) {
            var pen = new BasicStroke(style.width, style.cap, style.join, 4);
            layers.add(new Layer(matrix.createTransformedShape(pen.createStrokedShape(shape)),
                    style.stroke, style.opacity * style.strokeAlpha));
        }
        if (r.nextTag() != XMLStreamConstants.END_ELEMENT) {
            throw new IllegalArgumentException("Unexpected child of " + tag);
        }
    }

    private static final Pattern TRANSFORM = Pattern.compile("[,\\s]*([a-zA-Z]+)\\s*\\(([^()]*)\\)");

    private static void transform(AffineTransform matrix, String text) {
        var matcher = TRANSFORM.matcher(text);
        int pos = 0;
        while (pos < text.length()) {
            if (!matcher.region(pos, text.length()).lookingAt()) {
                throw new IllegalArgumentException("Invalid SVG transform");
            }
            var args = new SvgPath(matcher.group(2));
            double a = args.next();
            switch (matcher.group(1)) {
                case "matrix" -> matrix.concatenate(new AffineTransform(a, args.next(), args.next(),
                        args.next(), args.next(), args.next()));
                case "translate" -> matrix.translate(a, args.more() ? args.next() : 0);
                case "scale" -> matrix.scale(a, args.more() ? args.next() : a);
                case "rotate" -> {
                    if (args.more()) {
                        matrix.rotate(Math.toRadians(a), args.next(), args.next());
                    } else {
                        matrix.rotate(Math.toRadians(a));
                    }
                }
                case "skewX" -> matrix.shear(Math.tan(Math.toRadians(a)), 0);
                case "skewY" -> matrix.shear(0, Math.tan(Math.toRadians(a)));
                default -> throw new IllegalArgumentException("Unsupported SVG transform");
            }
            if (args.more()) {
                throw new IllegalArgumentException("Extra SVG transform arguments");
            }
            pos = matcher.end();
        }
        double[] values = new double[6];
        matrix.getMatrix(values);
        for (double v : values) {
            if (!Double.isFinite(v) || Math.abs(v) > 1_000_000) {
                throw new IllegalArgumentException("Invalid SVG transform range");
            }
        }
    }

    private static Shape shape(XMLStreamReader r, String tag) {
        return switch (tag) {
            case "path" -> {
                String data = attr(r, "d", "");
                if (data.isEmpty()) {
                    throw new IllegalArgumentException("Missing SVG path data");
                }
                yield new SvgPath(data).parse();
            }
            case "polygon", "polyline" -> {
                var points = new SvgPath(attr(r, "points", ""));
                var path = new Path2D.Double();
                path.moveTo(points.next(), points.next());
                while (points.more()) {
                    path.lineTo(points.next(), points.next());
                }
                if (tag.equals("polygon")) {
                    path.closePath();
                }
                yield path;
            }
            case "circle", "ellipse" -> {
                double rx = value(r, tag.equals("circle") ? "r" : "rx", 0);
                double ry = tag.equals("circle") ? rx : value(r, "ry", 0);
                yield new Ellipse2D.Double(value(r, "cx", 0) - rx, value(r, "cy", 0) - ry, rx * 2, ry * 2);
            }
            case "rect" -> {
                double rx = value(r, "rx", value(r, "ry", 0));
                yield new RoundRectangle2D.Double(value(r, "x", 0), value(r, "y", 0),
                        value(r, "width", 0), value(r, "height", 0), rx * 2, value(r, "ry", rx) * 2);
            }
            case "line" -> new Line2D.Double(value(r, "x1", 0), value(r, "y1", 0),
                    value(r, "x2", 0), value(r, "y2", 0));
            default -> throw new IllegalArgumentException("Unsupported SVG element " + tag);
        };
    }

    private static String attr(XMLStreamReader r, String name, String fallback) {
        String text = r.getAttributeValue(null, name);
        return text == null ? fallback : text.trim();
    }

    private static double value(XMLStreamReader r, String name, double fallback) {
        String text = attr(r, name, null);
        if (text == null) {
            return fallback;
        }
        if (text.endsWith("px")) {
            text = text.substring(0, text.length() - 2);
        }
        var input = new SvgPath(text);
        double v = input.next();
        if (input.more()) {
            throw new IllegalArgumentException("Unsupported SVG units for " + name);
        }
        if (v < 0 && (name.startsWith("r") || name.equals("width") || name.equals("height"))) {
            throw new IllegalArgumentException("Negative SVG dimension " + name);
        }
        return v;
    }

    private record Style(String fill, String stroke, float width, int cap, int join, int rule,
                         float opacity, float fillAlpha, float strokeAlpha) {
        static final Style DEFAULT = new Style("black", "none", 1, BasicStroke.CAP_BUTT,
                BasicStroke.JOIN_MITER, Path2D.WIND_NON_ZERO, 1, 1, 1);

        Style derive(XMLStreamReader r) {
            int nextCap = switch (attr(r, "stroke-linecap", "")) {
                case "" -> cap;
                case "butt" -> BasicStroke.CAP_BUTT;
                case "round" -> BasicStroke.CAP_ROUND;
                case "square" -> BasicStroke.CAP_SQUARE;
                default -> throw new IllegalArgumentException("Invalid stroke-linecap");
            };
            int nextJoin = switch (attr(r, "stroke-linejoin", "")) {
                case "" -> join;
                case "miter" -> BasicStroke.JOIN_MITER;
                case "round" -> BasicStroke.JOIN_ROUND;
                case "bevel" -> BasicStroke.JOIN_BEVEL;
                default -> throw new IllegalArgumentException("Invalid stroke-linejoin");
            };
            int nextRule = switch (attr(r, "fill-rule", "")) {
                case "" -> rule;
                case "nonzero" -> Path2D.WIND_NON_ZERO;
                case "evenodd" -> Path2D.WIND_EVEN_ODD;
                default -> throw new IllegalArgumentException("Invalid fill-rule");
            };
            float nextWidth = (float) value(r, "stroke-width", width);
            if (nextWidth < 0) {
                throw new IllegalArgumentException("Negative stroke-width");
            }
            return new Style(paint(r, "fill", fill), paint(r, "stroke", stroke),
                    nextWidth, nextCap, nextJoin, nextRule, opacity * alpha(r, "opacity", 1),
                    alpha(r, "fill-opacity", fillAlpha), alpha(r, "stroke-opacity", strokeAlpha));
        }

        private static float alpha(XMLStreamReader r, String name, float fallback) {
            return Math.clamp((float) value(r, name, fallback), 0f, 1f);
        }

        private static String paint(XMLStreamReader r, String key, String fallback) {
            String paint = attr(r, key, fallback).toLowerCase(java.util.Locale.ROOT);
            if (!paint.equals("none")) {
                color(paint, 0);
            }
            return paint;
        }
    }

    private static Color color(String paint, int current) {
        return switch (paint) {
            case "currentcolor" -> new Color(current, true);
            case "black" -> Color.BLACK;
            case "white" -> Color.WHITE;
            case "red" -> Color.RED;
            case "blue" -> Color.BLUE;
            case "green" -> new Color(0, 128, 0);
            case "yellow" -> Color.YELLOW;
            case "transparent" -> new Color(0, true);
            default -> {
                if (!paint.startsWith("#")) {
                    throw new IllegalArgumentException("Unsupported SVG paint " + paint);
                }
                String hex = paint.substring(1);
                if (hex.length() == 3 || hex.length() == 4) {
                    hex = hex.replaceAll("(.)", "$1$1");
                }
                if (hex.length() == 6) {
                    hex += "ff";
                }
                if (!hex.matches("[0-9a-f]{8}")) {
                    throw new IllegalArgumentException("Invalid SVG color");
                }
                yield new Color(Integer.rotateRight(Integer.parseUnsignedInt(hex, 16), 8), true);
            }
        };
    }
}
