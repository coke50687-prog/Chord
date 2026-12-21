package com.chordmod.chord.client;

import com.chordmod.chord.config.ChordConfig;
import com.chordmod.chord.network.S2CChordBeeSwarmPacket;
import com.chordmod.chord.network.S2CChordBeeSwarmPacket.BeeSnapshot;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.BeeModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.animal.Bee;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.joml.Quaternionf;

import static org.lwjgl.opengl.GL14.*;

public final class ChordBeeSwarmRenderer {
    private static final int LIMIT = S2CChordBeeSwarmPacket.MAX_BEES;
    private static final Int2ObjectOpenHashMap<BeeSnapshot> index = new Int2ObjectOpenHashMap<>(LIMIT);
    private static final BeeSnapshot[] prev = new BeeSnapshot[LIMIT], next = new BeeSnapshot[LIMIT];
    private static final RenderType[] types = {
        RenderType.entityCutoutNoCull(new ResourceLocation("textures/entity/bee/bee.png")),
        RenderType.entityCutoutNoCull(new ResourceLocation("textures/entity/bee/bee_angry.png"))
    };
    private static final MultiBufferSource.BufferSource batch = MultiBufferSource.immediate(new BufferBuilder(1048576));
    private static final Quaternionf rotation = new Quaternionf();
    private static final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private static final PoseStack pose = new PoseStack();
    private static Object world;
    private static long received;
    private static int count;
    private static BeeModel<Bee> model;
    private static ModelPart left, right;

    private static void clear() {
        world = null;
        count = 0;
        index.clear();
        java.util.Arrays.fill(prev, null);
        java.util.Arrays.fill(next, null);
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
        model = null;
        left = right = null;
    }

    public static void onBeeSwarm(S2CChordBeeSwarmPacket packet) {
        var level = Minecraft.getInstance().level;
        if (level != world || packet.isEmpty()) clear();
        if (level == null || packet.isEmpty()) return;
        world = level;
        received = level.getGameTime();
        index.clear();
        for (int i=0; i<count; i++) index.put(next[i].id, next[i]);
        count = packet.bees.size();
        for (int i=0; i<count; i++) {
            BeeSnapshot b = packet.bees.get(i);
            next[i] = b;
            prev[i] = index.getOrDefault(b.id, b);
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || count == 0) return;
        var mc = Minecraft.getInstance();
        if (mc.level != world || mc.level == null || mc.level.getGameTime()-received > 12) {
            clear();
            return;
        }
        if (!ChordConfig.clientEnableFx()) return;
        if (model == null) {
            ModelPart root = mc.getEntityModels().bakeLayer(ModelLayers.BEE);
            model = new BeeModel<>(root);
            model.young = false;
            ModelPart bone = root.getChild("bone");
            left = bone.getChild("left_wing");
            right = bone.getChild("right_wing");
        }
        var camera = event.getCamera().getPosition();
        float age = mc.level.getGameTime()-received+event.getPartialTick();
        float q = Mth.clamp(age*.5F,0,1);
        var source = event.getPoseStack().last();
        var shader = RenderSystem.getShader();
        int texture = RenderSystem.getShaderTexture(0);
        int overlay = RenderSystem.getShaderTexture(1), lightMap = RenderSystem.getShaderTexture(2);
        int src = glGetInteger(GL_BLEND_SRC_RGB), dst = glGetInteger(GL_BLEND_DST_RGB);
        int srcA = glGetInteger(GL_BLEND_SRC_ALPHA), dstA = glGetInteger(GL_BLEND_DST_ALPHA);
        boolean cull = glIsEnabled(GL_CULL_FACE), depth = glIsEnabled(GL_DEPTH_TEST);
        boolean blend = glIsEnabled(GL_BLEND), mask = glGetBoolean(GL_DEPTH_WRITEMASK);
        int func = glGetInteger(GL_DEPTH_FUNC);
        try {
            for (int pass=0; pass<2; pass++) {
                var type = types[pass];
                try {
                    for (int i=0; i<count; i++) {
                        BeeSnapshot a = prev[i], b = next[i];
                        if (b.angry != (pass == 1)) continue;
                        double x = Mth.lerp(q,a.x,b.x), y = Mth.lerp(q,a.y,b.y), z = Mth.lerp(q,a.z,b.z);
                        pose.last().pose().set(source.pose());
                        pose.last().normal().set(source.normal());
                        pose.translate(x-camera.x,y-camera.y,z-camera.z);
                        pose.mulPose(rotation.rotationYXZ((180-Mth.rotLerp(q,a.yaw,b.yaw))*Mth.DEG_TO_RAD,
                                -Mth.lerp(q,a.pitch,b.pitch)*Mth.DEG_TO_RAD,0));
                        pose.scale(-.38F,-.38F,.38F);
                        pose.translate(0,-1.1875,0);
                        left.zRot = .86F*Mth.cos((float)((received*2.1)%(Math.PI*2))+age*2.1F+(b.id&255));
                        right.zRot = -left.zRot;
                        int light = LevelRenderer.getLightColor(mc.level,pos.set(x,y,z));
                        model.renderToBuffer(pose,batch.getBuffer(type),light,OverlayTexture.NO_OVERLAY,1,1,1,1);
                    }
                } finally {
                    batch.endBatch(type);
                }
            }
        } finally {
            RenderSystem.setShader(() -> shader);
            RenderSystem.setShaderTexture(0,texture);
            RenderSystem.setShaderTexture(1,overlay);
            RenderSystem.setShaderTexture(2,lightMap);
            RenderSystem.blendFuncSeparate(src,dst,srcA,dstA);
            RenderSystem.depthFunc(func);
            RenderSystem.depthMask(mask);
            if (depth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
            if (cull) RenderSystem.enableCull(); else RenderSystem.disableCull();
            if (blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
        }
    }
}
