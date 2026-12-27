package dev.hiore.components.layout;

import dev.hiore.components.BadgeSeverity;
import dev.hiore.components.LiteralText;
import dev.hiore.components.platform.IText;

import java.util.Objects;

/**
 * KPI metric card entry for {@link DashboardPage}.
 */
public record MetricCard(IText label, IText value, IText detail, BadgeSeverity severity) {
    public MetricCard {
        Objects.requireNonNull(label, "label");
        Objects.requireNonNull(value, "value");
    }

    public static MetricCard of(String label, String value, String detail) {
        return new MetricCard(new LiteralText(label), new LiteralText(value),
                detail == null ? null : new LiteralText(detail), null);
    }

    public static MetricCard of(String label, String value, String detail, BadgeSeverity severity) {
        return new MetricCard(new LiteralText(label), new LiteralText(value),
                detail == null ? null : new LiteralText(detail), severity);
    }
}
