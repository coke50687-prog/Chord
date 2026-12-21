package com.chordmod.chord.client;

import com.chordmod.chord.core.ChordRevenantEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ZombieRenderer;
import net.minecraft.world.entity.monster.Zombie;

public final class ChordRevenantRenderer extends ZombieRenderer {
    public ChordRevenantRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    protected void scale(Zombie entity, PoseStack pose, float partialTick) {
        if (entity instanceof ChordRevenantEntity servant) {
            float size = servant.getRevenantScale();
            pose.scale(size, size, size);
        }
    }
}
