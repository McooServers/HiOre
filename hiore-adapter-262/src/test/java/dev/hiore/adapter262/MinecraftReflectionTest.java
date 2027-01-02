package dev.hiore.adapter262;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.font.FontManager;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Modifier;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Catch changes that would otherwise silently disable GUI drawing, custom fonts or scaling. */
class MinecraftReflectionTest {
    @Test
    void hudReadersResolveEachVanillaBinding() {
        // Exercise the same lazy lookups used in game without launching a world or touching private data.
        for (String group : new String[]{"ToastFields", "ChatFields", "SubtitleFields"}) {
            org.junit.jupiter.api.Assertions.assertDoesNotThrow(
                    () -> Class.forName(VanillaHud.class.getName() + "$" + group), group);
        }
    }

    @Test
    void guiRenderingCanAccessTheCurrentRenderState() throws ReflectiveOperationException {
        checkField(GuiGraphicsExtractor.class, "guiRenderState", GuiRenderState.class, false);
    }

    @Test
    void fontBridgeCanLocateTheManagerSetsAndProvider() {
        assertAll(
                () -> checkField(Minecraft.class, "fontManager", FontManager.class, false),
                () -> checkField(FontManager.class, "fontSets", Map.class, false),
                () -> checkField(Font.class, "provider", Font.Provider.class, false));
    }

    @Test
    void guiScaleCapIsStillAStaticInteger() throws ReflectiveOperationException {
        checkField(Options.class, "MAX_GUI_SCALE_INCLUSIVE", int.class, true);
    }

    private static void checkField(Class<?> owner, String name, Class<?> type, boolean isStatic)
            throws ReflectiveOperationException {
        var field = owner.getDeclaredField(name);
        String target = owner.getName() + "." + name;
        assertEquals(type, field.getType(), target);
        assertEquals(isStatic, Modifier.isStatic(field.getModifiers()), target);
        assertTrue(field.trySetAccessible(), target);
    }
}
