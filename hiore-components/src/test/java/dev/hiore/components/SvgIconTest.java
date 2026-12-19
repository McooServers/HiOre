package dev.hiore.components;

import dev.hiore.theme.SizeToken;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SvgIconTest {
    private static final String START = "<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 32 32'>";

    private static int[] svg(String body) {
        return new SvgDocument(START + body + "</svg>").rasterize(64, 64, -1);
    }

    @Test
    void closeResetsRelativeOriginAndEvenOddLeavesHoles() {
        var square = svg("<path fill-rule='evenodd' d='M0 0 H32 V32 H0 Z m8 8 h16 v16 h-16 z'/>");
        assertEquals(0xFF000000, square[0]);
        assertEquals(0, square[32 * 64 + 32]);
        assertArrayEquals(square, svg("<path d='M0 0h32v32H0z M8 8v16h16V8z'/>"));
    }

    @Test
    void centersNonSquareViewBoxAndSupportsFilledPrimitives() {
        var rect = new SvgDocument("<svg viewBox='-2 -1 4 2'><rect x='-2' y='-1' width='4' height='2'/></svg>")
                .rasterize(64, 64, -1);
        assertEquals(0, rect[15 * 64]);
        assertEquals(0xFF000000, rect[16 * 64]);
        assertEquals(0xFF000000, rect[47 * 64]);
        assertEquals(0, rect[48 * 64]);
        assertArrayEquals(rect, svg("<polygon points='0,8 32,8 32,24 0,24'/>"));
        assertArrayEquals(rect, new SvgDocument("<svg width='32px' height='32px'><path d='M0 8 32 8 32 24 0 24Z'/></svg>")
                .rasterize(64, 64, -1));
    }

    @Test
    void curvesArcsAndInheritedStroke() {
        var disk = svg("<circle cx='16' cy='16' r='12'/>");
        assertArrayEquals(disk, svg("<ellipse cx='16' cy='16' rx='12' ry='12'/>"));
        assertArrayEquals(disk, svg("<path d='M4 16a12 12 0 1 0 24 0A12 12 0 1 0 4 16z'/>"));
        assertArrayEquals(disk, svg("<path d='M4 16a12 12 0 0 1 24 0A12 12 0 0 1 4 16z'/>"));
        assertArrayEquals(svg("<path d='M0 16q8 -8 16 0t16 0z'/>"),
                svg("<path d='M0 16Q8 8 16 16Q24 24 32 16Z'/>"));
        assertArrayEquals(svg("<path d='M0 16c4 -8 12 -8 16 0s12 8 16 0z'/>"),
                svg("<path d='M0 16C4 8 12 8 16 16C20 24 28 24 32 16Z'/>"));
        String group = "<g fill='none' stroke='currentColor' stroke-width='2' stroke-linecap='round'>";
        var line = svg(group + "<line x1='4' y1='16' x2='28' y2='16'/></g>");
        assertEquals(-1, line[32 * 64 + 32]);
        assertArrayEquals(line, svg(group + "<polyline points='4 16,28 16'/></g>"));
    }

    @Test
    void registrationIsAtomicAndBypassesBitmapRenderer() {
        var key = IconKey.of("test:svg-arrow");
        String arrow = START + "<path d='M0 0H32V32H0Z'/></svg>";
        IconRegistry.registerSvg(key, arrow);
        var data = IconRegistry.getSvg(key);
        IconRegistry.registerSvg(key, arrow);
        assertSame(data, IconRegistry.getSvg(key));
        assertThrows(IllegalArgumentException.class, () -> IconRegistry.registerSvg(key,
                START + "<circle cx='16' cy='16' r='12'/></svg>"));
        assertNotNull(data);
        assertFalse(data.usesCurrentColor());
        assertNull(IconRegistry.get(key));
        assertTrue(IconRegistry.isRegistered(key));
        assertThrows(IllegalArgumentException.class, () -> IconRegistry.register(key, IconRegistry.require(OreIcons.DOT)));
        var render = new TestRenderContext() {
            int calls;

            @Override
            public void submitSvg(SvgDocument svg, dev.hiore.core.geom.Rect2f rect, int tint) {
                assertSame(data, svg);
                calls++;
            }
        };
        new OreIcon(TestFixtures.context(), key, IconSpec.GRID_LG).renderBackground(render);
        assertEquals(0, render.rectCount());
        assertEquals(1, render.calls);
        var button = new OreIconButton(TestFixtures.context(), key, SizeToken.ICON_LG, () -> {});
        button.layoutNode().frame().set(0, 0, 20, 20);
        button.syncFrames();
        button.renderBackground(render);
        button.renderForeground(render);
        assertEquals(2, render.calls);
    }

    @Test
    void preservesLogoColorsAndSubpixelDetailAtDeviceScale() {
        var logo = new SvgDocument(START + "<g transform='translate(2 2)'>"
                + "<circle cx='14' cy='14' r='13' fill='#048adf'/>"
                + "<rect width='10' height='8' x='9' y='10' fill='#ff8000'/>"
                + "<path d='M14 10v8' stroke='currentColor' stroke-width='0.125'/></g></svg>");
        assertTrue(logo.usesCurrentColor());
        int[] pixels = logo.rasterize(512, 512, 0xFF00FF00);
        assertEquals(0xFF048ADF, pixels[256 * 512 + 100]);
        assertEquals(0xFFFF8000, pixels[256 * 512 + 200]);
        assertEquals(0xFF00FF00, pixels[256 * 512 + 256]);
        assertEquals(0xFFFF8000, pixels[256 * 512 + 257]);
        assertTrue(java.util.Arrays.stream(pixels).anyMatch(p -> (p >>> 24) > 0 && (p >>> 24) < 255));
        assertEquals(0, pixels[0]);
        assertEquals(256, logo.rasterize(16, 16, -1).length);
        assertThrows(IllegalArgumentException.class, () -> logo.rasterize(8192, 8192, -1));
    }

    @Test
    void rejectsActiveExternalMalformedAndOversizedInputs() {
        var key = IconKey.of("test:bad-svg");
        for (String bad : new String[]{
                "<!DOCTYPE svg [<!ENTITY x SYSTEM 'file:///missing'>]>" + START + "<title>&x;</title></svg>",
                START + "<path/></svg>", START + "<circle r='-1'/></svg>",
                START + "<script/></svg>", START + "<image href='https://example.invalid'/></svg>",
                START + "<path fill='url(#x)'/></svg>", START + "<path d='M0 0L5'/></svg>",
                START + "<path d='M0 0Z2'/></svg>", START + "<path d='M0 1e999'/></svg>",
                START + "<g transform='bad(1)'/></svg>", "<svg viewBox='0 0 0 1'/>",
                START + "<g>".repeat(25) + "</g>".repeat(25) + "</svg>",
                START + " ".repeat(65536) + "</svg>"}) {
            assertThrows(IllegalArgumentException.class, () -> IconRegistry.registerSvg(key, bad));
            assertFalse(IconRegistry.isRegistered(key));
        }
    }
}
