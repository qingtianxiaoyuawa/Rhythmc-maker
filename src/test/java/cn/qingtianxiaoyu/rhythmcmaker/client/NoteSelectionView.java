package cn.qingtianxiaoyu.rhythmcmaker.client;

import net.minecraft.client.render.entity.state.DisplayEntityRenderState;
import net.minecraft.entity.decoration.DisplayEntity;
import net.minecraft.entity.decoration.Brightness;
import net.minecraft.util.math.AffineTransformation;

/** Historical render-state fixture used only by the workspace regression suite. */
final class NoteSelectionView {
    static void applyAuthoringPose(DisplayEntityRenderState state,double x,double y,double z,AffineTransformation shape,boolean selected){
        var base=state.displayRenderState;if(base==null)return;state.x=x;state.y=y;state.z=z;state.outlineColor=selected?0xFFFFFFFF:0;
        // Static note blocks occlude the light at their own center. Keep authoring illumination local
        // to the extracted state; never change a synchronized display or the world's lighting.
        state.light=Brightness.FULL.pack();
        state.displayRenderState=new DisplayEntity.RenderState(DisplayEntity.AbstractInterpolator.constant(shape),base.billboardConstraints(),Brightness.FULL.pack(),base.shadowRadius(),base.shadowStrength(),base.glowColorOverride());
    }
}
