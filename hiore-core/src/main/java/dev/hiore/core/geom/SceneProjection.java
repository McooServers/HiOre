package dev.hiore.core.geom;

/** A plane projected around its centre. Coefficients are shared by hit testing and the GPU. */
public final class SceneProjection {
    private float cx, cy, tx, ty;
    private float a = 1, b, d = 1, g, h;
    private float ia = 1, ib, id = 1;

    /** Uniform CONTAIN scale used both when preparing assets and when laying out a scene. */
    public static float fitScale(float viewWidth, float viewHeight, float width, float height,
                                 float margin, float minimum, float maximum) {
        float x = Math.max(1f, viewWidth - margin * 2f) / Math.max(1f, width);
        float y = Math.max(1f, viewHeight - margin * 2f) / Math.max(1f, height);
        return Math.max(minimum, Math.min(maximum, Math.min(x, y)));
    }

    /** Rotate one face about a common moving edge. Camera distance is relative to page span. */
    public void setPageTurn(Rect2f box, boolean axisX, float edge, int side, float phase,
                            float degrees, float perspective) {
        float span = axisX ? box.height() : box.width();
        double radians = Math.toRadians(degrees * phase);
        float cos = (float) Math.cos(radians);
        float depth = perspective == 0 || span <= 0 ? 0 : (float) (-side * Math.sin(radians) / (span * perspective));
        float hinge = side * span * 0.5f;
        float shift = edge - hinge * cos / (1 + depth * hinge);
        set(box.x() + box.width() * 0.5f, box.y() + box.height() * 0.5f,
                axisX ? 0 : shift, axisX ? shift : 0, axisX ? 1 : cos, 0, axisX ? cos : 1,
                axisX ? 0 : depth, axisX ? depth : 0);
    }

    public void set(Rect2f bounds, SceneTransform transform, float zoom, float offsetY) {
        float scale = transform.scale() * zoom;
        double rx = Math.toRadians(transform.rotationX());
        double ry = Math.toRadians(transform.rotationY());
        double sx = Math.sin(rx), sy = Math.sin(ry), cosY = Math.cos(ry);
        double depth = transform.distance() == 0 ? 0 : scale / transform.distance();
        float gx = (float) (sy * depth), gy = (float) (-sx * cosY * depth);
        if (!(scale > 0) || !Float.isFinite(scale) || !Float.isFinite(offsetY)
                || !(Math.abs(gx) * bounds.width() + Math.abs(gy) * bounds.height() < 2)) {
            throw new IllegalArgumentException("Scene crosses the camera plane");
        }
        float m00 = (float) (scale * cosY), m11 = (float) (scale * Math.cos(rx));
        float m01 = (float) (scale * sx * sy);
        set(bounds.x() + bounds.width() * 0.5f, bounds.y() + bounds.height() * 0.5f,
                transform.x(), transform.y() + offsetY, m00, m01, m11, gx, gy);
    }

    public void set(float centerX, float centerY, float dx, float dy, float scale) {
        set(centerX, centerY, dx, dy, scale, 0, scale, 0, 0);
    }

    private void set(float centerX, float centerY, float dx, float dy, float xx, float xy, float yy,
                     float gx, float gy) {
        if (!(xx > 0) || !(yy > 0) || !Float.isFinite(1f / xx) || !Float.isFinite(1f / yy)) {
            throw new IllegalArgumentException("Invalid scene scale");
        }
        cx = centerX;
        cy = centerY;
        tx = centerX + dx;
        ty = centerY + dy;
        a = xx;
        b = xy;
        d = yy;
        ia = 1f / xx;
        ib = -xy * ia / yy;
        id = 1f / yy;
        g = gx;
        h = gy;
    }

    public boolean identity() {
        return cx == tx && cy == ty && a == 1 && b == 0 && d == 1 && g == 0 && h == 0;
    }

    public float centerX() { return cx; }
    public float centerY() { return cy; }
    public float targetX() { return tx; }
    public float targetY() { return ty; }
    public float inverseXX() { return ia; }
    public float inverseXY() { return ib; }
    public float inverseYY() { return id; }
    public float depthX() { return g; }
    public float depthY() { return h; }

    public float x(float x, float y) {
        if (identity()) return x;
        float u = x - cx, v = y - cy;
        return tx + (a * u + b * v) / (1 + g * u + h * v);
    }

    public float y(float x, float y) {
        if (identity()) return y;
        float u = x - cx, v = y - cy;
        return ty + d * v / (1 + g * u + h * v);
    }

    public float inverseX(float x, float y) {
        if (identity()) return x;
        float u = ia * (x - tx) + ib * (y - ty), v = id * (y - ty);
        float w = 1 - g * u - h * v;
        return w > 0 ? cx + u / w : -Float.MAX_VALUE;
    }

    public float inverseY(float x, float y) {
        if (identity()) return y;
        float u = ia * (x - tx) + ib * (y - ty), v = id * (y - ty);
        float w = 1 - g * u - h * v;
        return w > 0 ? cy + v / w : -Float.MAX_VALUE;
    }
}
