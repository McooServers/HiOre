package dev.hiore.adapter262;

import dev.hiore.core.geom.Rect2f;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.IdentityHashMap;

/** Per-GUI-queue snapshots. Only standard, rounded HiOre preview submissions opt into correction. */
public final class PipPlacement {
    public interface Owner {
        PipPlacement hiore$placement();
    }

    static final class EntityPose {
        final Vector3f origin = new Vector3f();
        final Quaternionf rotation = new Quaternionf();
        final Quaternionf pitch = new Quaternionf();
    }

    private final IdentityHashMap<PictureInPictureRenderState, Matrix3x2f> offsets = new IdentityHashMap<>();
    private final ArrayList<Matrix3x2f> matrices = new ArrayList<>();
    private final ArrayList<EntityPose> entities = new ArrayList<>();
    private int matrixCursor;
    private int entityCursor;
    private boolean capturing;
    private float x;
    private float y;

    static PipPlacement begin(GuiGraphicsExtractor extractor, Rect2f rect, float scale) {
        GuiRenderState gui = OreGuiRenderState.state(extractor);
        PipPlacement placement = ((Owner) (Object) gui).hiore$placement();
        placement.capture(rect.x() * scale, rect.y() * scale);
        return placement;
    }

    void capture(float left, float top) {
        x = left;
        y = top;
        capturing = true;
    }

    EntityPose nextEntity() {
        if (entityCursor == entities.size()) entities.add(new EntityPose());
        return entities.get(entityCursor++);
    }

    void end() { capturing = false; }

    public void submitted(PictureInPictureRenderState state) {
        if (!capturing || state.x0() != Math.round(x) || state.y0() != Math.round(y)) return;
        float dx = x - state.x0(), dy = y - state.y0();
        if (dx == 0 && dy == 0) return;
        if (matrixCursor == matrices.size()) matrices.add(new Matrix3x2f());
        offsets.put(state, matrices.get(matrixCursor++).translation(dx, dy));
    }

    public Matrix3x2fc pose(PictureInPictureRenderState state, Matrix3x2fc original) {
        if (original != PictureInPictureRenderState.IDENTITY_POSE) return original;
        Matrix3x2f offset = offsets.get(state);
        return offset == null ? original : offset;
    }

    public void reset() {
        offsets.clear();
        matrixCursor = 0;
        entityCursor = 0;
        capturing = false;
    }
}
