package dev.hiore.components;

import java.awt.geom.Arc2D;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** SVG path data, read once at registration. */
final class SvgPath {
    private static final Pattern NUMBER = Pattern.compile(
            "[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)(?:[eE][+-]?[0-9]+)?");
    private final String data;
    private final Matcher number;
    private int pos;

    SvgPath(String data) {
        this.data = data;
        number = NUMBER.matcher(data);
    }

    boolean more() {
        while (pos < data.length() && Character.isWhitespace(data.charAt(pos))) {
            pos++;
        }
        return pos < data.length();
    }

    private void separator() {
        if (more() && data.charAt(pos) == ',') {
            pos++;
            more();
        }
    }

    double next() {
        separator();
        if (!number.region(pos, data.length()).lookingAt()) {
            throw new IllegalArgumentException("Expected SVG number at " + pos);
        }
        pos = number.end();
        double value = Double.parseDouble(number.group());
        if (!Double.isFinite(value) || Math.abs(value) > 1_000_000) {
            throw new IllegalArgumentException("SVG coordinate outside supported range");
        }
        return value;
    }

    private boolean flag() {
        separator();
        if (pos >= data.length() || "01".indexOf(data.charAt(pos)) < 0) {
            throw new IllegalArgumentException("Expected SVG arc flag at " + pos);
        }
        return data.charAt(pos++) == '1';
    }

    Path2D.Double parse() {
        var path = new Path2D.Double();
        double x = 0, y = 0, startX = 0, startY = 0, cx = 0, cy = 0;
        char command = 0, previous = 0;
        int count = 0;
        while (more()) {
            if (++count > 2048) {
                throw new IllegalArgumentException("Too many SVG segments");
            }
            if (Character.isLetter(data.charAt(pos))) {
                command = data.charAt(pos++);
            }
            boolean relative = Character.isLowerCase(command);
            double dx = relative ? x : 0;
            double dy = relative ? y : 0;
            char op = Character.toUpperCase(command);
            if (count == 1 && op != 'M') {
                throw new IllegalArgumentException("SVG path must start with moveto");
            }
            switch (op) {
                case 'M' -> {
                    startX = x = dx + next();
                    startY = y = dy + next();
                    path.moveTo(x, y);
                    command = relative ? 'l' : 'L';
                }
                case 'L' -> path.lineTo(x = dx + next(), y = dy + next());
                case 'H' -> path.lineTo(x = dx + next(), y);
                case 'V' -> path.lineTo(x, y = dy + next());
                case 'C', 'S' -> {
                    boolean reflect = previous == 'C' || previous == 'S';
                    double x1 = op == 'C' ? dx + next() : reflect ? 2 * x - cx : x;
                    double y1 = op == 'C' ? dy + next() : reflect ? 2 * y - cy : y;
                    cx = dx + next();
                    cy = dy + next();
                    path.curveTo(x1, y1, cx, cy, x = dx + next(), y = dy + next());
                }
                case 'Q', 'T' -> {
                    boolean reflect = previous == 'Q' || previous == 'T';
                    cx = op == 'Q' ? dx + next() : reflect ? 2 * x - cx : x;
                    cy = op == 'Q' ? dy + next() : reflect ? 2 * y - cy : y;
                    path.quadTo(cx, cy, x = dx + next(), y = dy + next());
                }
                case 'A' -> {
                    double rx = next(), ry = next(), degrees = next();
                    boolean large = flag(), sweep = flag();
                    double endX = dx + next(), endY = dy + next();
                    arc(path, x, y, rx, ry, degrees, large, sweep, endX, endY);
                    x = endX;
                    y = endY;
                }
                case 'Z' -> {
                    path.closePath();
                    x = startX;
                    y = startY;
                    command = 0;
                }
                default -> throw new IllegalArgumentException("Invalid SVG path command at " + pos);
            }
            previous = op;
        }
        return path;
    }

    // Endpoint to center conversion in unit-circle coordinates (SVG implementation notes).
    private static void arc(Path2D.Double path, double x, double y, double rx, double ry,
                            double degrees, boolean large, boolean sweep, double ex, double ey) {
        if (x == ex && y == ey) {
            return;
        }
        if (rx == 0 || ry == 0) {
            path.lineTo(ex, ey);
            return;
        }
        if (rx < 0 || ry < 0) {
            throw new IllegalArgumentException("Negative SVG arc radius");
        }
        double angle = Math.toRadians(degrees);
        double cos = Math.cos(angle), sin = Math.sin(angle);
        double u = ((x - ex) * cos + (y - ey) * sin) / (2 * rx);
        double v = ((y - ey) * cos - (x - ex) * sin) / (2 * ry);
        double scale = Math.max(1, Math.hypot(u, v));
        u /= scale;
        v /= scale;
        rx *= scale;
        ry *= scale;
        double k = (large == sweep ? -1 : 1) * Math.sqrt(Math.max(0, 1 / (u * u + v * v) - 1));
        double cx = k * v, cy = -k * u;
        double start = Math.atan2(v - cy, u - cx);
        double delta = Math.atan2(-v - cy, -u - cx) - start;
        if (sweep && delta < 0) {
            delta += 2 * Math.PI;
        } else if (!sweep && delta > 0) {
            delta -= 2 * Math.PI;
        }
        if (!Double.isFinite(delta + rx + ry)) {
            throw new IllegalArgumentException("Invalid SVG arc geometry");
        }
        var transform = AffineTransform.getTranslateInstance((x + ex) / 2, (y + ey) / 2);
        transform.rotate(angle);
        transform.scale(rx, ry);
        transform.translate(cx, cy);
        var arc = new Arc2D.Double(-1, -1, 2, 2, -Math.toDegrees(start), -Math.toDegrees(delta), Arc2D.OPEN);
        path.append(arc.getPathIterator(transform), true);
    }
}
