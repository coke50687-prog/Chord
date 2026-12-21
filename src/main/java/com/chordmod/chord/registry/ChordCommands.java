package com.chordmod.chord.registry;

import com.chordmod.chord.core.ChordCuriosHelper;
import com.chordmod.chord.core.ChordDomain;
import com.chordmod.chord.core.ChordOverdriveManager;
import com.chordmod.chord.core.ChordPipelineEngine;
import com.chordmod.chord.core.ChordRelicType;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.List;
import java.util.Locale;

public final class ChordCommands {
    private ChordCommands() {
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();
        dispatcher.register(Commands.literal("chord")
                .then(Commands.literal("give")
                        .executes(ctx -> give(ctx.getSource()))
                        .then(Commands.argument("domain", StringArgumentType.word())
                                .executes(ctx -> giveDomain(ctx.getSource(),
                                        StringArgumentType.getString(ctx, "domain")))))
                .then(Commands.literal("slots")
                        .then(Commands.argument("count", IntegerArgumentType.integer(1, 12))
                                .executes(ctx -> setSlots(ctx.getSource(), ctx.getArgument("count", Integer.class)))))
                .then(Commands.literal("unlock").executes(ctx -> unlock(ctx.getSource())))
                .then(Commands.literal("chain").executes(ctx -> chain(ctx.getSource())))
                .then(Commands.literal("test").executes(ctx -> test(ctx.getSource()))));
    }

    private static int give(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendFailure(Component.literal("[Chord] 该指令只能由玩家执行。"));
            return 0;
        }
        for (ChordRelicType type : ChordRelicType.values()) {
            Item item = ChordItems.relicItem(type);
            if (item != null) {
                player.getInventory().add(new ItemStack(item));
            }
        }
        player.getInventory().add(new ItemStack(ChordItems.OVERDRIVE_KEY.get()));
        player.getInventory().add(new ItemStack(ChordItems.STAR_CHAIN_FLAIL.get()));
        int relicCount = ChordRelicType.values().length;
        source.sendSuccess(() -> Component.literal(
                "[Chord] 已发放全套 " + relicCount + " 件弦饰品、1 把满弦音钥与 1 把共鸣星链锤。"), false);
        return 1;
    }

    private static int giveDomain(CommandSourceStack source, String domainArg) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendFailure(Component.literal("[Chord] 该指令只能由玩家执行。"));
            return 0;
        }
        if (domainArg != null && (domainArg.trim().equalsIgnoreCase("blade")
                || domainArg.trim().equalsIgnoreCase("blades")
                || domainArg.trim().equals("刃"))) {
            int given = 0;
            for (ChordRelicType type : ChordRelicType.values()) {
                if (!type.isBlade() && type != ChordRelicType.SEVERED_COURT) {
                    continue;
                }
                Item item = ChordItems.relicItem(type);
                if (item != null) {
                    player.getInventory().add(new ItemStack(item));
                    given++;
                }
            }
            int count = given;
            source.sendSuccess(() -> Component.literal(
                    "[Chord] 已发放全部刃类饰品与断律庭，共 " + count + " 件。"), false);
            return 1;
        }
        if (domainArg != null && (domainArg.trim().equalsIgnoreCase("animal")
                || domainArg.trim().equalsIgnoreCase("animals")
                || domainArg.trim().equals("兽")
                || domainArg.trim().equals("兽潮"))) {
            int given = 0;
            for (ChordRelicType type : ChordRelicType.values()) {
                if (!type.isAnimal()) {
                    continue;
                }
                Item item = ChordItems.relicItem(type);
                if (item != null) {
                    player.getInventory().add(new ItemStack(item));
                    given++;
                }
            }
            int count = given;
            source.sendSuccess(() -> Component.literal(
                    "[Chord] 已发放全部兽潮动物类饰品，共 " + count + " 件。"), false);
            return 1;
        }
        if (domainArg != null && (domainArg.trim().equalsIgnoreCase("desert")
                || domainArg.trim().equalsIgnoreCase("deserts")
                || domainArg.trim().equals("沙")
                || domainArg.trim().equals("大漠")
                || domainArg.trim().equals("沙暴"))) {
            int given = 0;
            for (ChordRelicType type : ChordRelicType.values()) {
                if (!type.isDesert()) {
                    continue;
                }
                Item item = ChordItems.relicItem(type);
                if (item != null) {
                    player.getInventory().add(new ItemStack(item));
                    given++;
                }
            }
            int count = given;
            source.sendSuccess(() -> Component.literal(
                    "[Chord] 已发放全部大漠沙暴类饰品，共 " + count + " 件。"), false);
            return 1;
        }
        if (domainArg != null && (domainArg.trim().equalsIgnoreCase("tiered")
                || domainArg.trim().equalsIgnoreCase("tier")
                || domainArg.trim().equalsIgnoreCase("tiered_blades")
                || domainArg.trim().equals("阶梯")
                || domainArg.trim().equals("阶梯刃"))) {
            int given = 0;
            for (ChordRelicType type : List.of(ChordRelicType.BREAKER_CLEAVE,
                    ChordRelicType.EXCALIBUR_ARC, ChordRelicType.TRUE_UMBRAL_DISC)) {
                Item item = ChordItems.relicItem(type);
                if (item != null) {
                    player.getInventory().add(new ItemStack(item));
                    given++;
                }
            }
            int count = given;
            source.sendSuccess(() -> Component.literal(
                    "[Chord] 已发放全部阶梯刃类饰品，共 " + count + " 件。"), false);
            return 1;
        }
        if (domainArg != null && (domainArg.trim().equalsIgnoreCase("zenith")
                || domainArg.trim().equalsIgnoreCase("v090")
                || domainArg.trim().equals("终章"))) {
            int given = 0;
            for (ChordRelicType type : List.of(ChordRelicType.TRUE_EXCALIBUR_ARC,
                    ChordRelicType.TERRA_BLADE, ChordRelicType.HORSEMAN_BLADE,
                    ChordRelicType.FESTIVE_BLADE, ChordRelicType.STAR_WRATH,
                    ChordRelicType.MEOW_PRISM, ChordRelicType.ZENITH_CHORUS)) {
                Item item = ChordItems.relicItem(type);
                if (item != null) {
                    player.getInventory().add(new ItemStack(item));
                    given++;
                }
            }
            int count = given;
            source.sendSuccess(() -> Component.literal(
                    "[Chord] 已发放全部终章终极剑系饰品，共 " + count + " 件。"), false);
            return 1;
        }
        ChordDomain domain = resolveDomain(domainArg);
        if (domain == null) {
            source.sendFailure(Component.literal(
                    "[Chord] 未知弦系： " + domainArg
                            + "（可用：celestial|botanic|life|elemental|mecha|xia|radiant|abyssal|animal|blade|desert|tiered|zenith|v090|终章）"));
            return 0;
        }
        int given = 0;
        for (ChordRelicType type : ChordRelicType.values()) {
            if (type.domain() != domain) {
                continue;
            }
            Item item = ChordItems.relicItem(type);
            if (item != null) {
                player.getInventory().add(new ItemStack(item));
                given++;
            }
        }
        int count = given;
        source.sendSuccess(() -> Component.literal(
                "[Chord] 已发放 " + domain.id() + " 弦系全部 " + count + " 件弦饰品。"), false);
        return 1;
    }

    private static ChordDomain resolveDomain(String raw) {
        if (raw == null) {
            return null;
        }
        String key = raw.trim().toLowerCase(Locale.ROOT);
        if ("life".equals(key)) {
            return ChordDomain.BOTANIC;
        }
        return ChordDomain.byId(key);
    }

    private static int setSlots(CommandSourceStack source, int count) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendFailure(Component.literal("[Chord] 该指令只能由玩家执行。"));
            return 0;
        }
        int target = Math.max(1, Math.min(12, count));
        boolean success = ChordCuriosHelper.setChordSlotCount(player, target);
        if (!success) {
            source.sendFailure(Component.literal(
                    "[Chord] 设置弦槽数量失败：Curios 未就绪或无法将弦槽调整为 " + target + " 格。"));
            return 0;
        }
        source.sendSuccess(() -> Component.literal(
                "[Chord] 已将你的专属弦槽数量设置为 " + target + " 格（1~12）。"), false);
        return 1;
    }

    private static int unlock(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendFailure(Component.literal("[Chord] 该指令只能由玩家执行。"));
            return 0;
        }
        ChordOverdriveManager.unlock(player);
        return 1;
    }

    private static int chain(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendFailure(Component.literal("[Chord] 该指令只能由玩家执行。"));
            return 0;
        }
        List<ChordRelicType> raw = ChordCuriosHelper.getRawChordSlots(player);
        if (raw.isEmpty()) {
            source.sendSuccess(() -> Component.literal("[Chord] 当前未检测到弦槽 (chord)。"), false);
            return 0;
        }
        StringBuilder builder = new StringBuilder("[Chord] 当前弦槽顺序：");
        for (int i = 0; i < raw.size(); i++) {
            if (i > 0) {
                builder.append(" -> ");
            }
            ChordRelicType type = raw.get(i);
            if (type == null) {
                builder.append("[").append(i + 1).append("] 空");
            } else {
                builder.append("[").append(i + 1).append("] ")
                        .append(type.id()).append("(").append(type.domain().id()).append(")");
            }
        }
        String message = builder.toString();
        source.sendSuccess(() -> Component.literal(message), false);
        return 1;
    }

    private static int test(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendFailure(Component.literal("[Chord] 该指令只能由玩家执行。"));
            return 0;
        }
        Vec3 center = player.getEyePosition().add(player.getLookAngle().scale(5.0D));
        boolean started = ChordPipelineEngine.triggerAt(player, center, null, 8.0F);
        if (!started) {
            source.sendSuccess(() -> Component.literal("[Chord] 未触发演示：弦槽为空或仍在冷却中。"), false);
            return 0;
        }
        source.sendSuccess(() -> Component.literal("[Chord] 已在视线前方 5 格触发完整弦链演示。"), false);
        return 1;
    }
}
