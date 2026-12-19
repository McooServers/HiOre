package dev.hiore.core.anim;

/** Closed-form underdamped response in normalized time. Retargeting preserves momentum. */
public final class Spring {
    private static final double DAMPING = 0.72;
    private static final double FREQUENCY = Math.sqrt(1 - DAMPING * DAMPING);
    private static final double EPSILON = 0.0001;
    private double position;
    private double velocity;
    private float target;

    public float value() {
        return (float) position;
    }

    public float velocity() {
        return (float) velocity;
    }

    public void setTarget(float next) {
        if (!Float.isFinite(next)) {
            throw new IllegalArgumentException("non-finite spring target");
        }
        target = next;
    }

    public void snap(float next) {
        setTarget(next);
        position = next;
        velocity = 0;
    }

    public void advance(float seconds, int durationMillis) {
        if (durationMillis <= 0) {
            snap(target);
            return;
        }
        if (!(seconds > 0) || !Float.isFinite(seconds) || position == target && velocity == 0) {
            return;
        }
        double omega = 6000.0 / durationMillis;
        double rate = DAMPING * omega;
        double wave = FREQUENCY * omega;
        double decay = Math.exp(-rate * seconds);
        double cos = Math.cos(wave * seconds);
        double sin = Math.sin(wave * seconds) / wave;
        double delta = position - target;
        position = target + decay * (delta * cos + (velocity + rate * delta) * sin);
        velocity = decay * (velocity * cos - (rate * velocity + omega * omega * delta) * sin);
        if (Math.abs(position - target) < EPSILON && Math.abs(velocity) < EPSILON) {
            snap(target);
        }
    }
}
