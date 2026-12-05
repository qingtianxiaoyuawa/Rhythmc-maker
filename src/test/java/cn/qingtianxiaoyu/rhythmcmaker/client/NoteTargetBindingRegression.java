package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.common.note.NoteGeometry;
import cn.qingtianxiaoyu.rhythmcmaker.common.note.NoteTransformField;
import net.minecraft.util.math.Vec3d;
import org.joml.Vector3f;

import java.util.List;

public final class NoteTargetBindingRegression {
    public static void main(String[] args) {
        require("tag-note".equals(NoteTargetResolver.resolveNoteId(List.of("rhythmc_note:chart:tag-note"), null, "chart")),
                "display entity command tag binding is missing");
        require("name-note".equals(NoteTargetResolver.resolveNoteId(List.of(), "rhythmc_note_ref:chart:name-note", "chart")),
                "display entity custom-name binding is missing");
        require(NoteTargetResolver.resolveNoteId(List.of("other"), null, "chart") == null,
                "unrelated entity was accepted as a note");
        verifyFullModelInteractionBounds();
        verifyScaleMinimum();
        verifyDragAnimation();
        System.out.println("NoteTargetBindingRegression passed");
    }

    private static void verifyFullModelInteractionBounds() {
        var note = new ChartManifest.Note();
        note.scaleX = 3.0;
        note.scaleY = 0.1;
        note.scaleZ = 0.2;
        note.rotationY = 45.0;
        Vec3d anchor = new Vec3d(10, 65, 0);
        var model = NoteGeometry.editorTransform(note).getMatrix();
        Vector3f offset = model.transformPosition(new Vector3f(0.95f, 0.5f, 0.5f));
        Vec3d nearEdge = anchor.add(offset.x, offset.y, offset.z);
        require(Math.abs(NoteTargetResolver.modelHitDistance(anchor, model, nearEdge.add(0, 2, 0), nearEdge.add(0, -1, 0)) - 1.95) < 1e-5,
                "right click must hit the visible edge of a rotated and scaled note");
        Vec3d emptyCorner = anchor.add(0.9, 0, 0.9);
        require(!Double.isFinite(NoteTargetResolver.modelHitDistance(anchor, model, emptyCorner.add(0, 2, 0), emptyCorner.add(0, -1, 0))),
                "empty corner of the world-aligned bounds must not hit the note");
        require(!Double.isFinite(NoteTargetResolver.modelHitDistance(anchor, model, nearEdge.add(0, 2, 0), nearEdge.add(0, 0.2, 0))),
                "a ray ending before the note must not select it");
        require(NoteTargetResolver.modelHitDistance(anchor, model, anchor, anchor.add(0, 2, 0)) == 0,
                "a ray originating inside the model must hit immediately");
    }

    private static void verifyScaleMinimum() {
        for (var axis : List.of(NoteTransformField.SCALE_X, NoteTransformField.SCALE_Y, NoteTransformField.SCALE_Z)) {
            var note = new ChartManifest.Note();
            axis.set(note, NoteGeometry.stepped(0.1, axis.minimum(), axis.maximum(), axis.step()));
            require(Math.abs(axis.get(note) - 0.1) < 1.0e-6, "each note scale axis must accept 0.1");
        }
    }

    private static void verifyDragAnimation() {
        var initial = new NoteEditAnimation.Pose(0, 66, -3, 1, 1, 1, 0, 0, 0);
        var target = new NoteEditAnimation.Pose(2, 67, -3, 0.1, 2, 1, 0, 45, 0);
        var drag = new NoteEditAnimation(initial);
        drag.retarget(target, 1L);
        require(drag.at(1L).equals(initial), "drag must start at the previous pose");
        var firstFrame = drag.at(16_666_668L);
        var secondFrame = drag.at(33_333_335L);
        require(firstFrame.x() > 0 && firstFrame.x() < secondFrame.x() && secondFrame.x() < 2,
                "consecutive 60 Hz frames must move the note without waiting for a server tick");
        require(firstFrame.x() > 2 * (16.666667 / 75) && firstFrame.sx() < 1 && firstFrame.sx() > 0.1,
                "position and scale must ease without overshoot");
        drag.retarget(initial, 33_333_335L);
        require(drag.at(33_333_335L).equals(secondFrame), "reversing the slider must not jump");
        require(drag.settled(108_333_335L) && drag.at(108_333_335L).equals(initial),
                "release must settle on the exact target pose");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
