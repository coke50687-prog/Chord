package com.chordmod.chord;

import com.chordmod.chord.config.ChordConfig;
import com.chordmod.chord.core.ChordRelicType;
import com.chordmod.chord.core.ChordV090BladeManager;
import com.chordmod.chord.core.ChordPipelineEngine;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;

import java.io.BufferedReader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Headless JUnit4 acceptance suite for v1.0.0 release polish:
 * 64-relic pruning, config/enum tuning, ribbon/star-wrath/crimson-brand/myriad backend
 * refinements and the two new watertight Sculta OBJ meshes.
 */
public class ChordV100BackendTest {

    @Test
    public void sixtyFourRelicsAndSkyFractureRemovalMatchV100() throws Exception {
        assertEquals(64, ChordRelicType.values().length);
        assertNull(ChordRelicType.byId("sky_fracture"));
        assertTrue(Files.readString(Path.of("gradle.properties"), StandardCharsets.UTF_8)
                .contains("mod_version=1.0.0"));

        String items = readJava("registry/ChordItems.java");
        String engine = readJava("core/ChordPipelineEngine.java");
        String config = readJava("config/ChordConfig.java");
        String loot = readJava("core/ChordLootHandler.java");
        assertFalse(items.contains("SKY_FRACTURE"));
        assertFalse(items.contains("sky_fracture"));
        assertFalse(engine.contains("SKY_FRACTURE"));
        assertFalse(engine.contains("skyFracture"));
        assertFalse(config.contains("skyFracture"));
        assertFalse(loot.contains("sky_fracture"));
        assertFalse(loot.contains("SKY_FRACTURE"));

        for (String rel : List.of(
                "data/chord/recipes/sky_fracture.json",
                "assets/chord/models/item/sky_fracture.json",
                "assets/chord/textures/item/sky_fracture.png")) {
            assertFalse("Removed resource still exists: " + rel,
                    Files.exists(Path.of("src/main/resources", rel)));
        }
        for (String rel : List.of(
                "data/curios/tags/items/chord.json",
                "data/chord/tags/items/relics.json",
                "data/chord/tags/items/blade.json",
                "data/chord/tags/items/domain/radiant.json",
                "assets/chord/lang/zh_cn.json",
                "assets/chord/lang/en_us.json")) {
            String content = readResource(rel);
            assertFalse("sky_fracture still referenced in " + rel,
                    content.contains("sky_fracture"));
        }

        String curiosTag = readResource("data/curios/tags/items/chord.json");
        String relicsTag = readResource("data/chord/tags/items/relics.json");
        for (ChordRelicType relic : ChordRelicType.values()) {
            String entry = "\"chord:" + relic.id() + "\"";
            assertTrue("Missing Curios tag entry " + relic.id(), curiosTag.contains(entry));
            assertTrue("Missing relics tag entry " + relic.id(), relicsTag.contains(entry));
        }
    }

    @Test
    public void lunarChakramDisablesAirSwingWhileYoyoGloveKeepsIt() {
        assertFalse(ChordRelicType.LUNAR_CHAKRAM.isAirSwingStarter());
        assertFalse(ChordRelicType.LUNAR_CHAKRAM.hasTag("air_swing_starter"));
        assertTrue(ChordRelicType.YOYO_GLOVE.isAirSwingStarter());
        assertTrue(ChordRelicType.YOYO_GLOVE.hasTag("air_swing_starter"));
    }

    @Test
    public void sandmawJawsLeavesBladeFamilyButKeepsDesertAndAnimal() throws Exception {
        ChordRelicType jaws = ChordRelicType.SANDMAW_JAWS;
        assertEquals("sandmaw_jaws", jaws.id());
        assertFalse(jaws.isBlade());
        assertFalse(jaws.hasTag("blade"));
        assertTrue(jaws.isAirSwingStarter());
        assertTrue(jaws.isDesert());
        assertTrue(jaws.isAnimal());

        String bladeTag = readResource("data/chord/tags/items/blade.json");
        assertFalse(bladeTag.contains("chord:sandmaw_jaws"));
        String desertTag = readResource("data/chord/tags/items/desert.json");
        assertTrue(desertTag.contains("chord:sandmaw_jaws"));
        String animalTag = readResource("data/chord/tags/items/animal.json");
        assertTrue(animalTag.contains("chord:sandmaw_jaws"));

        int bladeCount = 0;
        for (ChordRelicType type : ChordRelicType.values()) {
            if (type.isBlade()) {
                bladeCount++;
            }
        }
        assertEquals(23, bladeCount);
    }

    @Test
    public void trueUmbralRadiiMatchV100ConfigDefaults() throws Exception {
        assertEquals(4.8D, ChordConfig.trueUmbralRingRadius(), 1.0E-6D);
        assertEquals(1.65D, ChordConfig.trueUmbralDiscRadius(), 1.0E-6D);
        String config = readJava("config/ChordConfig.java");
        assertTrue(config.contains(".defineInRange(\"trueUmbralRingRadius\", 4.8D"));
        assertTrue(config.contains(".defineInRange(\"trueUmbralDiscRadius\", 1.65D"));
    }

    @Test
    public void prismRibbonBackSlotBugFixRaidStartAndSmoothPassThrough() throws Exception {
        String engine = readJava("core/ChordPipelineEngine.java");
        String companion = readJava("core/ChordCompanionManager.java");
        assertTrue(engine.contains("if (ctx.chainOffset + ctx.depth == 0)"));
        assertTrue(engine.contains("anchor.distanceTo(hitPos) >= 2.8D"));
        assertTrue(engine.contains("dir.normalize().scale(3.5D)"));
        assertTrue(engine.contains("performRibbonRaidFx(ctx.player, raidStart, hitPos"));
        assertTrue(companion.contains("glideDir.scale(2.4D)"));
        assertTrue(companion.contains("RIBBON_PASS_RECOVERY_TICKS"));
        assertFalse(companion.contains("passDir.scale(0.74D).add(0.0D, 0.18D, 0.0D)"));
        assertFalse(companion.contains("rig.recoveryTicks > 8"));
    }

    @Test
    public void starWrathImpactsRandomizedInAnnulusWithMinimumSeparation() {
        Vec3 center = new Vec3(10.0D, 64.0D, -5.0D);
        Set<Long> distinctSamples = new HashSet<>();
        for (long seed = 1L; seed <= 120L; seed++) {
            List<Vec3> impacts = ChordV090BladeManager.planStarWrathImpacts(center, 3,
                    RandomSource.create(seed));
            assertEquals(3, impacts.size());
            for (Vec3 impact : impacts) {
                assertEquals(center.y, impact.y, 1.0E-6D);
                double dx = impact.x - center.x;
                double dz = impact.z - center.z;
                double radius = Math.hypot(dx, dz);
                assertTrue("Out of 1.6..2.4 annulus: " + radius,
                        radius >= 1.6D - 1.0E-6D && radius <= 2.4D + 1.0E-6D);
            }
            for (int i = 0; i < impacts.size(); i++) {
                for (int j = i + 1; j < impacts.size(); j++) {
                    assertTrue("Meteor impacts overlap: " + impacts.get(i).distanceTo(impacts.get(j)),
                            impacts.get(i).distanceTo(impacts.get(j)) >= 1.2D - 1.0E-6D);
                }
            }
            distinctSamples.add(Math.round(impacts.get(0).x * 1000.0D) * 1000003L
                    + Math.round(impacts.get(0).z * 1000.0D));
        }
        assertTrue("Star Wrath impacts should vary per attack", distinctSamples.size() > 20);
    }

    @Test
    public void crimsonBrandMarksAnchorToVictimCenterAndEncodeTargetId() throws Exception {
        int seed = ChordPipelineEngine.crimsonBrandFxSeed(0x123456, 3);
        assertEquals(3, seed >>> 24);
        assertEquals(0x123456, seed & 0xFFFFFF);
        int burst = ChordPipelineEngine.crimsonBrandFxSeed(0xABCDEF, 5);
        assertEquals(5, burst >>> 24);
        assertEquals(0xABCDEF, burst & 0xFFFFFF);

        String engine = readJava("core/ChordPipelineEngine.java");
        assertTrue(engine.contains("Vec3 markCenter = victim.getBoundingBox().getCenter();"));
        assertTrue(engine.contains("crimsonBrandFxSeed(victim.getId(), stacks)"));
        assertTrue(engine.contains("crimsonBrandFxSeed(target.getId(), burstStacks)"));
        assertTrue(engine.contains("sendNodeFx(ctx, S2CChordFxPacket.FX_CRIMSON_BRAND_BURST, center, center"));
        assertTrue(engine.contains("sendNodeFx(ctx, S2CChordFxPacket.FX_CRIMSON_BRAND_SLASH, markCenter"));
        assertTrue(engine.contains("effScale, 14, 0);"));
    }

    @Test
    public void myriadSwordsIndependentStaggerRandomCoordinatesAndTilt() throws Exception {
        Vec3 ground = new Vec3(0.0D, 64.0D, 0.0D);
        Vec3 arrayPos = ground.add(0.0D, 5.5D, 0.0D);
        double radius = 2.45D;
        Set<Long> distinctLandings = new HashSet<>();
        for (long seed = 1L; seed <= 24L; seed++) {
            List<ChordPipelineEngine.MyriadSwordDrop> drops =
                    ChordPipelineEngine.planMyriadSwordDrops(ground, arrayPos, radius, 15,
                            RandomSource.create(seed));
            assertEquals(ChordPipelineEngine.MYRIAD_SWORD_COUNT, drops.size());
            int previousDelay = -1;
            for (int i = 0; i < drops.size(); i++) {
                ChordPipelineEngine.MyriadSwordDrop drop = drops.get(i);
                assertEquals(i, drop.index());
                assertTrue("Each sword needs its own staggered tick",
                        drop.delayTicks() > previousDelay);
                previousDelay = drop.delayTicks();
                assertTrue((drop.seed() & 0x80000000) != 0);
                assertEquals(i, (drop.seed() >>> 16) & 0xFF);
                double landRadius = Math.hypot(drop.landing().x - ground.x,
                        drop.landing().z - ground.z);
                assertTrue("Landing point outside array disc: " + landRadius,
                        landRadius <= radius + 1.0E-6D);
                assertTrue("Overhead spawn point outside array disc",
                        Math.hypot(drop.overhead().x - ground.x,
                                drop.overhead().z - ground.z) <= radius + 0.051D);
                double vertical = drop.overhead().y - drop.landing().y;
                double horizontal = Math.hypot(drop.landing().x - drop.overhead().x,
                        drop.landing().z - drop.overhead().z);
                assertTrue("Overhead spawn must stay above the ground", vertical > 1.0D);
                double tilt = Math.toDegrees(Math.atan2(horizontal, vertical));
                assertTrue("Tilt out of 6..12 degrees: " + tilt, tilt >= 5.9D && tilt <= 12.2D);
                distinctLandings.add(Math.round(drop.landing().x * 1000.0D) * 1000003L
                        + Math.round(drop.landing().z * 1000.0D));
            }
        }
        assertTrue("Sword drops must be randomized across casts", distinctLandings.size() > 60);

        String engine = readJava("core/ChordPipelineEngine.java");
        assertTrue(engine.contains("MYRIAD_SWORD_COUNT = 15"));
        assertTrue(engine.contains("planMyriadSwordDrops("));
        assertTrue(engine.contains("schedule(ctx, drop.delayTicks()"));
        assertTrue(engine.contains("MYRIAD_SINGLE_SWORD_FLAG"));
    }

    @Test
    public void scultaHourglassAndCrimsonBlossomWatertightParsedAndRegistered() throws Exception {
        ObjStats hourglass = inspectObj("hourglass.obj", List.of("frame", "glass", "sand"),
                110, 140);
        ObjStats blossom = inspectObj("crimson_blossom.obj", List.of("petals", "core"),
                96, 120);
        assertEquals(3, hourglass.groups.size());
        assertEquals(2, blossom.groups.size());

        String registry = readJava("client/ChordObjMeshRegistry.java");
        assertTrue(registry.contains("mesh(manager,\"hourglass\",\"frame\",\"glass\",\"sand\")"));
        assertTrue(registry.contains(
                "mesh(manager,\"crimson_blossom\",\"petals\",\"core\")"));
        assertTrue(registry.contains("ChordObjMesh hourglass, ChordObjMesh crimsonBlossom"));

        Class<?> meshClass = Class.forName("com.chordmod.chord.client.ChordObjMesh");
        Method parse = meshClass.getDeclaredMethod("parse", BufferedReader.class);
        parse.setAccessible(true);
        for (String name : List.of("hourglass.obj", "crimson_blossom.obj")) {
            Path path = Path.of("src/main/resources/assets/chord/fx_meshes", name);
            try (BufferedReader reader = Files.newBufferedReader(path,
                    StandardCharsets.UTF_8)) {
                assertNotNull("ChordObjMesh rejected " + name, parse.invoke(null, reader));
            }
        }
    }

    @Test
    public void editedTextAssetsHaveNoUtf8Bom() throws Exception {
        for (String rel : List.of(
                "assets/chord/lang/zh_cn.json",
                "assets/chord/lang/en_us.json",
                "data/curios/tags/items/chord.json",
                "data/chord/tags/items/relics.json",
                "data/chord/tags/items/blade.json")) {
            byte[] bytes = Files.readAllBytes(Path.of("src/main/resources", rel));
            assertFalse("UTF-8 BOM found in " + rel,
                    bytes.length >= 3 && (bytes[0] & 0xFF) == 0xEF
                            && (bytes[1] & 0xFF) == 0xBB && (bytes[2] & 0xFF) == 0xBF);
        }
        for (String rel : List.of("fx_meshes/hourglass.obj", "fx_meshes/crimson_blossom.obj")) {
            byte[] bytes = Files.readAllBytes(Path.of("src/main/resources/assets/chord", rel));
            assertFalse("UTF-8 BOM found in " + rel,
                    bytes.length >= 3 && (bytes[0] & 0xFF) == 0xEF
                            && (bytes[1] & 0xFF) == 0xBB && (bytes[2] & 0xFF) == 0xBF);
        }
    }

    private static final class ObjStats {
        final Set<String> groups = new HashSet<>();
        final Map<String, Double> groupVolume = new HashMap<>();
        int triangles;
        int vertices;
    }

    private static ObjStats inspectObj(String name, List<String> requiredGroups,
                                       int minTris, int maxTris) throws Exception {
        Path path = Path.of("src/main/resources/assets/chord/fx_meshes", name);
        assertTrue("Missing OBJ " + name, Files.exists(path));
        List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
        List<Vec3> verts = new ArrayList<>();
        Set<Long> directedEdges = new HashSet<>();
        Map<String, Double> volume = new HashMap<>();
        Set<String> groups = new HashSet<>();
        int triangles = 0;
        String group = "";
        for (String raw : lines) {
            String line = raw.split("#", 2)[0].trim();
            if (line.isEmpty()) {
                continue;
            }
            String[] f = line.split("\\s+");
            if (f[0].equals("o") || f[0].equals("g")) {
                group = f.length > 1 ? f[1] : "";
                groups.add(group);
            } else if (f[0].equals("v")) {
                double x = Double.parseDouble(f[1]);
                double y = Double.parseDouble(f[2]);
                double z = Double.parseDouble(f[3]);
                verts.add(new Vec3(x, z, -y));
            } else if (f[0].equals("f")) {
                int n = f.length - 1;
                assertTrue("Polygon too large in " + name, n >= 3 && n <= 4);
                int[] idx = new int[n];
                for (int i = 0; i < n; i++) {
                    String token = f[i + 1].split("/", 2)[0];
                    int v = Integer.parseInt(token);
                    v = v < 0 ? verts.size() + v : v - 1;
                    assertTrue(v >= 0 && v < verts.size());
                    idx[i] = v;
                }
                for (int i = 1; i < n - 1; i++) {
                    int a = idx[0], b = idx[i], c = idx[i + 1];
                    Vec3 va = verts.get(a), vb = verts.get(b), vc = verts.get(c);
                    Vec3 cross = vb.subtract(va).cross(vc.subtract(va));
                    assertTrue("Degenerate face in " + name, cross.length() > 1.0E-10D);
                    assertTrue("Directed edge reused in " + name,
                            directedEdges.add(edgeKey(a, b)));
                    assertTrue("Directed edge reused in " + name,
                            directedEdges.add(edgeKey(b, c)));
                    assertTrue("Directed edge reused in " + name,
                            directedEdges.add(edgeKey(c, a)));
                    volume.merge(group, va.dot(cross), Double::sum);
                    triangles++;
                }
            }
        }
        assertTrue("Non-manifold/open edge in " + name,
                directedEdges.stream().allMatch(e -> directedEdges.contains(
                        Long.rotateLeft(e, 32))));
        for (String required : requiredGroups) {
            assertTrue("Missing group " + required + " in " + name, groups.contains(required));
        }
        assertEquals("Unexpected groups in " + name, requiredGroups.size(), groups.size());
        for (String g : groups) {
            double v = volume.getOrDefault(g, 0.0D);
            assertTrue("Non-positive volume for group " + g + " in " + name, v > 0.0D);
        }
        assertTrue("Too few triangles in " + name, triangles >= minTris);
        assertTrue("Too many triangles in " + name, triangles <= maxTris);
        ObjStats stats = new ObjStats();
        stats.groups.addAll(groups);
        stats.groupVolume.putAll(volume);
        stats.triangles = triangles;
        stats.vertices = verts.size();
        return stats;
    }

    private static long edgeKey(int from, int to) {
        return (((long) from) << 32) ^ (to & 0xffffffffL);
    }

    private static String readResource(String relativePath) throws Exception {
        return Files.readString(Path.of("src/main/resources", relativePath),
                StandardCharsets.UTF_8);
    }

    private static String readJava(String relativePath) throws Exception {
        return Files.readString(Path.of("src/main/java/com/chordmod/chord", relativePath),
                StandardCharsets.UTF_8);
    }
}
