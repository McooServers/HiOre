package dev.hiore.core.anim;

/**
 * Pure, zero-allocation physics kernel for frame-rate-independent momentum scrolling and
 * critically damped elastic (rubber-band) overscroll rebound.
 */
public final class ScrollPhysics {
    /** Exponential velocity decay rate (1/s) while coasting inside {@code [0, maxScroll]}. */
    public static final double DECAY_RATE = 8.5;
    /** Natural angular frequency (rad/s) for critically damped overscroll rebound. */
    public static final double SPRING_OMEGA = 14.0;
    /** Fraction of in-bounds impact velocity cushioned into overscroll at a boundary. */
    public static final double BOUNDARY_TRANSFER = 0.45;
    /** Outward wheel impulse scale (1/s) applied when already at or beyond a boundary. */
    public static final double OVERSCROLL_IMPULSE_SCALE = 11.0;
    /** Maximum mild acceleration boost for rapid consecutive same-direction wheel ticks. */
    public static final double CONSECUTIVE_BOOST_MAX = 0.35;
    /** Maximum in-bounds coasting speed (logical px/s). */
    public static final double MAX_VELOCITY = 3600.0;
    /** Speed threshold (logical px/s) below which residual velocity snaps to rest. */
    public static final double VELOCITY_EPSILON = 0.5;
    /** Distance threshold (logical px) below which overscroll snaps back to the boundary. */
    public static final double POSITION_EPSILON = 0.15;

    private static final float DEFAULT_OVERSCROLL_RATIO = 0.25f;
    private static final float MIN_OVERSCROLL = 16f;
    private static final float MAX_OVERSCROLL = 56f;
    private static final double BOOST_REFERENCE_VELOCITY = 1200.0;

    private double position;
    private double velocity;

    /**
     * Computes a sensible rubber-band stretch limit from the visible viewport extent.
     */
    public static float defaultOverscrollLimit(float viewportExtent) {
        if (!(viewportExtent > 0f) || !Float.isFinite(viewportExtent)) {
            return MIN_OVERSCROLL;
        }
        return Math.max(MIN_OVERSCROLL, Math.min(MAX_OVERSCROLL, viewportExtent * DEFAULT_OVERSCROLL_RATIO));
    }

    public float position() {
        return (float) position;
    }

    public float velocity() {
        return (float) velocity;
    }

    /**
     * Signed distance outside {@code [0, maxScroll]}: negative above top/start, positive below
     * bottom/end, zero when inside bounds.
     */
    public float overscroll(float maxScroll) {
        double max = sanitizeMax(maxScroll);
        if (position < 0.0) {
            return (float) position;
        }
        if (position > max) {
            return (float) (position - max);
        }
        return 0f;
    }

    public boolean isOverscrolled(float maxScroll) {
        return overscroll(maxScroll) != 0f;
    }

    public boolean isActive(float maxScroll) {
        return velocity != 0.0 || isOverscrolled(maxScroll);
    }

    /**
     * Jumps immediately to {@code target} and clears all residual momentum.
     */
    public void stopAt(float target) {
        position = Float.isFinite(target) ? target : 0.0;
        velocity = 0.0;
    }

    /**
     * Clamps {@link #position()} into {@code [0, maxScroll]}. If clamping moved the position,
     * residual velocity is cleared so the widget stays cleanly at rest.
     */
    public void clampBounds(float maxScroll) {
        double max = sanitizeMax(maxScroll);
        if (position < 0.0) {
            position = 0.0;
            velocity = 0.0;
        } else if (position > max) {
            position = max;
            velocity = 0.0;
        }
    }

    /**
     * Shifts position by {@code delta} without altering momentum (used for scroll anchoring when
     * content above the viewport changes height).
     */
    public void shift(float delta) {
        if (Float.isFinite(delta)) {
            position += delta;
        }
    }

    /**
     * Applies a wheel impulse for {@code deltaDistance} logical pixels.
     * Negative distances push toward the start (top/left); positive push toward the end.
     */
    public void impulse(float deltaDistance, float maxScroll, float maxOverscroll) {
        if (deltaDistance == 0f || !Float.isFinite(deltaDistance)) {
            return;
        }
        double max = sanitizeMax(maxScroll);
        double limit = sanitizeLimit(maxOverscroll);
        boolean pushingOutward = (position <= 0.0 && deltaDistance < 0f)
                || (position >= max && deltaDistance > 0f);
        if (pushingOutward) {
            if (limit <= 0.0) {
                clampBounds(maxScroll);
                velocity = 0.0;
                return;
            }
            double stretch = position < 0.0 ? -position : (position > max ? position - max : 0.0);
            double ratio = Math.min(1.0, stretch / limit);
            double resistance = (1.0 - ratio) * (1.0 - ratio);
            if (velocity * deltaDistance < 0.0) {
                velocity = 0.0;
            }
            velocity += deltaDistance * OVERSCROLL_IMPULSE_SCALE * resistance;
            double maxOutV = limit * SPRING_OMEGA * Math.E;
            velocity = Math.max(-maxOutV, Math.min(maxOutV, velocity));
            return;
        }
        if (velocity * deltaDistance < 0.0) {
            velocity = deltaDistance * DECAY_RATE;
        } else {
            double boost = velocity == 0.0
                    ? 1.0
                    : 1.0 + Math.min(CONSECUTIVE_BOOST_MAX,
                            Math.abs(velocity) / BOOST_REFERENCE_VELOCITY * CONSECUTIVE_BOOST_MAX);
            velocity += deltaDistance * DECAY_RATE * boost;
        }
        velocity = Math.max(-MAX_VELOCITY, Math.min(MAX_VELOCITY, velocity));
    }

    /**
     * Advances the physics simulation by {@code deltaSeconds}.
     *
     * @return {@code true} if {@link #position()} changed during this step
     */
    public boolean advance(float deltaSeconds, float maxScroll, float maxOverscroll) {
        if (!(deltaSeconds > 0f) || !Float.isFinite(deltaSeconds)) {
            return false;
        }
        double max = sanitizeMax(maxScroll);
        double limit = sanitizeLimit(maxOverscroll);
        if (velocity == 0.0 && position >= 0.0 && position <= max) {
            return false;
        }
        double startPos = position;
        double dt = deltaSeconds;
        boolean inOverscroll = position < 0.0 || position > max
                || (position == 0.0 && velocity < 0.0)
                || (position == max && velocity > 0.0);
        if (inOverscroll) {
            if (limit <= 0.0) {
                clampBounds(maxScroll);
                velocity = 0.0;
                return position != startPos;
            }
            double bound = (position < 0.0 || (position == 0.0 && velocity < 0.0)) ? 0.0 : max;
            advanceOverscroll(dt, bound, max, limit);
        } else {
            advanceInBounds(dt, max, limit);
        }
        return position != startPos;
    }

    private void advanceOverscroll(double dt, double bound, double max, double limit) {
        double x = position - bound;
        double v = velocity;
        double c2 = v + SPRING_OMEGA * x;
        double decay = Math.exp(-SPRING_OMEGA * dt);
        double nextX = decay * (x + c2 * dt);
        double nextV = decay * (v - SPRING_OMEGA * c2 * dt);
        if (x != 0.0 && x * nextX < 0.0) {
            double tZero = Math.max(0.0, Math.min(dt, -x / c2));
            position = bound;
            velocity = Math.exp(-SPRING_OMEGA * tZero) * c2;
            double remaining = dt - tZero;
            if (remaining > 0.0) {
                advanceInBounds(remaining, max, limit);
            }
            return;
        }
        if (Math.abs(nextX) > limit) {
            nextX = Math.copySign(limit, nextX);
            if (nextV * nextX > 0.0) {
                nextV = 0.0;
            }
        }
        if (Math.abs(nextX) < POSITION_EPSILON && Math.abs(nextV) < VELOCITY_EPSILON && nextX * nextV <= 0.0) {
            position = bound;
            velocity = 0.0;
        } else {
            position = bound + nextX;
            velocity = nextV;
        }
    }

    private void advanceInBounds(double dt, double max, double limit) {
        double decay = Math.exp(-DECAY_RATE * dt);
        double dx = velocity * (1.0 - decay) / DECAY_RATE;
        double candidate = position + dx;
        if (candidate >= 0.0 && candidate <= max) {
            position = candidate;
            velocity *= decay;
            if (Math.abs(velocity) < VELOCITY_EPSILON) {
                position = Math.max(0.0, Math.min(max, position + velocity / DECAY_RATE));
                velocity = 0.0;
            }
            return;
        }
        double bound = candidate < 0.0 ? 0.0 : max;
        double dist = bound - position;
        double ratio = (DECAY_RATE * dist) / velocity;
        double tHit = ratio <= 0.0 ? 0.0 : (ratio >= 1.0 ? dt : -Math.log(1.0 - ratio) / DECAY_RATE);
        double vHit = velocity - DECAY_RATE * dist;
        position = bound;
        if (limit <= 0.0) {
            velocity = 0.0;
            return;
        }
        double maxOutV = limit * SPRING_OMEGA * Math.E;
        velocity = Math.max(-maxOutV, Math.min(maxOutV, vHit * BOUNDARY_TRANSFER));
        double remaining = dt - tHit;
        if (remaining > 0.0 && velocity != 0.0) {
            advanceOverscroll(remaining, bound, max, limit);
        }
    }

    private static double sanitizeMax(float maxScroll) {
        return maxScroll > 0f && Float.isFinite(maxScroll) ? maxScroll : 0.0;
    }

    private static double sanitizeLimit(float maxOverscroll) {
        return maxOverscroll > 0f && Float.isFinite(maxOverscroll) ? maxOverscroll : 0.0;
    }
}
