package sonar.fluxnetworks;

import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;

final class StorageRenderer implements BlockEntityRenderer<DeviceEntity, StorageRenderer.State> {
    static final class State extends BlockEntityRenderState {
        float height;
        int tint;
    }
    public State createRenderState() { return new State(); }
    public void extractRenderState(DeviceEntity d, State state, float delta, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(d, state, delta, camera, overlay);
        state.height = d.fill() / 16f;
        state.tint = d.color | 0xff000000;
    }
    public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
        if (s.height == 0) return;
        float min = 0.13f, max = 0.87f, y = min + (max-min)*s.height;
        int color = s.tint;
        out.submitCustomGeometry(pose, RenderTypes.entityCutout(FluxNetworks.id("textures/block/flux_storage_energy.png")),
                (p,b) -> {
                    side(p,b,color,y,min,min,max,min);
                    side(p,b,color,y,max,min,max,max);
                    side(p,b,color,y,max,max,min,max);
                    side(p,b,color,y,min,max,min,min);
                    vertex(p,b,color,min,y,min,0,0);
                    vertex(p,b,color,min,y,max,0,1);
                    vertex(p,b,color,max,y,max,1,1);
                    vertex(p,b,color,max,y,min,1,0);
                });
    }
    private static void side(PoseStack.Pose p,VertexConsumer b,int c,float y,float x1,float z1,float x2,float z2) {
        vertex(p,b,c,x1,0.13f,z1,0,1);
        vertex(p,b,c,x1,y,z1,0,0);
        vertex(p,b,c,x2,y,z2,1,0);
        vertex(p,b,c,x2,0.13f,z2,1,1);
    }
    private static void vertex(PoseStack.Pose p,VertexConsumer b,int c,float x,float y,float z,float u,float v) {
        b.addVertex(p,x,y,z).setColor(c).setUv(u,v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(15728880).setNormal(p,0,1,0);
    }
}
