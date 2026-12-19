package dev.hiore.components;

import dev.hiore.components.platform.IRenderContext;
import dev.hiore.components.platform.IText;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.TypeRole;

class TestRenderContext implements IRenderContext {
    private int rectCount;
    private int textCount;

    int rectCount() {
        return rectCount;
    }

    int textCount() {
        return textCount;
    }

    @Override
    public void begin() {
    }

    @Override
    public void end() {
    }

    @Override
    public void submitPixelRect(Rect2f rect, int argb) {
        rectCount++;
    }

    @Override
    public void submitSdfRect(Rect2f rect, int argb, float radius, float border) {
    }

    @Override
    public void submitText(IText text, float x, float y, TypeRole role, ColorRole color) {
        textCount++;
    }

    @Override
    public void pushClip(Rect2f rect) {
    }

    @Override
    public void popClip() {
    }

    @Override
    public void pushTransform(float translateX, float translateY, float scale) {
    }

    @Override
    public void popTransform() {
    }

    @Override
    public void pushOpacity(float alpha) {
    }

    @Override
    public void popOpacity() {
    }
}