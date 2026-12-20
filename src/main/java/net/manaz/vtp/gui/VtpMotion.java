package net.manaz.vtp.gui;

/** Time-based visual interpolation; never delays prediction data or input geometry. */
public final class VtpMotion {
    private VtpMotion() {}
    public static float approach(float current, float target, double seconds, double responseSeconds) {
        if (seconds <= 0) return current;
        float value = (float) (target + (current - target) * Math.exp(-seconds / responseSeconds));
        return Math.abs(value - target) < 0.001f ? target : value;
    }
    public static int lerp(float t, int from, int to) { return from + Math.round(t * (to - from)); }
    /**
     * For anything that moves or changes size. {@link Value} creeps towards its target, so its last pixels are passed one by
     * one, each edge and text at another moment, which looks like trembling. This one slows down too, but arrives on time.
     */
    public static final class Glide {
        private final double duration;
        private long lastNanos;
        private double elapsed;
        private float from, value, target;
        public Glide(double seconds) { duration = seconds; elapsed = seconds; }
        public float sample(float next) {
            long now = System.nanoTime();
            // A slow frame, such as the first one of a page, must not swallow the movement.
            double seconds = lastNanos == 0 ? 0 : Math.min(0.05, (now - lastNanos) / 1.0e9);
            lastNanos = now;
            if (next != target) { from = value; target = next; elapsed = 0; }
            elapsed = Math.min(duration, elapsed + seconds);
            double left = 1 - elapsed / duration;
            return value = left <= 0 ? target : (float) (target + (from - target) * left * left * left);
        }
    }
    /** For colors and highlights only. */
    public static final class Value {
        private long lastNanos;
        private float value;
        public float sample(float target) { return sample(target, 0.045); }
        public float sample(float target, double responseSeconds) {
            long now = System.nanoTime();
            double seconds = lastNanos == 0 ? 0 : Math.min(0.25, (now - lastNanos) / 1.0e9);
            lastNanos = now;
            value = approach(value, target, seconds, responseSeconds);
            return value;
        }
    }
}