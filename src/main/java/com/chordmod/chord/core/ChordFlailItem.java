package com.chordmod.chord.core;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.Level;

/**
 * v0.10.0 Star Chain Flail main-hand-only mechanics item.
 * Not a Curios relic: right-click in the main hand casts or recalls the single flail head.
 */
public class ChordFlailItem extends Item {
    public ChordFlailItem() {
        super(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (hand != InteractionHand.MAIN_HAND) {
            // Off-hand activation is always rejected.
            return InteractionResultHolder.fail(stack);
        }
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResultHolder.success(stack);
        }
        if (serverPlayer.getMainHandItem() != stack
                || !(stack.getItem() instanceof ChordFlailItem)) {
            return InteractionResultHolder.fail(stack);
        }
        boolean toggled = ChordFlailManager.toggle(serverPlayer, stack);
        return toggled ? InteractionResultHolder.success(stack)
                : InteractionResultHolder.fail(stack);
    }
}
