package dev.hiore.core.geom;

import java.util.Arrays;

/** Reusable arc-length splitter. Each piece carries the preceding direction at a real join. */
public final class StrokePath {
    public static final int LIMIT = 8192;
    public static final int STRIDE = 7;
    public static final int FLAT_START = 1;
    public static final int FLAT_END = 2;
    public static final int MITER = 4;
    private float[] data = new float[STRIDE * 8];
    private int count;
    private float left, top, right, bottom;
    private float ux, uy;
    private boolean previousContinues;

    public int size() { return count; }
    public float get(int segment, int field) { return data[segment * STRIDE + field]; }
    public float left() { return left; }
    public float top() { return top; }
    public float right() { return right; }
    public float bottom() { return bottom; }

    public boolean same(StrokePath other) {
        return count == other.count && Arrays.equals(data, 0, count * STRIDE, other.data, 0, count * STRIDE);
    }

    public boolean build(float[] xs, float[] ys, int n, boolean closed, float dash, float gap,
                         float phase, boolean round, boolean miter) {
        count = 0;
        previousContinues = false;
        if (xs == null || ys == null || n < 2 || n > xs.length || n > ys.length
                || !Float.isFinite(phase) || !Float.isFinite(dash) || !Float.isFinite(gap)) return false;
        left = top = Float.POSITIVE_INFINITY;
        right = bottom = Float.NEGATIVE_INFINITY;
        boolean dashed = dash > 0 && gap > 0;
        double period = (double) dash + gap;
        double initial = (phase - Math.floor(phase)) * period;
        int steps = 0;
        boolean visible = !dashed || initial < dash;
        double remaining = !dashed ? Double.POSITIVE_INFINITY : (visible ? dash : period) - initial;
        for (int i = 1; i < n + (closed ? 1 : 0); i++) {
            int j = i == n ? 0 : i;
            float x = xs[i - 1], y = ys[i - 1];
            double dx = (double) xs[j] - x, dy = (double) ys[j] - y;
            double length = Math.hypot(dx, dy);
            if (!Double.isFinite(length)) return invalid();
            if (length == 0) continue;
            double from = 0;
            while (from < length) {
                if (dashed && ++steps > LIMIT * 2 + 1) return invalid();
                double step = Math.min(remaining, length - from);
                double to = from + step;
                if (!(to > from)) return invalid();
                if (visible) {
                    if (count == LIMIT) return invalid();
                    float ax = (float) (x + dx * (from / length));
                    float ay = (float) (y + dy * (from / length));
                    float bx = to >= length ? xs[j] : (float) (x + dx * (to / length));
                    float by = to >= length ? ys[j] : (float) (y + dy * (to / length));
                    if (ax != bx || ay != by) {
                        add(ax, ay, bx, by, round, miter);
                        ux = (float) (dx / length);
                        uy = (float) (dy / length);
                        previousContinues = true;
                    }
                }
                from = to;
                remaining -= step;
                if (remaining <= 0) {
                    visible = !visible;
                    previousContinues = false;
                    remaining = visible ? dash : gap;
                }
            }
        }
        if (count > 1 && (closed || xs[0] == xs[n - 1] && ys[0] == ys[n - 1])
                && previousContinues && data[0] == xs[0] && data[1] == ys[0]) {
            join(0, miter);
        }
        return count > 0;
    }

    public static final int STEPS = 4;

    /** Shape-preserving cubic interpolation for equally spaced chart samples. Never edits the inputs. */
    public static int monotone(float[] x, float[] y, int count, float[] outX, float[] outY) {
        int n = 0;
        for (int i = 0; i < count - 1; ++i) {
            float delta = y[i + 1] - y[i];
            float start = i == 0 ? delta : tangent(y[i] - y[i - 1], delta);
            float end = i + 2 == count ? delta : tangent(delta, y[i + 2] - y[i + 1]);
            for (int j = 0; j < STEPS; ++j) {
                float t = j / (float) STEPS;
                outX[n] = x[i] + (x[i + 1] - x[i]) * t;
                outY[n++] = y[i] + t * (start + t * ((3 * delta - 2 * start - end)
                        + t * (start + end - 2 * delta)));
            }
        }
        if (count > 0) {
            outX[n] = x[count - 1];
            outY[n++] = y[count - 1];
        }
        return n;
    }

    private static float tangent(float a, float b) {
        return a * b <= 0 ? 0 : 2 * a * b / (a + b);
    }

    private boolean invalid() {
        count = 0;
        return false;
    }

    private void add(float x, float y, float endX, float endY, boolean round, boolean miter) {
        int base = count * STRIDE;
        // A flat dash can end less than half a width after a collinear sample. Eliminate that
        // redundant interior cap so it cannot protrude through the actual terminal cut.
        if (previousContinues && (endX - x) * uy == (endY - y) * ux
                && (endX - x) * ux + (endY - y) * uy > 0) {
            data[base - STRIDE + 2] = endX;
            data[base - STRIDE + 3] = endY;
        } else {
            append(base, x, y, endX, endY, round, miter);
        }
        left = Math.min(left, Math.min(x, endX));
        top = Math.min(top, Math.min(y, endY));
        right = Math.max(right, Math.max(x, endX));
        bottom = Math.max(bottom, Math.max(y, endY));
    }

    private void append(int base, float x, float y, float endX, float endY, boolean round, boolean miter) {
        if (base == data.length) data = Arrays.copyOf(data, data.length * 2);
        data[base] = x;
        data[base + 1] = y;
        data[base + 2] = endX;
        data[base + 3] = endY;
        data[base + 4] = data[base + 5] = 0;
        data[base + 6] = round ? 0 : FLAT_START | FLAT_END;
        if (previousContinues) join(base, miter);
        count++;
    }

    private void join(int base, boolean miter) {
        int before = count * STRIDE - 1;
        data[before] = (int) data[before] & ~FLAT_END;
        data[base + 4] = ux;
        data[base + 5] = uy;
        data[base + 6] = ((int) data[base + 6] & ~FLAT_START) | (miter ? MITER : 0);
    }
}
