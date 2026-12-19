package dev.hiore.components;

import dev.hiore.components.platform.IClipboard;
import dev.hiore.components.platform.IGameObjectRenderer;
import dev.hiore.components.platform.IKeybindBridge;
import dev.hiore.components.platform.IResourceProvider;
import dev.hiore.components.platform.ISoundPlayer;
import dev.hiore.components.platform.ITextMeasurer;
import dev.hiore.components.platform.ITextSource;
import dev.hiore.components.platform.ITimeSource;
import dev.hiore.components.platform.ITextInputHost;
import dev.hiore.theme.OreTheme;

import java.util.function.IntFunction;

public final class ComponentContext {
    private OreTheme theme;
    private final ITextSource textSource;
    private final ITextMeasurer textMeasurer;
    private final IClipboard clipboard;
    private final ISoundPlayer sound;
    private final IKeybindBridge keybind;
    private final ITimeSource time;
    private final IGameObjectRenderer gameObjectRenderer;
    private IResourceProvider resourceProvider;
    private IntFunction<ITextInputHost> textInputs;

    public ComponentContext setTextInputFactory(IntFunction<ITextInputHost> factory) {
        textInputs = factory;
        return this;
    }

    ITextInputHost createTextInput(int limit) {
        return textInputs == null ? null : textInputs.apply(limit);
    }

    public ComponentContext(OreTheme theme, ITextSource textSource, ITextMeasurer textMeasurer,
                            IClipboard clipboard, ISoundPlayer sound,
                            IKeybindBridge keybind, ITimeSource time,
                            IGameObjectRenderer gameObjectRenderer) {
        if (theme == null || textSource == null || textMeasurer == null
                || clipboard == null || sound == null || keybind == null || time == null) {
            throw new NullPointerException("component context dependency");
        }
        this.theme = theme;
        this.textSource = textSource;
        this.textMeasurer = textMeasurer;
        this.clipboard = clipboard;
        this.sound = sound;
        this.keybind = keybind;
        this.time = time;
        this.gameObjectRenderer = gameObjectRenderer;
    }

    /** Swap visual tokens between frames, retaining layout, resources and input state. */
    public void setTheme(OreTheme next) {
        if (!theme.compatibleMetrics(java.util.Objects.requireNonNull(next, "theme"))) {
            throw new IllegalArgumentException("Theme changes layout, font or resources. Remount the scene.");
        }
        theme = next;
    }

    public OreTheme theme() {
        return theme;
    }

    public ITextSource textSource() {
        return textSource;
    }

    public ITextMeasurer textMeasurer() {
        return textMeasurer;
    }

    public IClipboard clipboard() {
        return clipboard;
    }

    public ISoundPlayer sound() {
        return sound;
    }

    public IKeybindBridge keybind() {
        return keybind;
    }

    public ITimeSource time() {
        return time;
    }

    public IGameObjectRenderer gameObjectRenderer() {
        return gameObjectRenderer;
    }

    /**
     * Optional resource provider injected by the platform adapter (P30-13). Widgets that opt into
     * asset-backed rendering use it to distinguish a real asset from the missing placeholder.
     */
    public ComponentContext setResourceProvider(IResourceProvider provider) {
        this.resourceProvider = provider;
        return this;
    }

    public IResourceProvider resourceProvider() {
        return resourceProvider;
    }
}