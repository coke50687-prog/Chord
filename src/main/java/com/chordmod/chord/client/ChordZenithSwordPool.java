package com.chordmod.chord.client;

import com.chordmod.chord.core.ChordCuriosHelper;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TagsUpdatedEvent;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

final class ChordZenithSwordPool {
    private static final AtomicBoolean dirty = new AtomicBoolean(true);
    private static final List<ResourceLocation> pool = new ArrayList<>();
    private static final Set<ResourceLocation> safe = new HashSet<>();
    private static final Set<ResourceLocation> failed = new HashSet<>();
    private static final List<ResourceLocation> chain = new ArrayList<>();
    private static final List<Integer> colors = new ArrayList<>();
    private static int remaining;
    private static BufferBuilder buffer;

    static void onTags(TagsUpdatedEvent event) {
        if (event.getUpdateCause() == TagsUpdatedEvent.UpdateCause.CLIENT_PACKET_RECEIVED) invalidate();
    }

    static void invalidate() {
        dirty.set(true);
    }

    // Defer until models and tags are both ready on the render thread.
    static void refresh(net.minecraftforge.event.TickEvent.ClientTickEvent event) {
        if (event.phase != net.minecraftforge.event.TickEvent.Phase.END || !dirty.get()) return;
        if (Minecraft.getInstance().level == null) return;
        var mc = Minecraft.getInstance();
        if (dirty.getAndSet(false)) {
            pool.clear();
            safe.clear();
            failed.clear();
            var zenithSwords = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM,
                    new ResourceLocation("chord", "zenith_swords"));
            for (var item : ForgeRegistries.ITEMS) {
                var id = ForgeRegistries.ITEMS.getKey(item);
                if (id == null) continue;
                try {
                    var holder = ForgeRegistries.ITEMS.getHolder(id).orElseThrow();
                    if (!(item instanceof SwordItem) && !holder.is(ItemTags.SWORDS) && !holder.is(zenithSwords)) continue;
                    var stack = new ItemStack(item);
                    if (usable(stack)) {
                        pool.add(id);
                        safe.add(id);
                    }
                } catch (RuntimeException | LinkageError badModel) {
                    failed.add(id);
                }
            }
        }
    }

    static void beginFrame() {
        remaining = 24;
        var mc = Minecraft.getInstance();
        chain.clear();
        colors.clear();
        if (mc.player != null) for (var relic : ChordCuriosHelper.getOrderedChordChain(mc.player)) {
            if (!relic.isBlade()) continue;
            colors.add(relic.primaryColor());
            var id = new ResourceLocation("chord", relic.id());
            if (safe.contains(id)) chain.add(id);
        }
    }

    private static boolean usable(ItemStack stack) {
        var mc = Minecraft.getInstance();
        var renderer = mc.getItemRenderer();
        var model = renderer.getModel(stack, mc.level, null, 0);
        return !stack.isEmpty() && model != mc.getModelManager().getMissingModel()
                && !model.isCustomRenderer() && !renderer.getItemModelShaper().getItemModel(stack).isCustomRenderer();
    }

    static int color(int index, int fallback) {
        return index < colors.size() ? colors.get(index) : fallback;
    }

    private static int mixHash(int x) {
        x ^= (x >>> 16);
        x *= 0x7feb352d;
        x ^= (x >>> 15);
        x *= 0x846ca68b;
        x ^= (x >>> 16);
        return x;
    }

    private static int gcd(int a, int b) {
        while (b != 0) {
            int t = a % b;
            a = b;
            b = t;
        }
        return Math.max(1, a);
    }

    static boolean draw(PoseStack view, Vec3 pos, Vec3 tangent, float size, int index, int salt) {
        if (dirty.get() || remaining <= 0 || pool.isEmpty()) return false;
        int n = pool.size();
        int base = Math.floorMod(mixHash(salt), n);
        int stride = 1;
        if (n > 1) {
            int candidate = Math.floorMod(mixHash(salt ^ 0x9e3779b9), n - 1) + 1;
            while (gcd(candidate, n) != 1) {
                candidate = (candidate % (n - 1)) + 1;
            }
            stride = candidate;
        }
        ResourceLocation id = pool.get(Math.floorMod(base + index * stride, n));
        if (failed.contains(id)) return false;
        remaining--;
        try {
            var stack = new ItemStack(ForgeRegistries.ITEMS.getValue(id));
            if (!usable(stack)) {
                failed.add(id);
                return false;
            }
            // Isolate both pose and partial vertices from the world and the next sword.
            var pose = new PoseStack();
            pose.last().pose().set(view.last().pose());
            pose.last().normal().set(view.last().normal());
            pose.translate(pos.x,pos.y,pos.z);
            pose.mulPose(new Quaternionf().rotationTo(-.707107f,.707107f,0,
                    (float)tangent.x,(float)tangent.y,(float)tangent.z));
            pose.scale(size,size,size);
            if (buffer == null) buffer = new BufferBuilder(65536);
            var batch = MultiBufferSource.immediate(buffer);
            var mc = Minecraft.getInstance();
            mc.getItemRenderer().renderStatic(stack, ItemDisplayContext.FIXED, LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY, pose, batch, mc.level, 0);
            batch.endBatch();
            return true;
        } catch (RuntimeException | LinkageError badModel) {
            failed.add(id);
            buffer = null;
            return false;
        }
    }
}
