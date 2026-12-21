package com.chordmod.chord.registry;

import com.chordmod.chord.ChordMod;
import com.chordmod.chord.core.ChordRevenantEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * v0.7.0 entity type registration. The registered name is {@code chord:revenant}
 * ({@link #REVENANT}), consumed by the client renderer owner.
 */
public final class ChordEntities {
    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, ChordMod.MOD_ID);

    public static final RegistryObject<EntityType<ChordRevenantEntity>> REVENANT =
            ENTITY_TYPES.register("revenant", () -> EntityType.Builder
                    .<ChordRevenantEntity>of(ChordRevenantEntity::new, MobCategory.MONSTER)
                    .sized(0.6F, 1.95F)
                    .clientTrackingRange(8)
                    .build(new ResourceLocation(ChordMod.MOD_ID, "revenant").toString()));

    private ChordEntities() {
    }

    public static void register(IEventBus modBus) {
        ENTITY_TYPES.register(modBus);
        modBus.addListener(ChordEntities::onEntityAttributeCreation);
    }

    public static void onEntityAttributeCreation(EntityAttributeCreationEvent event) {
        event.put(REVENANT.get(), Zombie.createAttributes().build());
    }
}
