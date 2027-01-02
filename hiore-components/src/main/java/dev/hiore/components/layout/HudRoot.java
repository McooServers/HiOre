package dev.hiore.components.layout;

/** Root policy for a display-only HUD host. */
public enum HudRoot {
    /** Centre the scene at its design size using its configured Fit policy. */
    FIXED,
    /** Measure against the host's full logical window, ignoring design size and Fit. */
    VIEWPORT
}
