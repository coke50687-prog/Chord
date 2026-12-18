package com.chordmod.chord.core;

import com.chordmod.chord.ChordMod;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.items.IItemHandler;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Reflection-only Curios bridge so the mod compiles and runs without a Curios Maven
 * dependency, on both dedicated server and client.
 */
public final class ChordCuriosHelper {
    public static final String CHORD_SLOT_ID = "chord";

    private static volatile boolean probed = false;
    private static volatile boolean available = false;
    private static volatile boolean warnLogged = false;

    private static Method getCuriosInventoryMethod;
    private static Method lazyIsPresentMethod;
    private static Method lazyResolveMethod;
    private static Method getCuriosMapMethod;
    private static Method getStacksMethod;
    private static Class<?> stacksHandlerInterfaceClass;

    private ChordCuriosHelper() {
    }

    /**
     * Returns only the occupied Chord relic slots in strict slot index order (0, 1, ...).
     */
    public static List<ChordRelicType> getOrderedChordChain(LivingEntity entity) {
        IItemHandler stacks = getChordStacks(entity);
        if (stacks == null) {
            return List.of();
        }
        try {
            int slots = stacks.getSlots();
            List<ChordRelicType> result = new ArrayList<>();
            for (int i = 0; i < slots; i++) {
                ItemStack stack = stacks.getStackInSlot(i);
                if (stack != null && !stack.isEmpty() && stack.getItem() instanceof ChordRelicItem relic) {
                    result.add(relic.getRelicType());
                }
            }
            return result;
        } catch (Throwable t) {
            warnOnce("Curios reflection failed while reading Chord chain: " + t, t);
            return List.of();
        }
    }

    /**
     * Returns every raw Chord slot in index order. Empty slots or non-Chord items are
     * represented by null placeholders so the client tooltip can number slots accurately.
     */
    public static List<ChordRelicType> getRawChordSlots(LivingEntity entity) {
        IItemHandler stacks = getChordStacks(entity);
        if (stacks == null) {
            return List.of();
        }
        try {
            int slots = stacks.getSlots();
            List<ChordRelicType> result = new ArrayList<>(slots);
            for (int i = 0; i < slots; i++) {
                ItemStack stack = stacks.getStackInSlot(i);
                if (stack != null && !stack.isEmpty() && stack.getItem() instanceof ChordRelicItem relic) {
                    result.add(relic.getRelicType());
                } else {
                    result.add(null);
                }
            }
            return result;
        } catch (Throwable t) {
            warnOnce("Curios reflection failed while reading Chord slots: " + t, t);
            return List.of();
        }
    }

    /**
     * Sets the current player's personal Chord slot count (clamped to 1..12).
     * Prefers the native silent Curios command so persistence and client sync stay
     * fully under Curios' control, then falls back to reflective ICurioStacksHandler
     * resizing, and finally verifies the resulting slot count.
     */
    public static boolean setChordSlotCount(ServerPlayer player, int targetCount) {
        if (player == null) {
            return false;
        }
        int target = Math.max(1, Math.min(12, targetCount));
        MinecraftServer server = player.getServer();
        if (server != null) {
            try {
                String command = String.format(Locale.ROOT, "curios set chord %s %d",
                        player.getGameProfile().getName(), target);
                int result = server.getCommands().performPrefixedCommand(
                        server.createCommandSourceStack().withSuppressedOutput().withPermission(4), command);
                if (result > 0 && getRawChordSlots(player).size() == target) {
                    return true;
                }
            } catch (Throwable t) {
                ChordMod.LOGGER.warn("[Chord] Curios native set command failed: {}", t.toString());
            }
        }

        try {
            Object handler = getChordStacksHandler(player);
            if (handler != null && tryReflectiveResize(handler, target)) {
                if (getRawChordSlots(player).size() == target) {
                    return true;
                }
            }
        } catch (Throwable t) {
            ChordMod.LOGGER.warn("[Chord] Reflective Curios resize failed: {}", t.toString());
        }

        return getRawChordSlots(player).size() == target;
    }

    private static boolean tryReflectiveResize(Object handler, int target) {
        String[] methodNames = {"setSize", "setSlots", "setSlotCount", "resize"};
        for (String name : methodNames) {
            try {
                Method method = handler.getClass().getMethod(name, int.class);
                method.invoke(handler, target);
                return true;
            } catch (NoSuchMethodException ignored) {
                // Try next candidate on the concrete class or the Curios interface below.
            } catch (Throwable t) {
                ChordMod.LOGGER.warn("[Chord] Curios reflective resize via {} failed: {}", name, t.toString());
            }
        }
        if (stacksHandlerInterfaceClass != null) {
            for (String name : methodNames) {
                try {
                    Method method = stacksHandlerInterfaceClass.getMethod(name, int.class);
                    method.invoke(handler, target);
                    return true;
                } catch (NoSuchMethodException ignored) {
                    // Try next candidate.
                } catch (Throwable t) {
                    ChordMod.LOGGER.warn("[Chord] Curios interface resize via {} failed: {}", name, t.toString());
                }
            }
        }
        return false;
    }

    private static Object getChordStacksHandler(LivingEntity entity) {
        if (entity == null) {
            return null;
        }
        if (!ModList.get().isLoaded("curios")) {
            warnOnce("Curios is not loaded; Chord slot chain stays empty.", null);
            return null;
        }
        if (!ensureProbed()) {
            return null;
        }
        try {
            Object lazy = getCuriosInventoryMethod.invoke(null, entity);
            if (lazy == null) {
                return null;
            }
            if (lazy instanceof LazyOptional<?> lazyOptional) {
                if (!lazyOptional.isPresent()) {
                    return null;
                }
            } else if (lazyIsPresentMethod != null && !Boolean.TRUE.equals(lazyIsPresentMethod.invoke(lazy))) {
                return null;
            }
            Object resolved = lazyResolveMethod.invoke(lazy);
            if (resolved instanceof Optional<?> opt) {
                resolved = opt.orElse(null);
            }
            if (resolved == null) {
                return null;
            }
            Object rawMap = getCuriosMapMethod.invoke(resolved);
            if (!(rawMap instanceof Map<?, ?> map)) {
                return null;
            }
            return map.get(CHORD_SLOT_ID);
        } catch (Throwable t) {
            warnOnce("Curios reflection failed while resolving Chord inventory: " + t, t);
            return null;
        }
    }

    private static IItemHandler getChordStacks(LivingEntity entity) {
        Object stacksHandler = getChordStacksHandler(entity);
        if (stacksHandler == null) {
            return null;
        }
        try {
            Object stacksObj = getStacksMethod.invoke(stacksHandler);
            return stacksObj instanceof IItemHandler handler ? handler : null;
        } catch (Throwable t) {
            warnOnce("Curios reflection failed while reading Chord stacks: " + t, t);
            return null;
        }
    }

    private static boolean ensureProbed() {
        if (probed) {
            return available;
        }
        synchronized (ChordCuriosHelper.class) {
            if (probed) {
                return available;
            }
            try {
                Class<?> apiClass = Class.forName("top.theillusivec4.curios.api.CuriosApi");
                getCuriosInventoryMethod = apiClass.getMethod("getCuriosInventory", LivingEntity.class);
                Class<?> lazyClass = Class.forName("net.minecraftforge.common.util.LazyOptional");
                lazyIsPresentMethod = lazyClass.getMethod("isPresent");
                lazyResolveMethod = lazyClass.getMethod("resolve");
                Class<?> handlerInterface =
                        Class.forName("top.theillusivec4.curios.api.type.capability.ICuriosItemHandler");
                getCuriosMapMethod = handlerInterface.getMethod("getCurios");
                stacksHandlerInterfaceClass =
                        Class.forName("top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler");
                getStacksMethod = stacksHandlerInterfaceClass.getMethod("getStacks");
                available = true;
            } catch (Throwable t) {
                available = false;
                warnOnce("Curios API reflection unavailable for Chord: " + t, t);
            } finally {
                probed = true;
            }
            return available;
        }
    }

    private static void warnOnce(String message, Throwable cause) {
        if (warnLogged) {
            return;
        }
        synchronized (ChordCuriosHelper.class) {
            if (warnLogged) {
                return;
            }
            warnLogged = true;
            if (cause != null) {
                ChordMod.LOGGER.warn("[Chord] {}", message, cause);
            } else {
                ChordMod.LOGGER.warn("[Chord] {}", message);
            }
        }
    }
}
