package dev.hiore.core.geom;

/** Logical translation, positive zoom, X/Y angles in degrees and camera distance (zero for orthographic). */
public record SceneTransform(float x, float y, float scale, float rotationX, float rotationY, float distance) {
    public static final SceneTransform IDENTITY = new SceneTransform(0, 0, 1, 0, 0, 0);

    public SceneTransform {
        if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(scale) || scale <= 0
                || !(Math.abs(rotationX) < 90) || !(Math.abs(rotationY) < 90)
                || !Float.isFinite(distance) || distance < 0) {
            throw new IllegalArgumentException("Non-invertible scene transform");
        }
    }
}
