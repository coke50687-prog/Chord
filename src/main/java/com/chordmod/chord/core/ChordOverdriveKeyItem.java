package com.chordmod.chord.core;

import com.chordmod.chord.config.ChordConfig;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.Level;

/**
 * One-time unlock item for the global Overdrive ("满弦") system.
 */
public class ChordOverdriveKeyItem extends Item {
    public ChordOverdriveKeyItem() {
        super(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer serverPlayer) {
            boolean newlyUnlocked = ChordOverdriveManager.unlock(serverPlayer, false);
            if (newlyUnlocked) {
                if (serverPlayer.level() instanceof ServerLevel serverLevel) {
                    float volume = (float) ChordConfig.soundVolumeMultiplier();
                    if (volume > 0.0F) {
                        serverLevel.playSound(null, serverPlayer.getX(), serverPlayer.getY(), serverPlayer.getZ(),
                                SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, volume, 1.5F);
                        serverLevel.playSound(null, serverPlayer.getX(), serverPlayer.getY(), serverPlayer.getZ(),
                                SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, volume, 1.35F);
                    }
                }
                if (!serverPlayer.getAbilities().instabuild) {
                    stack.shrink(1);
                }
            }
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }
}
