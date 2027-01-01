package dev.hiore.adapter262;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.joml.Matrix3x2f;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class SdfRectStateTest {
    @Test
    void scissorIsForwardedToRenderState() {
        ScreenRectangle scissor = new ScreenRectangle(1, 2, 30, 40);
        SdfRectState state = new SdfRectState(null, new Matrix3x2f(),
                0f, 0f, 10f, 10f, 0, 2, 1, scissor);
        assertSame(scissor, state.scissorArea());
    }

    @Test
    void preservesSubpixelFloatSizeAndRadiusWithoutRoundingTruncation() {
        // Short 1px-thick line capsule centered at origin: length 2.375 + thickness 1.0 = 3.375
        float capsuleLen = Fabric26RenderContext.lineCapsuleLength(2.375f, 1.0f);
        assertEquals(3.375f, capsuleLen, 0.0001f);

        SdfRectState state = new SdfRectState(null, new Matrix3x2f().translate(50f, 50f),
                -capsuleLen * 0.5f, -0.5f, capsuleLen * 0.5f, 0.5f,
                0xFFFFFFFF, 0.5f, 0f, null);
        // Conservative floor/ceil outer bounds: [-2..2, -1..1] shifted by (50, 50) -> [48..52, 49..51]
        assertNotNull(state.bounds());
        assertEquals(new ScreenRectangle(48, 49, 4, 2), state.bounds());

        List<float[]> uvs = new ArrayList<>();
        List<int[]> uv1s = new ArrayList<>();
        List<int[]> uv2s = new ArrayList<>();
        VertexConsumer consumer = (VertexConsumer) Proxy.newProxyInstance(
                VertexConsumer.class.getClassLoader(),
                new Class<?>[]{VertexConsumer.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "addVertexWith2DPose", "setColor" -> proxy;
                    case "setUv" -> {
                        uvs.add(new float[]{(Float) args[0], (Float) args[1]});
                        yield proxy;
                    }
                    case "setUv1" -> {
                        uv1s.add(new int[]{(Integer) args[0], (Integer) args[1]});
                        yield proxy;
                    }
                    case "setUv2" -> {
                        uv2s.add(new int[]{(Integer) args[0], (Integer) args[1]});
                        yield proxy;
                    }
                    default -> throw new UnsupportedOperationException(method.getName());
                });
        state.buildVertices(consumer);

        assertEquals(4, uvs.size());
        assertEquals(0f, uvs.get(0)[0], 0.0001f);
        assertEquals(0f, uvs.get(0)[1], 0.0001f);
        assertEquals(3.375f, uvs.get(2)[0], 0.0001f);
        assertEquals(1.0f, uvs.get(2)[1], 0.0001f);

        // Fixed-point 1/8 px encoding: radius 0.5 -> 4, width 3.375 -> 27, height 1.0 -> 8
        assertEquals(4, uv1s.get(0)[0]);
        assertEquals(0, uv1s.get(0)[1]);
        assertEquals(27, uv2s.get(0)[0]);
        assertEquals(8, uv2s.get(0)[1]);
    }
}