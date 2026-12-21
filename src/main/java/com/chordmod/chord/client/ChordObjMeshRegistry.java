package com.chordmod.chord.client;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;

final class ChordObjMeshRegistry {
    static final ResourceLocation MASK = new ResourceLocation("chord","textures/fx/dread_visage.png");
    record Assets(ChordObjMesh blade, ChordObjMesh crater, boolean mask,
                  ChordObjMesh pumpkin, ChordObjMesh star, ChordObjMesh bauble,
                  ChordObjMesh yoyo, ChordObjMesh chakram, ChordObjMesh flailHead,
                  ChordObjMesh hourglass, ChordObjMesh crimsonBlossom) {}
    private static volatile Assets cache;

    static void register(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) ChordObjMeshRegistry::reload);
    }

    static synchronized Assets get() {
        if (cache == null) reload(Minecraft.getInstance().getResourceManager());
        return cache;
    }

    private static synchronized void reload(ResourceManager manager) {
        var blade = mesh(manager,"breaker_blade");
        var crater = mesh(manager,"magma_crater");
        if (crater != null && (crater.faces().stream().noneMatch(f -> f.group().equals("rock"))
                || crater.faces().stream().noneMatch(f -> f.group().equals("lava")))) crater = null;
        boolean mask = false;
        try (var input = manager.open(MASK); var image = NativeImage.read(input)) {
            mask = image.getWidth() == image.getHeight() && image.format().hasAlpha();
        } catch (Exception ignored) {
            // Keep the procedural face until the next resource reload.
        }
        cache = new Assets(blade,crater,mask,
                mesh(manager,"horseman_pumpkin","shell","stem","glow"),
                mesh(manager,"festive_star"),
                mesh(manager,"festive_bauble","ball","cap"),
                mesh(manager,"yoyo","disc","hub","rim"),
                mesh(manager,"chakram","blade","facet","core"),
                mesh(manager,"flail_head","shell","core","crown","socket"),
                mesh(manager,"hourglass","frame","glass","sand"),
                mesh(manager,"crimson_blossom","petals","core"));
        ChordZenithSwordPool.invalidate();
    }

    private static ChordObjMesh mesh(ResourceManager manager, String name, String... groups) {
        var id = new ResourceLocation("chord","fx_meshes/"+name+".obj");
        try (var reader = manager.openAsReader(id)) {
            var parsed = ChordObjMesh.parse(reader);
            for (String group : groups)
                if (parsed.faces().stream().noneMatch(face -> group.equals(face.group()))) return null;
            return parsed;
        } catch (Exception ignored) {
            // Returns null so the renderer falls back to its procedural primitive.
            return null;
        }
    }
}
