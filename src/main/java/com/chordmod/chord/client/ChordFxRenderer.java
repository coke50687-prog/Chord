package com.chordmod.chord.client;

import com.chordmod.chord.config.ChordConfig;
import com.chordmod.chord.core.ChordDomain;
import com.chordmod.chord.network.S2CChordFxPacket;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.joml.Matrix4f;

import java.util.ArrayDeque;

import static com.chordmod.chord.network.S2CChordFxPacket.*;
import static java.lang.Math.*;
import static org.lwjgl.opengl.GL14.*;

public final class ChordFxRenderer {
    private static final class Live {
        S2CChordFxPacket packet;
        final long start;
        long end;
        long renewed;
        long hiddenUntil;
        Vec3 lastHead;
        boolean trailing;
        double oldScale;
        int oldBase, oldEdge;

        double transition(float partial) {
            return oldScale == 0 ? 1 : smooth((clock-renewed+partial)/5);
        }

        void renew(S2CChordFxPacket next, long until) {
            double q = transition(0);
            oldScale += (packet.scale-oldScale)*q;
            oldBase = mix(oldBase,packet.primaryColor,q);
            oldEdge = mix(oldEdge,avatarEdge(packet),q);
            renewed = clock;
            packet = next;
            end = max(end,until);
        }

        Live(S2CChordFxPacket packet, long start, long end) {
            this.packet = packet;
            this.start = start;
            this.end = end;
        }

        // Stretch the animation on renewal so the extra frames stay visible.
        double age(float partial) {
            return (clock-start+partial)*lifetime(packet)/(end-start);
        }
    }

    private static long lifetime(S2CChordFxPacket packet) {
        if (packet.fxType == FX_OVERDRIVE_BURST) return 24;
        return (long)packet.durationTicks + switch (packet.fxType) {
            case FX_TRUE_UMBRAL_DISC -> 4;
            case FX_MEOW_TRAIL -> 3;
            case FX_STARFALL_METEOR -> 12;
            case FX_BURST_ORB, FX_BURST_DROPLET -> 7;
            case FX_DANDELION_SPORE -> 8;
            default -> 0;
        };
    }
    private static final ArrayDeque<Live> ACTIVE = new ArrayDeque<>();
    private static long clock;
    private static Object world;

    public static void onFxPacket(S2CChordFxPacket packet) {
        if (!ChordConfig.clientEnableFx()) return;
        checkWorld();
        if (world == null || packet.durationTicks <= 0 || !(packet.scale > 0)) return;
        long end = clock + lifetime(packet);
        if (packet.fxType == FX_CRIMSON_BRAND_SLASH && packet.seed != 0)
            ACTIVE.removeIf(l -> l.packet.fxType == packet.fxType && l.packet.seed != 0
                    && ((l.packet.seed ^ packet.seed) & 0xFFFFFF) == 0);
        if (packet.fxType == FX_SPORE_LANTERN_POP)
            ACTIVE.removeIf(l -> l.packet.fxType == FX_SPORE_LANTERN_IDLE && l.packet.seed == packet.seed);
        if (packet.fxType == FX_ABYSSAL_TENDRIL_SLAM) {
            for (Live l : ACTIVE) {
                if (l.packet.seed != packet.seed) continue;
                if (packet.fxType == FX_ABYSSAL_TENDRIL_SLAM && l.packet.fxType == FX_ABYSSAL_TENDRIL_IDLE)
                    l.hiddenUntil = end;
            }
        }
        if (packet.fxType == FX_MEOW_TRAIL) {
            // FX 93 has no owner id. Only join segments sharing an endpoint.
            for (var l : ACTIVE) {
                var prev = l.packet;
                if (prev.fxType == FX_MEOW_TRAIL && clock-l.start <= 2
                        && new Vec3(prev.toX,prev.toY,prev.toZ).distanceToSqr(packet.x,packet.y,packet.z)<.003)
                    l.trailing = true;
            }
        }
        if (packet.fxType == FX_HORSEMAN_PUMPKIN)
            ACTIVE.removeIf(l -> l.packet.fxType == packet.fxType && l.packet.seed == packet.seed);
        if (persistent(packet.fxType)) {
            int mask = packet.fxType == FX_GRAVE_PACT_AURA || packet.fxType == FX_FEAR_MARK ? 0xFFFFFF : -1;
            for (Live l : ACTIVE) {
                if (l.packet.fxType == packet.fxType && ((l.packet.seed ^ packet.seed) & mask) == 0) {
                    l.renew(packet,end);
                    return;
                }
            }
        }
        if (packet.fxType == FX_HOLLOW_SPINDLE_ORB) {
            // The server broadcasts the full stack immediately before firing.
            if (packet.scale >= 1) end = clock+1;
            for (Live live : ACTIVE) {
                if (live.packet.fxType == packet.fxType && ((live.packet.seed ^ packet.seed) & 0xFFFFFF) == 0) {
                    live.renew(packet,end);
                    live.end = end; // Remaining time, never restart the countdown.
                    return;
                }
            }
        } else if (packet.fxType == FX_DIVINE_AVATAR_AURA || packet.fxType == FX_GOLDEN_BELL_AURA) {
            for (Live live : ACTIVE) {
                if (live.packet.fxType == packet.fxType && live.packet.seed == packet.seed) {
                    live.renew(packet,end);
                    return;
                }
            }
        } else if (packet.fxType < FX_SEVERED_COURT_DOMAIN && packet.fxType != FX_GOLDEN_BELL_RIPPLE && ChordConfig.clientEnableFxCoalescing()) {
            for (var it = ACTIVE.descendingIterator(); it.hasNext();) {
                Live live = it.next();
                if (clock-live.start > 5) break;
                var old = live.packet;
                if (packet.fxType == FX_MYRIAD_SWORDS) continue;
                if (packet.fxType == FX_ETHEREAL_BLADES && old.seed != packet.seed) continue;
                if (old.fxType != packet.fxType || old.primaryColor != packet.primaryColor
                        || old.inheritedColor != packet.inheritedColor) continue;
                Vec3 a = new Vec3(old.x,old.y,old.z), b = new Vec3(old.toX,old.toY,old.toZ);
                Vec3 u = new Vec3(packet.x,packet.y,packet.z), v = new Vec3(packet.toX,packet.toY,packet.toZ);
                if (a.distanceToSqr(u) >= .64 || b.distanceToSqr(v) >= .64) continue;
                if (a.distanceToSqr(b) > 1e-6 || u.distanceToSqr(v) > 1e-6) {
                    if (b.subtract(a).normalize().dot(v.subtract(u).normalize()) < .95) continue;
                }
                live.end = max(live.end,end);
                return;
            }
        }
        int cap = ChordConfig.clientMaxActiveFx();
        while (ACTIVE.size() >= cap) {
            Live victim = null;
            for (Live live : ACTIVE) {
                if (live.packet.fxType != FX_SEVERED_COURT_DOMAIN && live.packet.fxType != FX_HOLLOW_SPINDLE_ORB) {
                    victim = live;
                    break;
                }
            }
            if (victim == null) ACTIVE.removeFirst();
            else ACTIVE.remove(victim);
        }
        Live added = new Live(packet,clock,end);
        if (packet.fxType == FX_ABYSSAL_TENDRIL_IDLE) {
            for (Live l : ACTIVE)
                if (l.packet.fxType == FX_ABYSSAL_TENDRIL_SLAM && l.packet.seed == packet.seed)
                    added.hiddenUntil = l.end;
        }
        ACTIVE.addLast(added);
    }

    private static void checkWorld() {
        var current = Minecraft.getInstance().level;
        if (world != current) {
            ACTIVE.clear();
            world = current;
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        ACTIVE.clear();
        world = null;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.START || Minecraft.getInstance().isPaused()) return;
        checkWorld();
        clock++;
        ACTIVE.removeIf(fx -> fx.end <= clock);
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || ACTIVE.isEmpty()
                || !ChordConfig.clientEnableFx()) return;
        checkWorld();
        if (ACTIVE.isEmpty()) return;
        boolean blend = glIsEnabled(GL_BLEND), cull = glIsEnabled(GL_CULL_FACE);
        boolean depth = glIsEnabled(GL_DEPTH_TEST);
        boolean mask = glGetBoolean(GL_DEPTH_WRITEMASK);
        int src = glGetInteger(GL_BLEND_SRC_RGB), dst = glGetInteger(GL_BLEND_DST_RGB);
        int srcA = glGetInteger(GL_BLEND_SRC_ALPHA), dstA = glGetInteger(GL_BLEND_DST_ALPHA);
        float[] color = RenderSystem.getShaderColor().clone();
        var shader = RenderSystem.getShader();
        var buffer = Tesselator.getInstance().getBuilder();
        try {
            RenderSystem.enableBlend();
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.setShaderColor(1, 1, 1, 1);
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            var overlays = new java.util.ArrayList<ChordFxRenderer>();
            var ink = new java.util.ArrayList<ChordFxRenderer>();
            var light = new java.util.ArrayList<ChordFxRenderer>(ACTIVE.size());
            float partial = event.getPartialTick();
            for (Live live : ACTIVE) {
                if (live.hiddenUntil > clock) continue;
                boolean aura = persistent(live.packet.fxType) || live.packet.fxType == FX_DIVINE_AVATAR_AURA
                        || live.packet.fxType == FX_GOLDEN_BELL_AURA;
                double age = aura ? clock-live.start+partial : live.age(partial);
                var fx = new ChordFxRenderer(buffer, event.getPoseStack().last().pose(),
                        event.getCamera().getPosition(), live, age, partial);
                if (live.packet.fxType >= FX_SANDMAW_CLAMP && live.packet.fxType <= FX_MAGMA_CRATER)
                    fx.opacity = smooth((live.end-clock-partial)/(live.packet.fxType==FX_GLACIER_SURGE ? 10 : 4));
                if (aura) fx.opacity = smooth(age/5)*smooth((live.end-clock-partial)/6);
                if (fx.overlayOnly()) {
                    overlays.add(fx);
                    continue;
                }
                if (fx.p.fxType == FX_SINGULARITY_WELL) overlays.add(fx);
                if (fx.inkAnchor() != null) ink.add(fx);
                light.add(fx);
            }
            if (light.stream().anyMatch(f -> f.p.fxType == FX_ZENITH_ORBIT)) {
                ChordZenithSwordPool.beginFrame();
                int texture = RenderSystem.getShaderTexture(0);
                for (var fx : light) {
                    if (fx.p.fxType != FX_ZENITH_ORBIT || fx.globalOpacity <= 0) continue;
                    Vec3 tangent = fx.orbit(fx.t+.003).subtract(fx.orbit(fx.t-.003)).normalize();
                    fx.itemRendered = ChordZenithSwordPool.draw(event.getPoseStack(),fx.orbit(fx.t),
                            tangent,(float)(1.54*fx.s),fx.p.seed&15,(int)(clock-floor(fx.elapsed)));
                }
                RenderSystem.setShaderTexture(0,texture);
                RenderSystem.setShader(GameRenderer::getPositionColorShader);
                RenderSystem.enableBlend();
                RenderSystem.enableDepthTest();
                RenderSystem.depthMask(false);
                RenderSystem.disableCull();
            }
            if (!ink.isEmpty()) {
                ink.sort(java.util.Comparator.comparingDouble(ChordFxRenderer::inkDistance).reversed());
                RenderSystem.blendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
                pass(buffer, ink, true, partial);
                slashPasses(buffer, ink);
            }
            RenderSystem.blendFuncSeparate(GL_SRC_ALPHA, GL_ONE, GL_ZERO, GL_ONE);
            pass(buffer, light, false, partial);
            if (!overlays.isEmpty()) {
                for (var fx : overlays) fx.overlay = true;
                RenderSystem.disableDepthTest();
                try {
                    RenderSystem.blendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
                    pass(buffer, overlays, true, partial);
                    RenderSystem.blendFuncSeparate(GL_SRC_ALPHA, GL_ONE, GL_ZERO, GL_ONE);
                    pass(buffer, overlays, false, partial);
                } finally {
                    RenderSystem.enableDepthTest();
                }
            }
        } finally {
            RenderSystem.setShader(() -> shader);
            RenderSystem.setShaderColor(color[0], color[1], color[2], color[3]);
            RenderSystem.depthMask(mask);
            if (depth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
            RenderSystem.blendFuncSeparate(src, dst, srcA, dstA);
            if (blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
            if (cull) RenderSystem.enableCull(); else RenderSystem.disableCull();
        }
    }

    private static final Vec3 X = new Vec3(1,0,0), Y = new Vec3(0,1,0), Z = new Vec3(0,0,1);
    private static final double TAU = 2 * PI;
    private static final int WHITE = 0xFFFFFF;
    private final BufferBuilder out;
    private final Matrix4f matrix;
    private final S2CChordFxPacket p;
    private final Vec3 from, to, axis, right, up;
    private Vec3 home;
    private final double age, t, s, phase;
    private final int base, rim;
    private final double elapsed, remainingFraction;
    private final double globalOpacity;
    private final boolean compact;
    private double opacity = 1;

    private ChordFxRenderer(BufferBuilder out, Matrix4f matrix, Vec3 camera, Live live,
                            double age, float partial) {
        var p = live.packet;
        double blend = live.transition(partial);
        this.out = out;
        this.matrix = matrix;
        this.p = p;
        trailing = live.trailing;
        this.age = age;
        this.globalOpacity = ChordConfig.clientFxOpacityMultiplier();
        compact = ACTIVE.size() >= max(24, (int)(ChordConfig.clientMaxActiveFx() * 0.72));
        t = min(1, age / (p.fxType == FX_OVERDRIVE_BURST ? 24 : p.durationTicks));
        s = live.oldScale+(p.scale-live.oldScale)*blend;
        phase = (p.seed & 65535) * TAU / 65536;
        elapsed = clock-live.start+partial;
        remainingFraction = max(0,1-elapsed/(live.end-live.start));
        Vec3 origin = new Vec3(p.x,p.y,p.z);
        if (p.fxType == FX_EXCALIBUR_AEGIS) {
            var owner = Minecraft.getInstance().level.getEntity(p.seed);
            if (owner instanceof net.minecraft.world.entity.player.Player && owner.isAlive())
                origin = owner.getPosition(partial);
        }
        if (p.fxType == FX_HOLLOW_SPINDLE_ORB) {
            var owner = Minecraft.getInstance().level.getEntity(p.seed & 0xFFFFFF);
            if (owner instanceof net.minecraft.world.entity.player.Player player && player.isAlive()) {
                origin = player.getEyePosition(partial).add(player.getViewVector(partial).scale(.78))
                        .add(0,1.08+.045*sin(elapsed*.25),0);
            }
        }
        if (p.fxType == FX_GRAVE_PACT_AURA || p.fxType == FX_SUNDER_PLUME_MARK || p.fxType == FX_CRIMSON_RETURN_BAT) {
            var entity = Minecraft.getInstance().level.getEntity(p.fxType == FX_SUNDER_PLUME_MARK ? p.seed : p.seed & 0xFFFFFF);
            home = origin.subtract(camera);
            if (entity != null && entity.isAlive()) {
                Vec3 feet = entity.getPosition(partial);
                Vec3 chest = feet.add(0,entity.getBbHeight()*.62,0);
                if (p.fxType == FX_GRAVE_PACT_AURA) origin = feet;
                else if (p.fxType == FX_CRIMSON_RETURN_BAT) home = chest.subtract(camera);
                else origin = chest.add(camera.subtract(chest).normalize().scale(.14+entity.getBbWidth()*.55));
            } else if (p.fxType != FX_CRIMSON_RETURN_BAT && elapsed>4) {
                live.end = min(live.end,clock+1);
            }
        }
        if (p.fxType == FX_FEAR_MARK) {
            var entity = Minecraft.getInstance().level.getEntity(p.seed & 0xFFFFFF);
            if (entity != null && entity.isAlive()) {
                live.lastHead = entity.getPosition(partial).add(0,entity.getBbHeight()+.43,0);
            } else if (live.lastHead != null || elapsed>4) {
                live.end = min(live.end,clock+4);
            }
            if (live.lastHead != null) origin = live.lastHead;
        }
        if (p.fxType == FX_CRIMSON_BRAND_SLASH && p.seed != 0) {
            var target = Minecraft.getInstance().level.getEntity(p.seed & 0xFFFFFF);
            if (target != null && target.isAlive())
                origin = target.getBoundingBox().getCenter().subtract(target.position()).add(target.getPosition(partial));
            else opacity = 0;
        }
        from = origin.subtract(camera);
        to = new Vec3(p.toX,p.toY,p.toZ).subtract(camera);
        axis = to.distanceToSqr(from) < 1e-6 ? Z : to.subtract(from).normalize();
        right = (p.fxType == FX_EXCALIBUR_ARC || p.fxType >= FX_TRUE_UMBRAL_DISC)
                ? com.chordmod.chord.core.ChordAimPolicy.resolve(com.chordmod.chord.core.ChordAimPolicy.FULL_3D,
                        axis,p.fxType == FX_TRUE_EXCALIBUR_ARC ? p.seed&65535 : 0).right
                : perpendicular(axis);
        up = axis.cross(right);
        base = blend == 1 ? p.primaryColor : mix(live.oldBase,p.primaryColor,blend);
        var domain = ChordDomain.byOrdinal(p.domainOrdinal);
        rim = p.fxType == FX_DIVINE_AVATAR_AURA ? mix(live.oldEdge,avatarEdge(p),blend)
                : p.inheritedColor >= 0 ? p.inheritedColor : domain == null ? WHITE : domain.secondaryColor();
    }

    private static Vec3 perpendicular(Vec3 n) {
        return n.cross(abs(n.y) > .96 ? X : Y).normalize();
    }

    private static Vec3 radial(Vec3 u, Vec3 v, double angle, double radius) {
        return u.scale(radius*cos(angle)).add(v.scale(radius*sin(angle)));
    }

    private void vertex(Vec3 v, int rgb, double a) {
        out.vertex(matrix, (float)v.x, (float)v.y, (float)v.z)
                .color(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, (int)(255*max(0,min(1,a*opacity*globalOpacity)))).endVertex();
    }

    private void tri(Vec3 a, Vec3 b, Vec3 c, int rgb, double alpha) {
        vertex(a,rgb,alpha);
        vertex(b,rgb,alpha);
        vertex(c,rgb,alpha);
    }

    // Camera-facing ribbon. Widths are half-widths in blocks before relic scaling.
    private void ribbon(Vec3 a, Vec3 b, double w, double end, int rgb, double alpha, double fade) {
        Vec3 n = a.cross(b).normalize();
        if (n.lengthSqr() == 0) n = perpendicular(b.subtract(a).normalize());
        Vec3 l = n.scale(w*s), r = n.scale(end*s);
        Vec3 al = a.subtract(l), ar = a.add(l), bl = b.subtract(r), br = b.add(r);
        vertex(al,rgb,alpha); vertex(ar,rgb,alpha); vertex(br,rgb,fade);
        vertex(al,rgb,alpha); vertex(bl,rgb,fade); vertex(br,rgb,fade);
    }

    private void line(Vec3 a, Vec3 b, double w, int rgb, double alpha) {
        ribbon(a,b,w,w,rgb,alpha,alpha);
    }

    private void ring(Vec3 center, Vec3 u, Vec3 v, double r, int count, double angle, int rgb, double alpha) {
        Vec3 a = center.add(radial(u,v,angle,r));
        for (int i=1; i<=count; i++) {
            Vec3 b = center.add(radial(u,v,angle+i*TAU/count,r));
            line(a,b,.014,rgb,alpha);
            line(a,b,.041,rgb,alpha*.18);
            a = b;
        }
    }

    // A tapered polygonal shell, also used for the trunk and cannon barrel.
    private void tube(Vec3 a, Vec3 b, double ra, double rb, int sides, int rgb, double alpha) {
        Vec3 n = b.subtract(a).normalize(), u = perpendicular(n), v = n.cross(u);
        Vec3 last = u;
        for (int i=1; i<=sides; i++) {
            Vec3 next = radial(u,v,i*TAU/sides,1);
            Vec3 l = a.add(last.scale(ra)), h = b.add(last.scale(rb));
            Vec3 m = a.add(next.scale(ra)), k = b.add(next.scale(rb));
            tri(l,h,m,rgb,alpha);
            tri(m,k,h,rgb,alpha);
            if (sides == 6 && i%2 == 0) line(l,h,.009,rim,.46);
            last = next;
        }
    }

    private void gem(Vec3 c, double w, double h, double angle, int rgb, int edge) {
        Vec3 top = c.add(0,h,0), low = c.add(0,-h,0);
        Vec3 a = c.add(radial(X,Z,angle,w));
        for (int i=1; i<=4; i++) {
            Vec3 b = c.add(radial(X,Z,angle+i*PI/2,w));
            tri(a,b,top,rgb,.16+.06*(i%2));
            tri(a,b,low,rgb,.09);
            if (w > .1*s) {
                line(a,top,.009,edge,.51+.2*sin(age*.19+i));
                line(a,low,.007,rgb,.36);
                line(a,b,.006,edge,.28);
            }
            a = b;
        }
    }

    private void star(Vec3 c, Vec3 u, Vec3 v, double radius, double angle, int color) {
        for (int i=0; i<4; i++) {
            Vec3 d = radial(u,v,angle+i*PI/2,radius);
            ribbon(c,c.add(d),radius*.19/s,0,color,.89,.12);
            ribbon(c,c.add(d.scale(.65)),radius*.078/s,0,WHITE,1,.4);
        }
    }

    private boolean overlayOnly() {
        return p.fxType == FX_GRAVE_PACT_CLAW || (p.fxType == FX_CRIMSON_BRAND_SLASH && p.seed != 0);
    }

    private Vec3 inkAnchor() {
        return switch (p.fxType) {
            case FX_SANDMAW_CLAMP, FX_CRIMSON_TETHER_LINK -> from.lerp(to,.5);
            case FX_DREAD_VISAGE -> maskCenter();
            case FX_TRUE_EXCALIBUR_ARC, FX_TERRA_SLASH, FX_TERRA_SPIN, FX_HORSEMAN_SLASH -> from;
            case FX_TERRA_CRESCENT, FX_HORSEMAN_PUMPKIN, FX_FESTIVE_STAR,
                    FX_FESTIVE_BAUBLE, FX_MEOW_TRAIL, FX_TRUE_UMBRAL_DISC -> from.lerp(to,t);
            case FX_BREAKER_CLEAVE_DROP, FX_EXCALIBUR_ARC, FX_TRUE_UMBRAL_RING -> from;
            case FX_SANDMAW_ERUPT, FX_GLACIER_SURGE -> from.lerp(to,t);
            case FX_QUICKSAND_VORTEX, FX_FEAR_MARK, FX_MAGMA_CRATER, FX_CRIMSON_TETHER_SLAM -> from;
            case FX_THUNDERCLAP_PALM, FX_PALM_IMPACT -> to;
            case FX_GRAVE_PACT_AURA -> (p.seed >>> 24)==2 ? from : null;
            case FX_GRAVE_PACT_CLAW, FX_GRAVE_PACT_RISE,
                    FX_ABYSSAL_TENDRIL_IDLE, FX_ABYSSAL_TENDRIL_SLAM -> from;
            case FX_CRIMSON_RETURN_BAT -> flightPoint(t,true);
            case FX_SEVERED_COURT_DOMAIN, FX_SEVERED_COURT_SLASH, FX_HOLLOW_SPINDLE_ORB,
                    FX_CRIMSON_BRAND_BURST, FX_UMBRAL_QUARTET -> from;
            case FX_HOLLOW_SPINDLE_BEAM, FX_CRIMSON_BRAND_SLASH -> from.lerp(to,t);
            case FX_CRIMSON_LANCE -> from.lerp(to,t);
            case FX_HOURGLASS_ECHO -> from;
            case FX_INK_SLASH -> from.lerp(to,t);
            case FX_MYRIAD_SWORDS, FX_HEAVENLY_LIGHTNING -> to;
            case FX_TAIJI_ARRAY, FX_SEAL_TALISMAN -> from;
            default -> null;
        };
    }

    private double inkDistance() {
        return inkAnchor().lengthSqr(); // Already camera-relative.
    }

    private static void pass(BufferBuilder buffer, java.util.List<ChordFxRenderer> effects,
                             boolean ink, float partial) {
        buffer.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        try {
            for (var fx : effects) {
                switch (fx.p.fxType) {
                    case FX_INK_SLASH -> fx.slash(ink);
                    case FX_MYRIAD_SWORDS -> fx.swords(ink);
                    case FX_TAIJI_ARRAY -> fx.taiji(ink);
                    case FX_DIVINE_AVATAR_AURA -> fx.avatar(partial);
                    case FX_DIVINE_AVATAR_CLEAVE -> fx.cleave();
                    case FX_DIMENSION_CUT -> fx.cut();
                    case FX_EXPANDING_RING -> fx.laserRing();
                    case FX_BURST_ORB, FX_BURST_DROPLET -> fx.orb();
                    case FX_SEAL_TALISMAN -> fx.talisman(ink);
                    case FX_HEAVENLY_LIGHTNING -> fx.lightning(ink);
                    case FX_GOLDEN_BELL_AURA, FX_GOLDEN_BELL_RIPPLE -> fx.bell(partial);
                    case FX_SUPERNOVA -> fx.nova();
                    case FX_CRESCENT_BLADE -> fx.crescent();
                    case FX_CYCLONE_DISC -> fx.disc();
                    case FX_CRIMSON_LANCE -> fx.lance(ink);
                    case FX_HOURGLASS_ECHO -> fx.hourglass(ink);
                    case FX_SINGULARITY_WELL -> { if (!ink) fx.well(fx.overlay); }
                    case FX_CRIMSON_BLOSSOM -> fx.blossom();
                    case FX_JUDGMENT_SWORD -> fx.judgment();
                    case FX_AURORA_VORTEX -> fx.aurora();
                    case FX_ASTRAL_ORBIT -> fx.orbit();
                    case FX_CROSS_BEAM -> fx.crossBeam();
                    case FX_HOLY_PILLAR -> fx.pillar();
                    case FX_SKY_FRACTURE -> fx.fracture();
                    case FX_ETHEREAL_BLADES -> fx.ethereal();
                    case FX_SEVERED_COURT_DOMAIN -> fx.court(ink);
                    case FX_SEVERED_COURT_SLASH -> fx.snap(ink);
                    case FX_HOLLOW_SPINDLE_ORB -> fx.spindle(ink);
                    case FX_HOLLOW_SPINDLE_BEAM -> fx.cannon(ink);
                    case FX_RIME_CLEAVE -> fx.rime();
                    case FX_CRIMSON_BRAND_SLASH -> fx.brand(ink);
                    case FX_CRIMSON_BRAND_BURST -> fx.lotus(ink);
                    case FX_VERDANT_GALE -> fx.gale();
                    case FX_STARLIGHT_FLURRY -> fx.flurry();
                    case FX_CHROMA_SABER -> fx.saber();
                    case FX_UMBRAL_QUARTET -> fx.quartet(ink);
                    case FX_SPORE_LANTERN_IDLE, FX_SPORE_LANTERN_POP, FX_GRAVE_PACT_CLAW,
                            FX_GRAVE_PACT_RISE, FX_GRAVE_PACT_AURA, FX_ABYSSAL_TENDRIL_IDLE,
                            FX_ABYSSAL_TENDRIL_SLAM, FX_CRIMSON_RETURN_BAT, FX_BEE_SWARM_STING,
                            FX_FURY_HIVE_BURST, FX_SUNDER_PLUME_DIVE, FX_SUNDER_PLUME_MARK -> fx.wild(ink);
                    case FX_SANDMAW_CLAMP, FX_SANDMAW_ERUPT -> fx.sandmaw(ink);
                    case FX_QUICKSAND_VORTEX -> fx.quicksand(ink);
                    case FX_DREAD_VISAGE, FX_FEAR_MARK -> fx.dread(ink);
                    case FX_CRIMSON_TETHER_LINK -> fx.tether(ink);
                    case FX_CRIMSON_TETHER_SLAM, FX_PALM_IMPACT -> fx.impact(ink);
                    case FX_THUNDERCLAP_PALM -> fx.thunderPalm(ink);
                    case FX_GLACIER_SURGE -> fx.glacier(ink);
                    case FX_MAGMA_CRATER -> fx.crater(ink);
                    case FX_BREAKER_CLEAVE_DROP -> fx.drop(ink);
                    case FX_BREAKER_CLEAVE_FISSURE -> fx.fissure();
                    case FX_EXCALIBUR_ARC -> fx.holyArc(ink);
                    case FX_EXCALIBUR_AEGIS -> fx.aegis();
                    case FX_TRUE_UMBRAL_RING, FX_TRUE_UMBRAL_DISC -> fx.umbral(ink);
                    case FX_TRUE_EXCALIBUR_ARC, FX_TERRA_SLASH, FX_TERRA_SPIN, FX_TERRA_BEAM_SWORD,
                            FX_TERRA_CRESCENT, FX_HORSEMAN_SLASH, FX_HORSEMAN_PUMPKIN, FX_HORSEMAN_IGNITE,
                            FX_FESTIVE_STAR, FX_FESTIVE_BAUBLE, FX_FESTIVE_SHATTER, FX_STAR_WRATH_METEOR,
                            FX_STAR_WRATH_BURST, FX_MEOW_TRAIL, FX_MEOW_BOUNCE, FX_ZENITH_ORBIT -> fx.finale(ink);
                    default -> fx.draw();
                }
            }
        } finally {
            Tesselator.getInstance().end();
        }
    }

    // Court and Quartet carry physical radii. Divide stroke widths by s for those two.
    private static final int OBSIDIAN = 0x0C0613, SCARLET = 0xFF233E, VIOLET = 0x9942FF;
    private static final int[] THREADS = {0xA1EDFF, SCARLET, 0x39FF95, 0x24DCFF};
    private static final int[] PRISM = {0xFF65AE,0x75FAFF,0xAC74FF,0xFFCE55,0x6EFFAE,0x648BFF,0xFF8660};

    private static final int JADE = 0x52FFAC, HONEY = 0xFFD469;

    private static boolean persistent(byte type) {
        return type == FX_QUICKSAND_VORTEX || type == FX_FEAR_MARK
                || type == FX_SPORE_LANTERN_IDLE || type == FX_ABYSSAL_TENDRIL_IDLE
                || type == FX_GRAVE_PACT_AURA || type == FX_SUNDER_PLUME_MARK;
    }

    // Sandstorm effects share geometry between the ink silhouette and luminous details.
    private void sandmaw(boolean ink) {
        boolean erupt = p.fxType == FX_SANDMAW_ERUPT;
        double close = smooth((t-.12)/.31), hit = smooth((t-.38)/.62);
        Vec3 c = from.lerp(to,erupt ? smooth(t/.47) : .5);
        Vec3 lateral = erupt ? radial(X,Z,phase,1) : axis;
        Vec3 depth = lateral.cross(Y);
        double spread = (erupt ? .85*s : from.distanceTo(to)*.5)*(1-close)+.26*s;
        int n = compact ? 4 : 8;
        for (int sign=-1; sign<=1; sign+=2) {
            Vec3 outwards = lateral.scale(sign);
            Vec3 prev = null;
            for (int i=0; i<=n; i++) {
                double u = 2.0*i/n-1;
                Vec3 joint = c.add(outwards.scale(spread+.36*s*(1-u*u)))
                        .add(depth.scale(u*s*1.24)).add(0,-s*(.2*u*u+(erupt?.48:0)),0);
                if (prev != null) {
                    tube(prev,joint,(ink?.27:.18)*s,(ink?.24:.14)*s,4,ink?OBSIDIAN:HONEY,ink?.78:.45);
                    Vec3 root = prev.lerp(joint,.5);
                    Vec3 tip = root.subtract(outwards.scale(s*(i%2==0?.66:.49)))
                            .add(0,s*(erupt?.62:.19*sign),0);
                    tube(root,tip,s*(ink?.22:.16),0,4,ink?OBSIDIAN:0xFFF4D5,.86);
                }
                prev = joint;
            }
        }
        if (erupt) tube(from,c,.49*s,.34*s,8,ink?OBSIDIAN:0xED9928,ink?.7:.22);
        if (hit>0) {
            ring(erupt?from.add(0,.33,0):c,X,Z,(.4+2*hit)*s,compact?12:28,phase,ink?OBSIDIAN:HONEY,.8*(1-hit));
            if (!ink) star(c,lateral,Y,1.6*s*(1-hit),0,WHITE);
        }
    }

    private void quicksand(boolean ink) {
        Vec3 c = from.add(0,.065,0);
        int n = compact ? 12 : 28;
        double spin = phase+elapsed*.075;
        for (int j=0; j<3; j++) {
            Vec3 last = c;
            for (int i=1; i<=n; i++) {
                double q = (double)i/n;
                Vec3 next = c.add(radial(X,Z,spin+j*TAU/3+q*5,q*s)).add(0,.09*q,0);
                ribbon(last,next,.025,.042,ink?OBSIDIAN:HONEY,ink?.53:.38,.24);
                last = next;
            }
        }
        // Short sails with open sectors. Cull an entire sail near the camera.
        int sails = compact ? 5 : 9;
        for (int j=0; j<sails; j++) {
            double angle = j*TAU/sails-spin*.65;
            double span = .42*TAU/sails;
            Vec3 a = c.add(radial(X,Z,angle,s)), b = c.add(radial(X,Z,angle+span,s));
            Vec3 d = c.add(radial(X,Z,angle+span*1.3,s*.94)).add(0,1.8+.45*sin(angle*3),0);
            double gap = hypot(a.x,a.z)-max(a.distanceTo(b),hypot(d.x-a.x,d.z-a.z));
            if (gap<1.3) continue;
            tri(a,b,d,ink?0x39220F:0xF2C86B,ink?.13:.09);
            ribbon(a,d,.036/s,0,ink?OBSIDIAN:HONEY,.48,0);
        }
    }

    // Keep textured faces in the distance-sorted alpha pass. Flush only at format changes.
    private void maskVertex(Vec3 v, int u, int y) {
        out.vertex(matrix,(float)v.x,(float)v.y,(float)v.z).uv(u,y)
                .color(255,255,255,(int)(255*min(1,opacity*globalOpacity))).endVertex();
    }

    private Vec3 maskCenter() {
        return from.lerp(to,.42*smooth(t)).add(.028*s*sin(age*11),.09*s*sin(age*.73),.024*s*cos(age*9));
    }

    private void visage(boolean ink) {
        Vec3 c = maskCenter();
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        Vec3 u = new Vec3(camera.getLeftVector()).scale(-1);
        Vec3 v = new Vec3(camera.getUpVector());
        double size = s*(.14+1.14*smooth(age/3)-.2*smooth((age-3)/3)+.035*sin(age*.8));
        Vec3 behind = c.add(c.normalize().scale(.25*s));
        int count = compact ? 14 : 28;
        double r = size*(.86+.43*smooth(t*2));
        for (int i=0;i<count;i++) {
            double a = phase+age*.065+i*TAU/count;
            Vec3 l = behind.add(radial(u,v,a,r));
            Vec3 b = behind.add(radial(u,v,a+TAU/count,r));
            Vec3 tip = behind.add(radial(u,v,a+PI/count,r*(i%2==0?1.26:1.13)))
                    .add(c.normalize().scale(-.16*s));
            tri(l,b,tip,ink?0x260B3D:VIOLET,ink?.82:.19);
            if (!ink) line(l,tip,.011,VIOLET,.55);
        }
        if (!ink) return;
        Tesselator.getInstance().end();
        int old = RenderSystem.getShaderTexture(0);
        try {
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            RenderSystem.setShaderTexture(0,ChordObjMeshRegistry.MASK);
            out.begin(VertexFormat.Mode.TRIANGLES,DefaultVertexFormat.POSITION_TEX_COLOR);
            Vec3 x = u.scale(size), y = v.scale(size);
            Vec3 tl = c.subtract(x).add(y), tr = c.add(x).add(y);
            Vec3 bl = c.subtract(x).subtract(y), br = c.add(x).subtract(y);
            maskVertex(tl,0,0); maskVertex(bl,0,1); maskVertex(br,1,1);
            maskVertex(tl,0,0); maskVertex(br,1,1); maskVertex(tr,1,0);
            Tesselator.getInstance().end();
        } finally {
            RenderSystem.setShaderTexture(0,old);
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            out.begin(VertexFormat.Mode.TRIANGLES,DefaultVertexFormat.POSITION_COLOR);
        }
    }

    private static final Vec3 KEY_LIGHT = new Vec3(-.56,.71,.43).normalize();

    private static Vec3 basis(Vec3 v, Vec3 x, Vec3 y, Vec3 z) {
        return x.scale(v.x).add(y.scale(v.y)).add(z.scale(v.z));
    }

    // Orthogonal basis with positive determinant. Inverse transpose for nonuniform scaling.
    private void mesh(ChordObjMesh mesh, String group, Vec3 center, Vec3 x, Vec3 y, Vec3 z,
                      int color, double alpha, boolean emissive) {
        Vec3 nx = x.scale(1/x.lengthSqr()), ny = y.scale(1/y.lengthSqr()), nz = z.scale(1/z.lengthSqr());
        for (var face : mesh.faces()) {
            if (group != null && !group.equals(face.group())) continue;
            Vec3 normal = basis(face.normal(),nx,ny,nz).normalize();
            Vec3 a = center.add(basis(face.a(),x,y,z));
            if (normal.dot(a)>=0) continue;
            double k = .83+.25*normal.dot(KEY_LIGHT);
            int shaded = emissive ? color : (min(255,(int)((color>>16&255)*k))<<16)
                    | (min(255,(int)((color>>8&255)*k))<<8) | min(255,(int)((color&255)*k));
            tri(a,center.add(basis(face.b(),x,y,z)),center.add(basis(face.c(),x,y,z)),shaded,alpha);
        }
    }

    private void drop(boolean ink) {
        double fall = min(1, age / 5.0), impact = max(0, age - 5.0);
        opacity = smooth((p.durationTicks - age) / 9.0);
        double unit = 1.72 * s;
        // Horizontal forward axis for the vertical overhead cleave plane.
        Vec3 flatFwd = new Vec3(axis.x, 0, axis.z);
        Vec3 fwd = flatFwd.lengthSqr() > 1e-6 ? flatFwd.normalize() : X;
        // Swing angle from overhead (-0.38 rad back) down into the ground (+1.74 rad forward).
        double ease = fall * fall * (0.35 + 0.65 * fall);
        double shake = impact > 0 ? 0.028 * sin(impact * 16.0) * max(0, 1.0 - impact / 4.5) : 0.0;
        double theta = -0.38 + (1.74 + 0.38) * ease + shake;
        // Pivot sits slightly behind and above the impact origin like an overhead heavy cleave.
        Vec3 pivot = from.subtract(fwd.scale(0.55 * s)).add(0, 1.38 * s, 0);
        Vec3 bladeDir = Y.scale(cos(theta)).add(fwd.scale(sin(theta)));       // local +Y (pommel -> tip)
        Vec3 bladeEdge = fwd.scale(cos(theta)).subtract(Y.scale(sin(theta))); // local +X (wide cutting edge)
        Vec3 bladeFace = bladeEdge.cross(bladeDir).normalize();               // local +Z (right-handed normal)
        if (ink) {
            var blade = ChordObjMeshRegistry.get().blade();
            if (blade != null) {
                mesh(blade, null, pivot, bladeEdge.scale(unit), bladeDir.scale(unit), bladeFace.scale(unit), base, .98, false);
            } else {
                Vec3 tip = pivot.add(bladeDir.scale(2.4 * unit));
                Vec3 guard = pivot.add(bladeDir.scale(0.75 * unit));
                tube(tip, guard, 0, .28 * unit, 4, base, .97);
                tube(guard, pivot, .09 * unit, .06 * unit, 6, rim, .95);
                tube(guard.subtract(bladeEdge.scale(.46 * unit)), guard.add(bladeEdge.scale(.46 * unit)), .08 * unit, .08 * unit, 4, base, .96);
            }
            double fade = smooth((10.5 - age) / 5.5);
            slash(pivot, Y, fwd, 2.44 * unit, 1.08 * unit, -.38, theta + .38,
                    1, fade, 0x759ACA, 0xD9F3FF, WHITE);
            return;
        }
        // Luminous silver blade edges following the swung sword orientation.
        Vec3 tip = pivot.add(bladeDir.scale(2.4 * unit));
        for (int sign : new int[]{-1, 1}) {
            Vec3 prev = tip;
            for (double[] edge : BLADE_EDGE) {
                Vec3 next = pivot.add(bladeDir.scale((2.4 - edge[1]) * unit)).add(bladeEdge.scale(sign * edge[0] * unit));
                line(prev, next, .016, WHITE, .92);
                line(prev, next, .052, mix(base, rim, .28), .24);
                prev = next;
            }
        }
        if (age >= 5) {
            Vec3 center = from.add(0, .08, 0);
            ring(center, X, Z, s * (.45 + 1.56 * smooth(impact / 6)), 32, phase, base, smooth(1 - impact / 8));
            ring(center, X, Z, s * (.28 + 1.24 * smooth(impact / 5)), 24, phase, WHITE, smooth(1 - impact / 5));
        }
    }

    private static final ResourceLocation WAVE = new ResourceLocation("chord", "textures/fx/slash_wave.png");
    private static final ResourceLocation WAVE_RIM = new ResourceLocation("chord", "textures/fx/slash_wave_rim.png");

    // Ink traversal queues strips in camera order. Reuse identical vertices for all three draws.
    private record Stroke(Vec3 outer, Vec3 inner, float u, int body, int light, double alpha) {}
    private Stroke[][] slashes;

    private void slash(Vec3 center, Vec3 x, Vec3 y, double radius, double width, double start,
                       double span, int count, double fade, int dark, int glow, int tip) {
        if (span < .001 || fade <= 0) return;
        // Umbral packets carry the two native palette colors in opposite slots.
        boolean disc = p.fxType == FX_TRUE_UMBRAL_DISC;
        boolean umbral = disc || p.fxType == FX_TRUE_UMBRAL_RING;
        int shadow = disc ? rim : base;
        int highlight = umbral ? mix(tip, disc ? base : rim, .5) : tip;
        double spacing = TAU / count;
        double overlap = span - spacing;
        int n = (int)ceil(span * (compact ? 8 : 14));
        slashes = new Stroke[count][n + 1];
        for (int k = 0; k < count; k++) {
            for (int i = 0; i <= n; i++) {
                double u = (double)i / n;
                double angle = span * u;
                Vec3 dir = radial(x, y, start + k * spacing + angle, 1);
                // Complementary angular weights at the two ends of each overlapping blade.
                double edge = min(angle, span - angle);
                double weight = overlap > 0 ? smooth(edge / overlap) : smooth(min(u, 1-u) * 14);
                int body = mix(dark, shadow, .08 + .32 * u);
                int light = mix(glow, highlight, smooth((u - .24) / .57));
                if (!umbral && p.inheritedColor >= 0) {
                    body = mix(body, rim, .22);
                    light = mix(light, rim, .32 * (1-u));
                }
                slashes[k][i] = new Stroke(center.add(dir.scale(radius)), center.add(dir.scale(radius-width)),
                        (float)u, body, light, weight * fade * opacity * globalOpacity);
            }
        }
    }

    private static void slashPasses(BufferBuilder buffer, java.util.List<ChordFxRenderer> ink) {
        if (ink.stream().noneMatch(fx -> fx.slashes != null)) return;
        int old = RenderSystem.getShaderTexture(0);
        try {
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            RenderSystem.setShaderTexture(0, WAVE);
            // Inherit standard alpha blending from ink, then use alpha-weighted additive light.
            slashBatch(buffer, ink, true, .89);
            RenderSystem.blendFuncSeparate(GL_SRC_ALPHA, GL_ONE, GL_ZERO, GL_ONE);
            slashBatch(buffer, ink, false, .27);
            RenderSystem.setShaderTexture(0, WAVE_RIM);
            slashBatch(buffer, ink, false, 1);
        } finally {
            RenderSystem.setShaderTexture(0, old);
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
        }
    }

    private static void slashBatch(BufferBuilder buffer, java.util.List<ChordFxRenderer> ink,
                                   boolean body, double gain) {
        buffer.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_TEX_COLOR);
        try {
            for (var fx : ink) {
                if (fx.slashes == null) continue;
                for (var strip : fx.slashes) {
                    for (int i = 1; i < strip.length; i++) {
                        Stroke a = strip[i-1], b = strip[i];
                        fx.strokeVertex(a, false, body, gain);
                        fx.strokeVertex(a, true, body, gain);
                        fx.strokeVertex(b, false, body, gain);
                        fx.strokeVertex(b, false, body, gain);
                        fx.strokeVertex(a, true, body, gain);
                        fx.strokeVertex(b, true, body, gain);
                    }
                }
            }
        } finally {
            Tesselator.getInstance().end();
        }
    }

    private void strokeVertex(Stroke point, boolean inner, boolean body, double gain) {
        Vec3 v = inner ? point.inner : point.outer;
        int rgb = body ? point.body : point.light;
        out.vertex(matrix, (float)v.x, (float)v.y, (float)v.z).uv(point.u, inner ? 1 : 0)
                .color(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255,
                        (int)(255 * max(0, min(1, point.alpha * gain)))).endVertex();
    }

    private static final double[][] BLADE_EDGE = {{.151,.162},{.254,.338},{.299,.875},{.312,1.453},{.187,1.58}};

    private void fissure() {
        if (age<4) return;
        opacity = smooth((p.durationTicks-age)/6);
        double front = min(1,(age-4)/4);
        Vec3 prev = from.add(0,.065,0);
        int n = compact ? 12 : 24;
        for (int i=1;i<=n;i++) {
            double q = min(front,(double)i/n);
            Vec3 next = from.lerp(to,q).add(0,.065,0).add(right.scale(.055*s*sin(31*PI*q)));
            line(prev,next,.079,mix(base,rim,.3),.36);
            line(prev,next,.027,base,.99);
            double u = min(1,(age-4-4*q)/7);
            if (u>=0 && u<1) {
                Vec3 delta = right.scale(s*(i%2==0?1:-1)*(.14+.36*u));
                Vec3 chip = next.add(delta).add(0,(2.2+sin(i*7))*u*(1-u),0);
                ribbon(next,chip,.019,0,base,.72,0);
                gem(chip,.062*(1-u),.18*(1-u),phase+i,base,rim);
            }
            if (q>=front) break;
            prev = next;
        }
    }

    private void holyArc(boolean ink) {
        opacity = smooth((1 - t) * 1.65);
        double sweep = min(1, age / 3.8);
        double span = PI * sweep;
        double outer = s * (1.0 + 0.08 * t);
        Vec3 left = right.scale(-1);
        if (ink) {
            slash(from, axis, left, outer, s * .53, -PI / 2, span,
                    1, 1, 0xEB922C, HONEY, 0xFFFBE8);
            return;
        }
        for (int i = 0; i < (compact ? 9 : 19); i++) {
            double angle = i * 2.4 % PI;
            if (angle > span) continue;
            Vec3 point = from.add(radial(axis, left, angle - PI / 2, s * (.78 + .20 * sin(phase + i))))
                    .add(0, .55 * sin(phase + i * 4) - .78 * t * t, 0);
            gem(point, .046, .11, age + i, base, rim);
            if (i % 3 == 0) star(point, right, Y, .17, phase + i, rim);
        }
    }

    private void aegis() {
        double breath = sin(t*PI);
        opacity = smooth(1-t)*(.56+.24*cos(age*1.32));
        double radius = s*(.84+.16*breath);
        for (int i=0;i<2;i++) {
            Vec3 center = from.add(0,.66+i*.36+.07*breath,0);
            ring(center,X,Z,radius,32,phase,base,.65);
            for (int k=0;k<6;k++) {
                double angle = phase+k*PI/3+age*.06;
                Vec3 jewel = center.add(radial(X,Z,angle,radius));
                gem(jewel,.048,.115,angle,rim,base);
                if (i==0) line(jewel,jewel.add(0,.36,0),.01/s,base,.35);
            }
        }
    }

    private void umbral(boolean ink) {
        boolean disc = p.fxType==FX_TRUE_UMBRAL_DISC;
        Vec3 c = disc ? from.lerp(to,t) : from;
        double spin = disc ? phase+age*.50 : TAU*min(1,age/5);
        if (disc && age>=p.durationTicks) {
            double q = (age-p.durationTicks)/4;
            opacity = 1-q;
            if (!ink) for (int i=0;i<14;i++) {
                Vec3 shard = c.add(radial(axis,right,i*TAU/14,s*(.55+.54*q))).add(up.scale(.54*q*sin(i*5)));
                gem(shard,.085,.19,spin+i,i%2==0?base:VIOLET,WHITE);
            }
            return;
        }
        if (!disc) {
            opacity = smooth((1 - t) * 1.9);
            if (ink) {
                double span = 1.3 * PI * min(1, age / 4.2);
                slash(c, axis, right.scale(-1), s * (1 + .06 * t), s * .56, -PI / 2 + age * .22, span,
                        2, 1, 0x4C138F, 0xB553FF, JADE);
            }
            return;
        }
        if (ink) {
            slash(c,axis,right,1.06*s,.55*s,spin,.97*PI,2,
                    smooth((p.durationTicks-age)/1.5),0x34115A,0xAC4EFF,JADE);
            Vec3 last = c.add(axis.scale(.64*s));
            for (int i=1;i<=72;i++) {
                Vec3 next = c.add(radial(axis,right,i*TAU/72,.64*s));
                tri(c,last,next,0x210E39,.98);
                last = next;
            }
        } else {
            ring(c,axis,right,.57*s,72,0,VIOLET,.48);
            for (int i=0;i<2;i++) {
                arcLine(c,axis,right,1.04*s,spin+i*PI,.97*PI,.026,i==0?JADE:VIOLET,.96);
            }
        }
    }

    private void dread(boolean ink) {
        if (p.fxType == FX_DREAD_VISAGE && ChordObjMeshRegistry.get().mask()) {
            visage(ink);
            return;
        }
        boolean mark = p.fxType == FX_FEAR_MARK;
        double spin = elapsed*.18+phase;
        Vec3 c = mark ? from.add(.034*sin(spin*6),.05*cos(spin*4),0) : from.lerp(to,.46*smooth(t));
        Vec3 face = new Vec3(c.x,0,c.z).normalize();
        if (face.lengthSqr()<.5) face = Z;
        Vec3 side = face.cross(Y);
        int purple = ink ? OBSIDIAN : VIOLET;
        int n = compact ? 12 : 24;
        if (mark && (p.seed>>>24)!=0) {
            ring(c,X,Z,.82,n,spin,purple,.79);
            ring(c.add(0,.13,0),X,Z,.66,n,-spin,purple,.54);
            return;
        }
        double size = mark ? .27 : s;
        if (!mark) {
            tube(c.add(0,.65*s,0),c.add(0,-.88*s,0),.97*s,.24*s,8,purple,ink?.85:.09);
            if (ink) {
                for (int i=0; i<n/3; i++) {
                    double angle = spin+i*TAU/(n/3);
                    Vec3 mist = c.add(radial(X,Z,angle,s)).add(0,.38*s*sin(angle*3),0);
                    tube(mist,mist.add(0,-1.18*s,0),.49*s,0,5,OBSIDIAN,.19);
                }
            }
            Vec3 wave = from.lerp(to,smooth(t/.8));
            for (int i=0; i<n; i++) {
                Vec3 a = wave.add(radial(X,Z,spin+i*TAU/n,(.5+2*t)*s));
                Vec3 b = wave.add(radial(X,Z,spin+(i+1)*TAU/n,(.5+2*t)*s));
                Vec3 tip = a.lerp(b,.5).add(0,-s*(i%2==0?.49:.23),0);
                tri(a,b,tip,purple,ink?.48:.31);
                line(a,tip,.026,purple,.8);
            }
        }
        for (int sign=-1; sign<=1; sign+=2) {
            Vec3 h = side.scale(sign*size);
            Vec3 a = c.add(h.scale(.54)).add(0,.3*size,0);
            Vec3 b = c.add(h.scale(1.12)).add(0,.83*size,0);
            Vec3 tip = c.add(h.scale(.9)).add(0,1.51*size,0);
            tube(a,b,.31*size,.16*size,4,purple,.82);
            tube(b,tip,.16*size,0,4,purple,.82);
            Vec3 eye = c.subtract(face.scale(.78*size));
            ribbon(eye.add(h.scale(.11)),eye.add(h.scale(.74)).add(0,.24*size,0),
                    .12*size/s,0,ink?OBSIDIAN:SCARLET,1,.91);
            if (mark) line(a,c.add(0,-size,0),ink?.052:.026,purple,.94);
        }
    }

    private void tether(boolean ink) {
        int color = ink ? OBSIDIAN : 0xCC1033;
        double length = from.distanceTo(to);
        int n = min(compact?10:24,max(2,(int)ceil(length/(.32*s))));
        double step = length/n;
        for (int i=0; i<n; i++) {
            Vec3 c = from.lerp(to,(i+.5)/n);
            Vec3 u = radial(right,up,i*PI/2+phase+t*.5,.112*s);
            Vec3 v = axis.scale(step*.64);
            for (int k=-1; k<=1; k+=2) {
                Vec3 corner = c.add(u.scale(k));
                line(c.subtract(v),corner,ink?.056:.032,color,.92);
                line(corner,c.add(v),ink?.056:.032,color,.92);
                if (!ink) line(corner,corner.lerp(c.add(v),.55),.014,0xFFB7AC,.88);
                if (i%3==0) tube(corner,corner.add(u.scale(k*1.7)).add(v),.066*s,0,4,color,.87);
            }
        }
    }

    private void impact(boolean ink) {
        boolean palm = p.fxType == FX_PALM_IMPACT;
        int color = ink ? OBSIDIAN : palm ? HONEY : SCARLET;
        Vec3 c = to;
        double r = (.25+2.2*sqrt(t))*s;
        ring(c,X,Z,r,compact?12:28,phase,color,.85*(1-t));
        int n = compact ? 8 : 16;
        Vec3 normal = c.lengthSqr()<.001 ? Z : c.normalize();
        Vec3 u = perpendicular(normal), v = normal.cross(u);
        for (int i=0; i<n; i++) {
            double angle = phase+i*TAU/n;
            Vec3 ray = radial(u,v,angle,r*(i%2==0?1:.61));
            Vec3 end = c.add(ray).add(normal.scale(.43*s*sin(3*angle)));
            if (palm) {
                ribbon(c,end,ink?.22:.17,0,color,.96,.64);
                if (!ink) ribbon(c,c.add(ray.scale(.89)),.11,0,WHITE,1,.84);
                line(end,end.add(radial(u,v,angle+.9,.24*s)),.034,color,.8);
            } else {
                Vec3 edge = end.add(radial(u,v,angle+t*8,.27*s));
                line(end,edge,ink?.078:.045,color,.9);
                line(edge,edge.add(normal.scale(.18*s)),ink?.078:.045,color,.9);
            }
        }
        if (!ink) star(c,u,v,s*(1-t),phase,WHITE);
    }

    private void thunderPalm(boolean ink) {
        // Tagged seed distinguishes cast metadata from legacy random seeds.
        boolean tagged = (p.seed & ~3) == 0x50414C00;
        boolean heavy = tagged && (p.seed & 1)!=0;
        double strike = smooth(t/.39);
        Vec3 c = heavy ? from.lerp(to,.45+.55*strike).add(right.scale((1-strike)*s*.5)) : to;
        double k = .5*s*(heavy?1.24:.87)*(.58+.42*strike);
        int color = ink ? OBSIDIAN : WHITE;
        double w = ink ? 1.14 : 1;
        tube(c.add(0,-.56*k,0),c.add(0,.23*k,0),.29*k*w,.44*k*w,8,color,ink?.82:.73);
        for (int i=0; i<5; i++) {
            boolean thumb = i==0;
            double x = thumb ? -.34 : (i-2.5)*.21;
            Vec3 root = c.add(right.scale(x*k)).add(0,(thumb?-.23:.16)*k,0);
            Vec3 tip = c.add(right.scale(x*k*(thumb?2.12:1.24)))
                    .add(0,k*(thumb?.24:1.09-.12*abs(i-2)),0);
            tube(root,tip,.12*k*w,.074*k*w,5,color,.91);
        }
    }

    private void glacier(boolean ink) {
        int packed = p.seed & 0xFF;
        int count = packed >= 2 && packed <= 16 ? packed : max(2, p.durationTicks/2);
        int samples = min(count,compact?4:12);
        double expandEnd = count * 2.0;
        double melt = age > expandEnd + 8.0 ? smooth((age - expandEnd - 8.0) / 10.0) : 0.0;
        for (int i=0; i<samples; i++) {
            int index = i*(count-1)/(samples-1);
            double local = age-index*2;
            if (local<=0) break;
            double q = index/(count-1.0);
            Vec3 foot = from.lerp(to,(index+1.0)/count);
            double h = (.8+3*q)*smooth(local/1.35)*(1.0 - .22*melt);
            for (int j=-1; j<=1; j++) {
                if (compact && j!=0 && i<samples-1) continue;
                Vec3 root = foot.add(right.scale(j*.45*s));
                Vec3 tip = root.add(right.scale(j*.31*s)).add(axis.scale(.18*h))
                        .add(0,h*(j==0?1:.61),0);
                tube(root,tip,(ink?.59:.51)*s,0,5,ink?OBSIDIAN:0x52CAFF,ink?.52:.41);
                if (!ink) line(root.add(right.scale(.38*s)),tip,.032,WHITE,.92);
            }
            if (!ink && i==samples-1 && local>2)
                iceBurst(foot.add(0,1.8,0),min(1,(local-2)/18),1.8);
        }
    }

    private void crater(boolean ink) {
        double cone = s * .5;
        double charge = smooth(age/4);
        Vec3 c = age<4 ? from.add(.035*sin(age*9),0,.035*cos(age*11)) : from;
        Vec3 mouth = c.add(0,.32*charge,0);
        int n = compact ? 8 : 16;
        var crater = ChordObjMeshRegistry.get().crater();
        if (crater == null) {
            if (ink) tube(c,mouth,cone,.38*cone,n,OBSIDIAN,.94);
        } else {
            var dye = ChordDomain.byOrdinal(p.inheritedDomainOrdinal);
            int hot = dye == null || p.inheritedDomainOrdinal == p.domainOrdinal
                    ? 0xFF5A08 : mix(0xFF5A08,dye.primaryColor(),.23);
            mesh(crater,ink?"rock":"lava",c,X.scale(cone),Y.scale(max(.005,.5*charge)),Z.scale(cone),
                    ink?0x342E40:hot,ink?.97:charge*(.79+.19*sin(age*1.6)),!ink);
        }
        for (int i=0; i<n; i++) {
            double angle = phase+i*TAU/n;
            Vec3 a = mouth.add(radial(X,Z,angle,.4*cone));
            Vec3 b = c.add(radial(X,Z,angle+.12,.73*cone)).add(0,.18*charge,0);
            Vec3 d = c.add(radial(X,Z,angle-.06,cone));
            int lava = ink ? OBSIDIAN : 0xFF650C;
            if (crater == null) {
                line(a,b,.024/s,lava,.98);
                line(b,d,.016/s,lava,.89);
            }
            if (age<=4) continue;
            double q = ((age-4)*.085+i*.381966)%1;
            q *= smooth((age-4)/3);
            Vec3 spark = a.add(radial(X,Z,angle,q*cone*1.4)).add(0,6.5*q*(1-q),0);
            ribbon(spark,spark.add(0,.21,0),.044/s,0,ink?OBSIDIAN:HONEY,.98,.3);
        }
        if (age<=4) return;
        double h = (2.3+.2*sin(age*1.7))*smooth((age-4)/2);
        Vec3 top = mouth.add(0,h,0);
        tube(mouth,top,cone*(ink?.42:.35),cone*.16,n,ink?OBSIDIAN:0xFF4805,.73);
        if (!ink) tube(mouth,top,cone*.24,0,5,0xFFE484,.87);
    }

    private void wild(boolean ink) {
        Vec3 face = perpendicular(from.normalize()), vertical = face.cross(from.normalize());
        double spin = elapsed*.12+(p.seed&255)*2.4, pulse = sin(spin*1.5);
        int n = compact ? 10 : 22;
        switch (p.fxType) {
            case FX_SPORE_LANTERN_IDLE, FX_SPORE_LANTERN_POP -> {
                boolean pop = p.fxType == FX_SPORE_LANTERN_POP;
                double q = pop ? min(1,t*2) : 0;
                Vec3 c = from.lerp(to,q*q).add(0,pop ? .35*sin(PI*q) : .09*pulse,0);
            if (pop && t>=.5) {
                double u = 2*t-1;
                opacity *= 1-smooth(u);
                int count = 5+Math.floorMod(p.seed,3);
                for (int i=0;i<count;i++) {
                    double a = phase+i*2.4, h = .76*sin(17*a+1);
                    Vec3 d = radial(X,Z,a,sqrt(1-h*h)).add(0,h,0);
                    Vec3 mote = to.add(d.scale(s*(1-exp(-4*u))*(.76+.27*cos(i*13))))
                            .add(0,s*.42*u,0);
                    double r = (.05+.009*cos(a))*s;
                    gem(mote,r,1.12*r,spin+i,JADE,HONEY);
                    star(mote,face,vertical,r*1.65,spin+i,0xAEFF88);
                    glow(mote,r*2.7,JADE,.29);
                }
                } else {
                if (pop) ribbon(c,from.lerp(to,max(0,q*q-.45)),.055,0,JADE,1-t,.02);
                double r = (.12+.016*pulse)*s;
                    gem(c,r,r*1.12,spin,JADE,HONEY);
                    star(c,face,vertical,r*1.24,spin,HONEY);
                    ring(c,X,Z.add(0,.38,0),r*1.65,n,spin,JADE,.52);
                    if (!compact) ring(c,face,vertical,r*.8,n,spin,HONEY,.35);
                }
            }
            case FX_GRAVE_PACT_CLAW -> {
                opacity = smooth((1-t)*2);
                for (int i=-1;i<=1;i++) {
                    Vec3 c = from.add(face.scale(i*.22*s));
                    Vec3 d = vertical.scale(.57*s).add(face.scale(.32*s));
                    ribbon(c.add(d),c.subtract(d.scale(2*smooth(t*4)-1)),ink?.078:.024,0,
                            ink?OBSIDIAN:JADE,.97,.65);
                }
            }
            case FX_GRAVE_PACT_RISE -> {
                opacity *= 1-t;
                Vec3 c = from.add(0,.06,0);
                int rays = 5+2*max(0,min(2,p.seed));
                for (int i=0;i<rays;i++) {
                    Vec3 d = radial(X,Z,TAU*i/rays,s*(.16+.38*t));
                    ribbon(c.add(d),c.add(d.scale(1.38)).add(0,s*(i%2==0?3:1.8)*smooth(t*4),0),
                            ink?.14:.045,0,ink?OBSIDIAN:JADE,.92,.1);
                }
                if (!ink) {
                    sparks(c,t,JADE,p.seed==2?HONEY:VIOLET);
                    ring(c,X,Z,s*1.45*sqrt(t),n,spin,JADE,.9);
                }
            }
            case FX_GRAVE_PACT_AURA -> {
                int tier = p.seed >>> 24;
                int hue = tier==0 ? JADE : tier==1 ? 0xB16CFF : HONEY;
                Vec3 c = from.add(0,.07,0);
                if (ink && tier!=2) return;
                for (int k=0;k<=(tier>0?1:0);k++) {
                    double r = (.57+.15*k)*s, a = k==0 ? spin : -spin;
                    Vec3 o = c.add(0,k*.1,0);
                    if (!ink) ring(o,X,Z,r,n,a,hue,.72);
                    if (tier==2) for (int i=0;i<8;i++) {
                        double b = a+i*PI/4;
                        Vec3 l=o.add(radial(X,Z,b,r)), h=o.add(radial(X,Z,b+PI/4,r));
                        Vec3 peak=o.add(radial(X,Z,b+PI/8,r)).add(0,(i%2==0?.26:.14)*s,0);
                        if (ink) tri(l,h,peak,OBSIDIAN,.89);
                        else { line(l,peak,.012,hue,.85); line(peak,h,.012,hue,.85); }
                    }
                }
                if (tier==1) for (int i=0;i<4;i++)
                    gem(c.add(radial(X,Z,spin+i*PI/2,.68*s)).add(0,.46+.15*sin(spin*2+i),0),
                            .075,.17,spin,hue,WHITE);
            }
            case FX_ABYSSAL_TENDRIL_IDLE, FX_ABYSSAL_TENDRIL_SLAM -> tendril(ink,spin);
            case FX_CRIMSON_RETURN_BAT, FX_SUNDER_PLUME_DIVE -> flight(ink);
            case FX_BEE_SWARM_STING -> {
                opacity *= 1-t;
                boolean rage = p.seed>>>16 != 0;
                star(from,face,vertical,s*.48,spin,rage?SCARLET:HONEY);
                star(from,face,vertical,s*.31,spin+PI/4,rage?0xFF813C:JADE);
                ribbon(from,to,.04,0,rage?SCARLET:JADE,1,.1);
            }
            case FX_FURY_HIVE_BURST -> {
                opacity *= 1-t;
                double r = s*(.08+.28*sqrt(t));
                ring(from,face,vertical,r,6,0,HONEY,1);
                for (int i=0;i<6;i++)
                    ring(from.add(radial(face,vertical,(i+.5)*PI/3,1.74*r)),face,vertical,r,6,0,
                            i%2==0?SCARLET:HONEY,.82);
            }
            case FX_SUNDER_PLUME_MARK -> {
                double r = .34*s;
                for (int i=0;i<6;i++) {
                    double a = spin+i*PI/3;
                    Vec3 l=radial(face,vertical,a,r), h=radial(face,vertical,a+.83,r);
                    line(from.add(l),from.add(h),.018,HONEY,.96);
                    ribbon(from.add(l),from.add(l.scale(.64)),.02,0,HONEY,.9,.2);
                }
                for (int i=0;i<4;i++) {
                    Vec3 d=radial(face,vertical,i*PI/2,r);
                    line(from.add(d.scale(.58)),from.add(d.scale(1.45)),.012,HONEY,.92);
                }
                ring(from,face,vertical.scale(.44),r*.69,4,0,HONEY,1);
                star(from,face,vertical,r*.37,0,WHITE);
            }
        }
    }

    private void tendril(boolean ink, double spin) {
        boolean slam = p.fxType == FX_ABYSSAL_TENDRIL_SLAM;
        Vec3 flatAxis = new Vec3(axis.x, 0, axis.z);
        Vec3 fwd = flatAxis.lengthSqr() > 1e-6 ? flatAxis.normalize() : axis;
        double wind = slam ? smooth(t / .28) : 0;
        double strike = slam ? min(1, max(0, (t - .28) / .22)) : 0;
        double bounce = slam && t >= .5 && t < .64 ? sin(PI * (t - .5) / .14) : 0;
        Vec3 last = from;
        int segments = compact ? 7 : 14;
        for (int i=1;i<=segments;i++) {
            double u = (double)i/segments;
            Vec3 tip;
            if (!slam) {
                tip = from.add(radial(X,Z,spin+u*4,.32*u)).add(0,u*1.56,0);
            } else {
                double height = 1.56 + 2.35 * wind;
                // Anticipation: arch strongly backward away from target into a deep '(' whip curl.
                double backPull = wind * (1.85 * sin(PI * u) + 1.65 * u * u);
                double arcY = height * sin(PI * .58 * u) - wind * .38 * u * u * u;
                Vec3 cocked = from.add(fwd.scale(-backPull))
                        .add(radial(X,Z,spin+u*4,.32*u*(1-.55*wind)))
                        .add(0,arcY,0);
                // Whip follow-through: base pulls forward first, tip snaps down slightly later.
                double segRaw = min(1, max(0, (strike - .22 * u) / (1 - .22 * u)));
                double qSeg = pow(segRaw, 2.3);
                Vec3 flatPose = from.lerp(to,u).add(0,.09 + bounce * .18 * u,0);
                double arcBoost = sin(PI * u) * qSeg * (1 - qSeg);
                tip = cocked.lerp(flatPose, qSeg)
                        .add(fwd.scale(arcBoost * 1.15))
                        .add(0, arcBoost * 4.4, 0);
            }
            double w = (.032+.105*(1-u))*(ink?1:.42);
            ribbon(last,tip,w,w*.87,ink?OBSIDIAN:VIOLET,.88,.72);
            if (!ink) line(last,tip,.013,JADE,.91);
            last=tip;
        }
        if (ink || !slam || strike<1) return;
        double impact = min(1, max(0, (t - .5) / .5));
        opacity *= 1 - impact;
        Vec3 a=from.add(0,.08,0), b=to.add(0,.08,0), d=right.scale(.8);
        tri(a.add(d),a.subtract(d),b.add(d),JADE,.14);
        tri(b.subtract(d),a.subtract(d),b.add(d),VIOLET,.23);
        for (int k=-1;k<=1;k+=2) {
            Vec3 e=d.scale(k);
            line(a.add(e),b.add(e),.038,JADE,.95);
            for (int i=1;i<=6;i++) {
                Vec3 c=a.lerp(b,i/6.).add(e);
                ribbon(c,c.add(e.scale(t)).add(0,(.4+.42*(i%2))*sin(PI*impact),0),.08,0,JADE,.8,.1);
            }
        }
        line(a.add(d),a.subtract(d),.028,VIOLET,1);
        line(b.add(d),b.subtract(d),.028,JADE,1);
    }

    private Vec3 flightPoint(double u, boolean bat) {
        if (!bat) {
            double pull = max(0,(u-.65)/.35);
            return from.lerp(to,min(u/.65,1)).add(right.scale(sin(phase)*sin(PI*min(1,u/.65))))
                    .add(axis.scale(2*pull)).add(0,4*pull*pull,0);
        }
        int index = p.seed >>> 24;
        double bend = (index%2==0?1:-1)*(1.2+.42*index);
        return (u<.5 ? from.lerp(to,2*u) : to.lerp(home,2*u-1))
                .add(right.scale(bend*sin(TAU*u))).add(0,(.4+.32*index)*abs(sin(TAU*u)),0);
    }


    private void flight(boolean ink) {
        boolean bat = p.fxType==FX_CRIMSON_RETURN_BAT;
        boolean returning = bat && t>=.5;
        Vec3 c=flightPoint(t,bat);
        Vec3 dir=flightPoint(t+.003,bat).subtract(c).normalize();
        Vec3 side=perpendicular(dir), lift=side.cross(dir);
        double size = (bat?.31:.75)*s;
        double flap = bat ? .91*sin(age*2.22) : .26*cos(t*TAU+phase);
        double fade = smooth((1-t)*6);
        if (!ink) {
            int steps=compact?5:12;
            Vec3 last=c;
            for (int i=1;i<=steps;i++) {
                double q=(double)i/steps;
                Vec3 v=flightPoint(max(0,t-.26*q),bat);
                ribbon(last,v,.045*(1-q),.032*(1-q),bat?SCARLET:HONEY,fade*(1-q),fade*(1-q));
                if (returning || !bat) line(last,v,.008,returning?0xFF9098:WHITE,fade*(1-q));
                last=v;
            }
            double hit=abs(t-(bat?.5:.65));
            if (hit<.1) star(to,right,up,(1-10*hit)*size,phase,bat?SCARLET:HONEY);
        }
        if (returning) return;
        Vec3 head=c.add(dir.scale(.42*size)), tail=c.subtract(dir.scale(.62*size));
        for (int k=-1;k<=1;k+=2) {
            Vec3 span=side.scale(k*size);
            Vec3 elbow=c.add(span.scale(.52)).add(lift.scale(size*flap)).add(dir.scale(.22*size));
            Vec3 root=c.add(span.scale(.18));
            int hue=ink?OBSIDIAN:bat?SCARLET:WHITE;
            if (ink || !bat) {
                tri(head,root,tail,hue,.94);
                tri(tail,elbow,head,hue,.84);
            }
            for (int i=0;i<4;i++) {
                Vec3 tip=c.add(span.scale(1.24-.19*i)).add(lift.scale(size*flap*1.34))
                        .subtract(dir.scale(size*(.13+.24*i)));
                if (ink || !bat) tri(elbow,tip,tail,hue,.78-.12*i);
                if (!ink) ribbon(elbow,tip,.017,0,bat?SCARLET:HONEY,.98,.3);
            }
            if (!ink) star(head.add(span.scale(.11)),side,lift,.054*s,0,bat?SCARLET:HONEY);
        }
    }

    private void court(boolean ink) {
        opacity = smooth(age/5)*smooth((p.durationTicks-age)/8);
        Vec3 floor = from.add(0,.065,0);
        int n = compact ? 36 : 84;
        for (int k=0;k<2;k++) {
            double r = s-k*.36;
            Vec3 a = floor.add(X.scale(r));
            for (int i=1;i<=n;i++) {
                Vec3 b = floor.add(radial(X,Z,TAU*i/n,r));
                line(a,b,(ink?.085:.019)/s,ink?OBSIDIAN:SCARLET,ink?.92:.68);
                a = b;
            }
        }
        for (int i=0;i<12;i++) {
            double angle = i*PI/6;
            Vec3 a = floor.add(radial(X,Z,angle,s));
            Vec3 b = floor.add(radial(X,Z,angle+PI/6,s));
            double lift = .26+.08*sin(age*.12+i);
            Vec3 foot = a.add(0,lift,0), tip = foot.add(0,2.9,0);
            if (ink) {
                tube(foot,foot.add(0,2.18,0),.115,.24,4,OBSIDIAN,.92);
                tube(tip.add(0,-.58,0),tip,.23,0,4,0x260F20,.96);
            } else {
                Vec3 inset = radial(X,Z,angle,-.19);
                line(foot.add(inset),tip.add(inset).add(0,-.74,0),.014/s,SCARLET,.75);
                line(a.add(0,1.24,0),b.add(0,1.24,0),.013/s,SCARLET,.52+.2*sin(age*.22+i));
                if (!compact) {
                    line(a,a.add(inset.scale(4)),.026/s,0xFF7780,.76);
                    star(tip.add(0,-.65,0),inset.normalize(),Y,.27,0,SCARLET);
                }
            }
        }
    }

    private void snap(boolean ink) {
        if (to.distanceToSqr(from) > .25) {
            if (ink) return;
            double sweep = smooth(age/7.5);
            Vec3 center = from.lerp(to,sweep);
            double tilt = ((p.seed >>> 1)&7)*.34 - 1.05;
            Vec3 u = radial(right,up,tilt,1);
            opacity = smooth((1-t)*2.6);
            arcLine(center,axis,u,1.28*s,-.98,1.96,.042,WHITE,1);
            arcLine(center,axis,u,1.42*s,-1.08,2.16,.018,0xE8F6FF,.85);
            if (!compact) {
                Vec3 tail = from.lerp(to,max(0,sweep-.28));
                ribbon(tail,center,.024,0,WHITE,.42,.08);
                line(center.add(u.scale(-1.2*s)),center.add(u.scale(1.2*s)),.012,0xF2FAFF,.9);
            }
            return;
        }
        boolean deep = (p.seed & 1) != 0;
        if (ink && !deep) return;
        int col = ink ? OBSIDIAN : deep ? SCARLET : 0xDCEFFF;
        Vec3 side = from.cross(Y).normalize();
        if (side.lengthSqr()==0) side = X;
        Vec3 ortho = side.cross(Y).normalize();
        double grow = smooth(age/2.2);
        double pinch = max(.15, 1 - t*.72);
        opacity = smooth((1-t)*2.3);
        int count = compact ? 2 : 3;
        for (int i=0;i<count;i++) {
            double h = ((p.seed * 31 + i * 97) & 255) / 255.0;
            double yaw = h * TAU + i * 1.18;
            double pitch = (((p.seed >>> 4) + i * 53) & 63) / 63.0 * 1.5 - .75;
            Vec3 flat = radial(side, ortho, yaw, 1);
            Vec3 dir = radial(flat, Y, pitch, 1).normalize();
            Vec3 offset = radial(side, Y, yaw + 1.1, (.16 + .22 * (i % 2)) * s);
            Vec3 c = from.add(offset);
            double halfLen = (.95 + .45 * (i % 2)) * s * (.35 + .65 * grow);
            double halfW = (ink ? .048 : deep ? .032 : .024) * s * pinch;
            for (int sign=-1;sign<=1;sign+=2) {
                Vec3 tip = c.add(dir.scale(sign * halfLen));
                ribbon(c, tip, halfW, 0, ink ? OBSIDIAN : col, .9, .08);
                if (!ink) ribbon(c, tip, halfW * .58, 0, WHITE, 1, .16);
            }
        }
        if (!ink && !compact) sparks(from, t, WHITE, 0xE6F4FF);
    }

    // Camera-facing hemisphere. The back half is hidden and would double the additive light.
    private void sphere(Vec3 c,double r,int core,int middle,int edge,double alpha) {
        if (r<=0) return;
        Vec3 n = c.normalize(), x = perpendicular(n), y = n.cross(x);
        int slices = compact?20:40, bands = compact?6:10;
        Vec3[] row = new Vec3[slices+1];
        java.util.Arrays.fill(row,c.subtract(n.scale(r)));
        int lastColor = core;
        for (int j=1;j<=bands;j++) {
            double u = (double)j/bands, angle = PI*.5*u;
            int hue = u<.60 ? mix(core,middle,smooth((u-.28)/.32)) : mix(middle,edge,smooth((u-.60)/.32));
            Vec3 center = c.subtract(n.scale(r*cos(angle)));
            Vec3 prev = null, old = null;
            for (int i=0;i<=slices;i++) {
                Vec3 v = center.add(radial(x,y,i*TAU/slices,r*sin(angle)));
                if (i>0) {
                    vertex(old,lastColor,alpha); vertex(prev,hue,alpha); vertex(v,hue,alpha);
                    if (j>1) {
                        vertex(old,lastColor,alpha); vertex(v,hue,alpha); vertex(row[i],lastColor,alpha);
                    }
                }
                prev = v;
                old = row[i];
                row[i] = v;
            }
            lastColor = hue;
        }
    }

    private void glow(Vec3 c,double r,int color,double alpha) {
        Vec3 x = screenX(), y = screenY(), last = c.add(x.scale(r));
        for (int i=1;i<=24;i++) {
            Vec3 next = c.add(radial(x,y,TAU*i/24,r));
            vertex(c,color,alpha); vertex(last,color,0); vertex(next,color,0);
            last = next;
        }
    }

    private Vec3 spiral(double q, int sign) {
        Vec3 center = from;
        double span = 1.05;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.options.getCameraType().isFirstPerson()
                && from.lengthSqr() < 4.0) {
            // First-person Gojo framing: blue & red orbit around the viewport perimeter and converge at the crosshair.
            Vec3 look = mc.player.getViewVector(mc.getFrameTime());
            center = look.scale(1.38);
            span = .88;
        }
        return center.add(radial(screenX(),screenY(),q*TAU,sign*span*pow(1-q,3)));
    }

    private void spindle(boolean ink) {
        // Packet scale is the layer ratio. Keep progress monotone across renewals.
        double q = min(1,max(1-remainingFraction,min(1,elapsed/9)*s));
        Minecraft mc = Minecraft.getInstance();
        boolean fp = mc.player != null && mc.options.getCameraType().isFirstPerson()
                && from.lengthSqr() < 4.0;
        opacity = fp ? (.16+.58*q) : (.25+.75*q);
        for (int sign=-1;sign<=1;sign+=2) {
            int hue = sign<0 ? 0x147BFF : 0xFF143E;
            int core = sign<0 ? 0x030923 : 0x260209;
            Vec3 c = spiral(q,sign);
            double radius = fp ? (.12+.07*q) : (.15+.09*q);
            if (ink) sphere(c,radius,core,mix(core,hue,.24),hue,1);
            else {
                glow(c,radius*1.94,hue,.26);
                for (int i=1;i<=12;i++) {
                    double k = 1-i/12.;
                    Vec3 next = spiral(max(0,q-i*.014),sign);
                    ribbon(c,next,.058*(k+1./12)/s,.058*k/s,hue,k+.08,k);
                    c = next;
                }
            }
        }
    }

    private void cannon(boolean ink) {
        double q = min(1,age/13), r = .54*s;
        Vec3 start = from.add(axis.scale(.78));
        Vec3 head = start.lerp(to,q);
        Vec3 tail = start.lerp(to,max(0,q-.36));
        opacity = smooth((16-age)/3);
        if (age>=16) return;
        if (ink) {
            ribbon(head,tail,.49,0,0x170528,.93,0);
            sphere(head,r,WHITE,0x7414D0,0x100318,1);
        } else {
            if (age<3) flash(start,1.32*s*(1-age/3),0xE4BFFF);
            ribbon(head,tail,.26,0,0x9319FF,.69,0);
            ribbon(head,tail,.073,0,0xF4CAFF,.97,0);
            glow(head,r*1.6,0x8012FF,.28);
            glow(head,r*.72,WHITE,.85);
        }
    }
    private void rime() {
        double travel = min(1,age/5);
        Vec3 head = from.lerp(to,travel);
        Vec3 side = radial(right,up,.58,1);
        opacity = smooth((8-age)/3);
        Vec3 prev = null, back = null;
        for (int i=0;i<=48 && age<8;i++) {
            double u = i/48., a = (u-.5)*2.68, k = sin(PI*u);
            Vec3 edge = head.add(side.scale(s*1.6*sin(a))).add(axis.scale(s*1.6*(cos(a)-1)));
            Vec3 trail = edge.subtract(axis.scale(.54*s*k*k));
            if (prev!=null) {
                vertex(prev,0xBAFFFF,.87); vertex(edge,0xBAFFFF,.87); vertex(back,0x337EFF,0);
                vertex(back,0x337EFF,0); vertex(edge,0xBAFFFF,.87); vertex(trail,0x337EFF,0);
                line(prev,edge,.022,0xECFFFF,k);
                line(prev,edge,.079,0x44BAFF,k*.29);
            }
            prev = edge;
            back = trail;
        }
        for (int i=0;i<28;i++) {
            double u = i/28., q = (age-5*u)/13;
            if (q<0 || q>=1) continue;
            opacity = 1-smooth(q);
            Vec3 c = from.lerp(to,u).add(side.scale(s*sin(i*17)*(.92+.31*q))).add(0,-q*q*s,0);
            if (i%3==0) glow(c,.56*s,0x81DFFF,.13);
            flash(c,s*(.048+.023*sin(i+age)),0xACF3FF);
        }
    }
    private void brand(boolean ink) {
        opacity *= smooth((1-t)*3);
        if (p.seed!=0) {
            int marks = p.seed>>>24;
            Vec3 x = screenX(), y = screenY();
            double radius = .46*min(1.25,max(.8,s));
            if (ink) {
                arcLine(from,x,y,radius,0,TAU,.044/s,0x430817,.86);
                return;
            }
            ring(from,x,y,radius,64,0,SCARLET,.8);
            for (int i=0;i<marks;i++) {
                Vec3 d = radial(x,y,PI/2-i*TAU/max(5,marks),radius);
                ribbon(from.add(d),from.add(d.scale(.36)),.058/s,0,SCARLET,1,.72);
                flash(from.add(d),.078,0xFF9581);
            }
            return;
        }
        Vec3 u = radial(right,up,.61,1);
        double sweep = smooth(age/6);
        Vec3 center = from.lerp(to,sweep);
        double a = sweep*2.4-2.65;
        arcLine(center,axis,u,1.38*s,a,2.48,ink?.28:.095,ink?OBSIDIAN:SCARLET,.98);
        if (ink) return;
        arcLine(center,axis,u,1.52*s,a,2.48,.017,0xFF9B85,.97);
    }

    private void lotus(boolean ink) {
        opacity = smooth((1-t)*2);
        double r = s*(.28+2.12*smooth(age/7));
        for (int i=0;i<8;i++) {
            double a = i*PI/4+t*.46;
            Vec3 end = from.add(radial(X,Z,a,r)).add(0,r*(i%2==0?.32:.82),0);
            Vec3 mid = from.lerp(end,.51).add(0,-.32*r,0);
            Vec3 tangent = radial(X,Z,a+PI/2,r*.22);
            for (int j=-1;j<=1;j+=2) {
                Vec3 b = mid.add(tangent.scale(j));
                if (ink) tri(from,b,end,OBSIDIAN,.91);
                else {
                    ribbon(from,b,.08,.042,SCARLET,.73,1);
                    ribbon(b,end,.042,0,0xFF4850,1,.56);
                }
            }
            if (!ink) ribbon(from,end,.046,0,0xFF9C8A,1,.6);
        }
        if (!ink) sparks(from,t*1.8,SCARLET,WHITE);
    }

    private void gale() {
        double spin = age*1.14+phase, burst = max(0,(age-14)/8);
        Vec3 c = from.lerp(to,min(1,age/14));
        opacity = smooth((1-t)*5);
        double r = s*(.65+.37*burst);
        ring(c,right,up,r*.74,compact?12:24,spin,0x44FF9E,.75);
        for (int i=0;i<10;i++) {
            double a = spin+i*TAU/10;
            Vec3 tip = c.add(radial(right,up,a,r));
            Vec3 root = c.add(radial(right,up,a-.73,r*.55));
            tri(root,tip,c.add(radial(right,up,a-.17,r*.44)),0x2BE583,.56);
            ribbon(root,tip,.036,0,0xE8FF87,1,.9);
        }
        for (int i=0;i<(compact?10:24);i++) {
            double q = (i*.618+age*.09)%1;
            Vec3 leaf = from.lerp(to,min(1,max(0,(age-q*6)/14)))
                    .add(radial(right,up,phase+i*2.4+age*.27,s*(.38+q+burst*2)));
            Vec3 d = radial(right,up,i+spin,.16*s);
            Vec3 w = axis.scale(.054*s);
            tri(leaf.add(d),leaf.subtract(d),leaf.add(w),i%3==0?0xE9FF79:0x4CFF97,.85*(1-q));
        }
    }

    private void flurry() {
        boolean centered = (p.seed >>> 16) != 0;
        int count = compact ? 12 : 12+(p.seed&65535)%5;
        for (int i=0;i<count;i++) {
            double q = (age-13.0*i/(count-1))/5;
            if (q<0 || q>1) continue;
            double a = i*2.4+phase;
            Vec3 start = centered ? from.add(radial(X,Z,a,1.8*s)).add(0,(1+i%4*.52)*s,0) : from;
            Vec3 end = centered ? to.add(radial(X,Z,a+.5,.34*s)) :
                    to.add(radial(right,up,a,(.42+i%5*.4)*s));
            Vec3 tip = start.lerp(end,q), tail = start.lerp(end,max(0,q-.46));
            int color = PRISM[i%7];
            ribbon(tail,tip,.06,0,color,.45,1);
            ribbon(tail,tip,.022,0,WHITE,.93,1);
            star(tip,right,up,.17*s*sin(PI*q),a+t,color);
        }
    }

    private void saber() {
        opacity = smooth((1-t)*2);
        double a = -2.96+2.56*smooth(age/7);
        Vec3 u = radial(right,up,phase,1);
        double r = from.distanceTo(to);
        arcLine(from,axis,u,r*.87,a-.33,2.04,.19,p.inheritedColor,.63);
        arcLine(from,axis,u,r,a,2.04,.125,p.primaryColor,.94);
        arcLine(from,axis,u,r,a,2.04,.026,WHITE,1);
        if (!compact) arcLine(from,axis,u,r*1.08,a+.23,1.78,.017,p.inheritedColor,.85);
    }

    private void quartet(boolean ink) {
        opacity = smooth(age/2)*smooth((1-t)*3);
        double r = s*(.38+.62*smooth(age/5));
        int n = compact ? 32 : 72;
        for (int i=0;i<n;i++) {
            double a = TAU*i/n+phase+age*.41, b = a+TAU/n;
            Vec3 l = from.add(radial(X,Z,a,r)).add(0,.23*sin(4*a-age),0);
            Vec3 h = from.add(radial(X,Z,b,r)).add(0,.23*sin(4*b-age),0);
            if (ink) {
                Vec3 m = from.lerp(l,.74).add(0,-.18,0), k = from.lerp(h,.74).add(0,-.18,0);
                tri(l,h,m,OBSIDIAN,.84);
                tri(m,k,h,OBSIDIAN,.84);
                line(l,h,.14/s,OBSIDIAN,.92);
            } else {
                line(l,h,.061/s,VIOLET,.83);
                double f = (double)(i%(n/4))/(n/4);
                Vec3 d = radial(X,Z,a,.14*cos(f*TAU)).add(0,.21*sin(f*TAU),0);
                Vec3 e = radial(X,Z,b,.14*cos(f*TAU+4*TAU/n)).add(0,.21*sin(f*TAU+4*TAU/n),0);
                ribbon(l.add(d),h.add(e),.03/s,.03/s,THREADS[i*4/n],.22+.78*f,.26+.74*f);
            }
        }
    }

    private int tint(int color) {
        return p.inheritedColor < 0 ? color : mix(color,rim,.42);
    }

    // Local stroke endpoints, ordered bottom to top for the burning front.
    private static final int[][] SEAL = {
        {-2,-6,1,-4},{1,-4,-2,-2},{-2,-2,2,0},{0,-5,0,5},
        {-2,1,2,1},{-2,1,-2,3},{2,1,2,3},{-2,3,2,3},
        {-2,5,2,5},{-2,5,-1,6},{2,5,1,6}
    };

    private void talisman(boolean ink) {
        opacity = smooth((1-t)*8);
        double front = (t-.55)/.35*12-6;
        int fire = tint(0xff4315);
        for (int i=0;i<5;i++) {
            double a = phase+i*TAU/5+3.4*smooth(t);
            Vec3 c = from.add(radial(X,Z,a,(1.42-.98*smooth(t/.8))*s));
            Vec3 u = radial(X,Z,a+PI/2,.054*s), v = Y.scale(.078*s);
            if (ink) {
                Vec3 l = c.subtract(u.scale(3)), r = c.add(u.scale(3)), h = v.scale(7);
                tri(l.subtract(h),r.subtract(h),r.add(h),0xffd77c,.91);
                tri(l.subtract(h),r.add(h),l.add(h),0xffd77c,.91);
            }
            for (int[] k : SEAL) {
                if (!ink && front < k[1]) continue;
                Vec3 l = c.add(u.scale(k[0])).add(v.scale(k[1]));
                Vec3 h = c.add(u.scale(k[2])).add(v.scale(k[3]));
                if (ink) line(l,h,.022,0x941d16,.98);
                else {
                    if (front < k[3]) h = l.lerp(h,(front-k[1])/(k[3]-k[1]));
                    line(l,h,.044,fire,.52);
                    line(l,h,.014,0xffbe48,.95);
                    if (front <= k[3]) ribbon(h,h.add(v.scale(1.8)),.045,0,fire,1,0);
                }
            }
        }
        if (!ink && t>.82) {
            double q = (t-.82)/.18;
            ring(from,X,Z,s*(.4+q),32,phase,fire,.94);
            sparks(from,q,fire,0xffd266);
        }
    }

    private void sparks(Vec3 c, double q, int hot, int cold) {
        for (int i=0;i<(compact ? 9 : 18);i++) {
            Vec3 d = radial(X,Z,phase+i*2.4,s*(.6+.17*(i%5))).add(0,s*(.1+i%4*.24),0);
            ribbon(c.add(d.scale(q)),c.add(d.scale(.78*q)),.023,0,i%2==0?hot:cold,1,0);
        }
    }

    private void lightning(boolean ink) {
        opacity = smooth((1-t)*3);
        int violet = tint(0x9945ff), gold = 0xffd260;
        double q = max(0,(t-.33)/.67);
        Vec3 ground = from.add(0,.035,0);
        if (ink) {
            for (int j=0;j<2;j++) for (int i=0;i<10;i++) {
                double a = phase+i*TAU/10+age*(j==0?.07:-.05);
                Vec3 c = to.add(radial(X,Z,a,s*(.51+j*.91))).add(0,s*(.16*sin(3*a+age*.23)-j*.2),0);
                tube(c.add(0,-.32*s,0),c,.16*s,.79*s,7,INK,.78);
                tube(c,c.add(0,.48*s,0),.79*s,.23*s,7,0x30263f,.73);
            }
            if (q>0) for (int i=0;i<11;i++)
                ribbon(ground,ground.add(radial(X,Z,phase+i*2.4,s*(.55+.21*(i%4)))),.17,0,INK,.94,.25);
            return;
        }
        if (t<.33) {
            for (int i=0;i<5;i++) {
                double a = phase+i*TAU/5+floor(age)*.43;
                Vec3 m = to.add(radial(X,Z,a+.35,.79*s)).add(0,-.47*s,0);
                line(to,m,.038,violet,.8);
                line(m,to.add(radial(X,Z,a,1.7*s)),.019,gold,.82);
            }
            return;
        }
        Vec3 prev = to;
        for (int i=1;i<=12;i++) {
            Vec3 b = to.lerp(from,i/12.).add(radial(X,Z,phase+i*2.4,i==12?0:.19*s));
            line(prev,b,.29,violet,.45*(1-q));
            line(prev,b,.108,gold,1-q);
            line(prev,b,.047,WHITE,1-q);
            if (i%3==0 && i<12) {
                Vec3 d = radial(X,Z,phase+i*1.4,s).add(0,-s,0);
                Vec3 m = b.add(d);
                line(b,m,.049,violet,1-q);
                ribbon(m,m.add(d.scale(.56)).add(0,-s,0),.032,0,gold,1-q,0);
            }
            prev = b;
        }
        ring(ground,X,Z,2.45*s*sqrt(q),36,phase,violet,.95);
        ring(ground,X,Z,2.23*s*sqrt(q),24,phase,gold,.72);
    }

    private void bell(float partial) {
        var mc = Minecraft.getInstance();
        var entity = mc.level.getEntity(p.seed);
        Vec3 feet = entity == null ? from : entity.getPosition(partial).subtract(new Vec3(p.x,p.y,p.z)).add(from);
        Vec3 lip = feet.add(0,.09,0);
        int gold = tint(0xffce62);
        if (p.fxType == FX_GOLDEN_BELL_RIPPLE) {
            opacity = 1-t*t;
            ring(lip,X,Z,(.85+1.95*sqrt(t))*s,40,phase,gold,1);
            sparks(lip,sqrt(t),gold,0xffefab);
            return;
        }
        if (mc.player != null && mc.player.getId()==p.seed && mc.options.getCameraType().isFirstPerson()) {
            ring(lip,X,Z,.79,8,phase,gold,.16);
            return;
        }
        Vec3 top = feet.add(0,2.13,0), mid = feet.add(0,1.78,0);
        ring(top.add(0,.14*s,0),X,Y,.14*s,14,0,gold,.54);
        ring(top,X,Z,.39*s,8,phase,gold,.49);
        ring(mid,X,Z,.68*s,8,phase,gold,.34);
        ring(lip,X,Z,.91*s,8,phase,gold,.54);
        for (int i=0;i<8;i++) {
            Vec3 d = radial(X,Z,phase+i*PI/4,s);
            Vec3 joint = mid.add(d.scale(.68));
            line(top.add(d.scale(.39)),joint,.012,gold,.33);
            line(joint,lip.add(d.scale(.91)),.009,gold,.24);
        }
    }

    private void nova() {
        int gold = tint(0xffac32);
        if (age<12) {
            double q = age/12, r = .162*s, shake = .012*r*smooth((q-.8)*5)*(1-smooth((q-.97)/.03));
            Vec3 core = from.add(shake*sin(age*6),shake*cos(age*5),shake*sin(age*7));
            double fill = r*(1-pow(1-q,3)) - shake*(1.8+sin(age*5.7));
            sphere(core,fill,WHITE,WHITE,WHITE,.96);
            sphere(from,r,0xFFDF68,0xFFC128,0xFFAE20,.18);
            ring(from,screenX(),screenY(),r,80,0,gold,.88);
            glow(from,r*1.48,gold,.22);
            return;
        }
        double q = (age-12)/20, r = s*(.16+.84*sqrt(q));
        opacity = 1-q*q;
        for (int i=0;i<16;i++) {
            double y = (i-7.5)/8;
            Vec3 d = radial(X,Z,phase+i*2.4,sqrt(1-y*y)).add(0,y,0);
            Vec3 tip = from.add(d.scale(r));
            ribbon(from,tip,.066,0,gold,.93,.36);
            ribbon(from,tip,.024,0,WHITE,1,.84);
            Vec3 dust = tip.add(perpendicular(d).scale(.07*s*q));
            star(dust,X,Y,.024*s,i+age*.2,gold);
        }
        ring(from,X,Z.add(0,.38,0).normalize(),r,48,phase,gold,.87);
        ring(from,Z,X.add(0,-.47,0).normalize(),r*.93,48,phase,WHITE,.65);
    }

    private void crescent() {
        Vec3 c = from.lerp(to,t), wing = radial(right,up,phase,1);
        int ice = tint(0x49cdff);
        for (int i=-16;i<16;i++) {
            double a = i*.078, b = a+.078;
            Vec3 u = radial(axis,wing,a,s), v = radial(axis,wing,b,s);
            Vec3 l = c.add(u), h = c.add(v);
            if (abs(i+.5)!=10.5) {
                double w = .14*cos(a*1.23), z = .14*cos(b*1.23);
                tri(l,h,l.subtract(u.scale(w)),ice,.58);
                tri(h,h.subtract(v.scale(z)),l.subtract(u.scale(w)),ice,.58);
                line(l,h,.016,0xd8ffff,.99);
            }
            if (i%6!=0) line(c.add(u.scale(.76)),c.add(v.scale(.76)),.022,ice,.95);
            if (i%2==0) {
                Vec3 tick = c.add(u.scale(.66));
                line(tick,c.add(u.scale(i%4==0?.53:.61)),.012,WHITE,.84);
                ribbon(tick,tick.subtract(axis.scale(s*(i%4==0?1.2:.6))),.016,0,ice,.62,0);
            }
        }
    }

    private void disc() {
        Vec3 c = from.lerp(to,t);
        Vec3 side = right.scale(.94).add(up.scale(.34));
        int aqua = tint(0x32eacc);
        for (int i=0;i<8;i++) {
            double a = phase+age*.86+i*PI/4;
            Vec3 l = c.add(radial(axis,side,a,.46*s));
            Vec3 h = c.add(radial(axis,side,a+.79,.46*s));
            Vec3 tip = c.add(radial(axis,side,a+.65,.75*s));
            tri(c,l,h,aqua,.14);
            tri(l,h,tip,aqua,.54);
            line(l,tip,.019,0xc5faff,.96);
            ribbon(tip,tip.subtract(axis.scale(.89*s)),.016,0,aqua,.52,0);
            arcLine(c,axis,side,.46*s,a,.74,.027,aqua,1);
            arcLine(c,axis,side,.29*s,a-age*1.72,-.67,.029,0x62aaff,1);
        }
    }

    private void lance(boolean ink) {
        Vec3 c = from.lerp(to,t);
        Vec3 normal = up.scale(-.86).add(axis.scale(.51)).normalize();
        Vec3 x = radial(right,normal.cross(right),phase+age*.84,s);
        Vec3 y = normal.cross(x), z = normal.scale(s);
        var flower = ChordObjMeshRegistry.get().crimsonBlossom();
        if (ink) {
            if (flower!=null) {
                mesh(flower,"petals",c,x,y,z,0xE4113F,1,false);
                mesh(flower,"core",c,x,y,z,0xFFF2A8,1,true);
            }
            return;
        }
        if (flower!=null) {
            for (var face : flower.faces()) {
                if (!face.group().equals("petals") || basis(face.normal(),x,y,z).dot(c)>0) continue;
                for (Vec3 v : new Vec3[]{face.a(),face.b(),face.c()}) {
                    double k = smooth(v.length()*2);
                    vertex(c.add(basis(v,x,y,z)),mix(0xFF773A,0xFF418A,k),.15+.44*k);
                }
            }
        } else star(c,x.normalize(),y.normalize(),.5*s,0,SCARLET);
        flash(c,.19*s,0xFFF4A3);
        ribbon(c,from.lerp(to,max(0,t-.29)),.13,0,SCARLET,.55,0);
    }

    private void blossom() {
        opacity = 1-smooth((t-.35)/.65);
        if (t<.22) flash(from,.37*s*(1-t/.22),HONEY);
        for (int i=0;i<16;i++) {
            double a = phase+i*2.4, angle = a+age*(.25+.09*cos(i));
            Vec3 d = radial(X,Z,a,s*(1-pow(1-t,3))*(.78+.21*sin(i*9)));
            Vec3 c = from.add(d).add(0,s*t*(.73+.42*sin(i*7)-1.09*t),0);
            Vec3 u = radial(screenX(),screenY(),angle,.065*s);
            Vec3 v = radial(screenX(),screenY(),angle+PI/2,.031*s*(.58+.42*cos(angle*2)));
            Vec3 tip = c.add(u), root = c.subtract(u);
            tri(tip,c.add(v),root,0xFF1756,.84);
            tri(tip,c.subtract(v),root,0xFF795F,.56);
            flash(c.subtract(d.scale(.29)).add(0,t*.61,0),.024*s*(1+.4*sin(age+i)),0xFFDE83);
        }
    }

    private void judgment() {
        double q = max(0,(age-18)/14);
        double angle = phase+.079*min(age,18);
        Vec3 tip = to.lerp(from,pow(max(0,min(1,(age-14)/4)),2));
        tip = tip.add(.055*s*sin(q*48)*(1-q),0,0);
        Vec3 guard = tip.add(0,3.25*s,0), pommel = guard.add(0,.89*s,0);
        Vec3 across = radial(X,Z,angle,s);
        int gold = tint(0xffc04b);
        opacity = smooth((1-t)*6);
        for (int i=0;i<4;i++) {
            Vec3 edge = radial(X,Z,angle+i*PI/2,s);
            Vec3 shoulder = guard.add(edge.scale(i%2==0?.24:.09));
            Vec3 bevel = tip.add(0,.68*s,0).add(edge.scale(i%2==0?.18:.07));
            tri(guard,shoulder,bevel,gold,.26);
            tri(guard,bevel,tip,WHITE,.19);
            line(shoulder,bevel,.022,gold,.91);
            line(bevel,tip,.019,WHITE,.94);
        }
        line(guard,pommel,.069,gold,.88);
        line(guard.subtract(across),guard.add(across),.074,gold,.93);
        gem(guard,.19*s,.34*s,angle,WHITE,gold);
        ring(pommel,across.normalize(),Y,.32*s,24,0,gold,.86);
        if (age<18) return;
        Vec3 ground = from.add(0,.06,0);
        for (int i=0;i<4;i++) {
            Vec3 end = ground.add(radial(X,Z,phase+i*PI/2,5*s*sqrt(q)));
            ribbon(ground,end,.43,.04,gold,.78,.21);
            line(ground,end,.063,WHITE,.91);
        }
        tube(ground,ground.add(0,11*s,0),.74*s,.32*s,12,gold,.16*(1-q));
    }

    private void aurora() {
        opacity = smooth(age/4)*smooth((1-t)*5);
        double spin = phase+age*.095;
        Vec3 c = from.add(0,.32,0);
        int jade = tint(0x49FFCE), rose = tint(0xFF85BC);
        gem(c,.14*s,.19*s,spin,jade,rose);
        ring(c,X,Z,.21*s,24,spin,rose,.42);
        for (int arm=0;arm<4;arm++) {
            Vec3 lo = c, hi = c;
            int prev = jade;
            double alpha = 0;
            for (int i=0;i<=32;i++) {
                double u = i/32., wave = 8*u-age*.23+arm*PI;
                double angle = spin+arm*PI/2-4.1*u+.21*sin(wave);
                Vec3 d = radial(X,Z,angle,1);
                Vec3 mid = c.add(d.scale(s*(.05+.95*u))).add(0,.13*s*u*(1+sin(wave)),0);
                Vec3 edge = radial(d,Y,wave*.64,.074*s*sin(PI*u));
                Vec3 a = mid.subtract(edge), b = mid.add(edge);
                int color = mix(jade,rose,.5+.5*cos(wave));
                double fade = .65*(1-u*u);
                if (i>0) {
                    vertex(lo,prev,alpha); vertex(hi,prev,alpha); vertex(a,color,fade);
                    vertex(hi,prev,alpha); vertex(a,color,fade); vertex(b,color,fade);
                    line(hi,b,.008,color,fade);
                    if (!compact && i%9==0) star(b,d,Y,.041*s,wave,WHITE);
                }
                lo = a; hi = b; prev = color; alpha = fade;
            }
        }
    }

    private void orbit() {
        opacity = smooth(age/3)*smooth((1-t)*6);
        Vec3 c = from.add(0,.85,0);
        int mint = tint(0x71FFE2), pink = tint(0xFFAADD);
        ring(c,X,Z,s,64,0,mint,.76);
        ring(c.add(0,-.09,0),X,Z,.94*s,64,0,pink,.42);
        int segments = compact ? 6 : 14;
        for (int i=0;i<4;i++) {
            double a = phase+age*.29+i*PI/2;
            Vec3 d = radial(X,Z,a,1), core = c.add(d.scale(s));
            gem(core,.065*s,.11*s,a,mint,WHITE);
            for (int j=0;j<4;j++) {
                Vec3 petal = radial(d,Y,j*PI/2+age*.16,.13*s);
                tube(core,core.add(petal),.041*s,0,4,pink,.36);
            }
            Vec3 last = core;
            for (int j=1;j<=segments;j++) {
                double u = (double)j/segments, k = 1-u+1./segments;
                Vec3 next = c.add(radial(X,Z,a-1.3*u,s));
                ribbon(last,next,.047*k,.047*(1-u),mix(mint,pink,u),.8*k,.8*(1-u));
                last = next;
            }
        }
    }

    private void crossBeam() {
        opacity = smooth((1-t)*2);
        int ice = tint(0x75DFFF), gold = tint(0xFFCE68);
        tube(from,to,.23*s,.2*s,8,ice,.17);
        line(from,to,.083,WHITE,.96);
        int count = min(12,1+(int)(from.distanceTo(to)/2.6));
        for (int i=0;i<count;i++) {
            Vec3 c = from.lerp(to,(i+.65)/count);
            for (int j=0;j<4;j++) {
                Vec3 d = radial(right,up,j*PI/2,s*(.78+.12*sin(age*.6-i)));
                Vec3 tip = c.add(d);
                int color = j%2==0 ? ice : gold;
                Vec3 h = axis.scale(.28*s);
                tri(c.subtract(h),c.add(h),tip,color,.48);
                ribbon(c,tip,.075,0,WHITE,.98,.58);
                star(tip,right,up,.16*s,age*.2,color);
            }
        }
        if (!compact) sparks(to,t,ice,gold);
    }

    private void pillar() {
        opacity = smooth((1-t)*3);
        int gold = tint(0xFFCF63);
        Vec3 foot = to.lerp(from,smooth(age/2));
        tube(to,foot,.19*s,.26*s,8,WHITE,.42);
        tube(to,foot,.49*s,.58*s,8,gold,.13);
        for (int i=0;i<8;i++) {
            Vec3 d = radial(X,Z,i*PI/4,s);
            ribbon(to.add(d.scale(.49)),foot.add(d.scale(.58)),.012,.027,gold,.12,.55);
        }
        for (int i=0;i<2;i++) {
            Vec3 c = from.lerp(to,i*.65).add(0,.06,0);
            double r = s*(1-.22*i);
            ring(c,X,Z,r,48,0,gold,.85);
            for (int sign=-1;sign<=1;sign+=2) {
                Vec3 side = radial(X,Z,phase+.04*age,sign);
                for (int j=0;j<3;j++) {
                    Vec3 root = c.add(side.scale(r*(.76+.12*j)));
                    arcLine(root.add(0,r,0),side,Y,r,-.32-j*.19,-1.25+j*.19,
                            .033,j==0 ? WHITE : gold,.86);
                }
            }
            if (!compact) sparks(c,t,gold,WHITE);
        }
    }

    private void lightBlade(Vec3 tip, Vec3 dir, double length, int color) {
        Vec3 guard = tip.subtract(dir.scale(length));
        Vec3 side = perpendicular(dir).scale(.21*length);
        tube(guard,tip,.083*length,0,4,color,.52);
        line(guard.subtract(side),guard.add(side),.028,color,.95);
        line(guard.subtract(dir.scale(.21*length)),tip,.019,WHITE,.94);
    }

    private void fracture() {
        opacity = smooth(age/3)*smooth((18-age)/3);
        double flight = max(0,(age-6)/10);
        int gold = tint(0xFFE09C);
        for (int i=-2;i<=2;i++) {
            Vec3 start = from.add(right.scale(.86*i*s)).add(0,(2.16-.24*i*i)*s,0);
            Vec3 dir = to.subtract(start).normalize();
            Vec3 tip = start.lerp(to,flight*flight);
            if (age<6) {
                Vec3 u = perpendicular(dir);
                ring(start,u,dir.cross(u),.23*s,16,phase,gold,.65);
            } else {
                ribbon(start,tip,0,.097,gold,0,.82);
                line(start,tip,.014,WHITE,.68);
            }
            lightBlade(tip,dir,1.26*s,gold);
        }
        if (age>=16) {
            star(to,right,up,1.35*s,phase,gold);
            if (!compact) sparks(to,(age-16)/2,WHITE,gold);
        }
    }

    private static Vec3 cubic(Vec3 a, Vec3 b, Vec3 c, Vec3 d, double u) {
        double m = 1 - u;
        return a.scale(m*m*m).add(b.scale(3*m*m*u)).add(c.scale(3*m*u*u)).add(d.scale(u*u*u));
    }

    // Two C1-continuous 3D cubic Beziers: sweeps out in a random 3D plane, pierces through target,
    // overshoots and loops back along an independently skewed 3D return arc with optional swirl.
    private Vec3 bladePath(double q, Vec3 p1, Vec3 p2, Vec3 q1, Vec3 q2, Vec3 q3,
                           double waveAngle, double waveAmp) {
        q = max(0, min(1, q));
        Vec3 pos = q <= .5
                ? cubic(from, p1, p2, to, q * 2)
                : cubic(to, q1, q2, q3, (q - .5) * 2);
        if (waveAmp > 0) {
            pos = pos.add(radial(right, up, waveAngle + q * PI, waveAmp * sin(q * TAU)));
        }
        return pos;
    }

    private void ethereal() {
        opacity = smooth((1-t)*10);
        var rng = new java.util.Random(p.seed * 0x9E3779B97F4A7C15L ^ 0x517CC1B727220A95L);
        double dist = from.distanceTo(to);
        double reach = max(2.2 * s, dist);
        double outRadius = s * (1.05 + rng.nextDouble() * 1.45) + dist * (0.14 + rng.nextDouble() * 0.22);
        double turnSign = rng.nextBoolean() ? 1 : -1;
        double retAngle = phase + turnSign * (PI * (0.55 + rng.nextDouble() * 0.9));
        double retRadius = s * (1.15 + rng.nextDouble() * 1.55) + dist * (0.16 + rng.nextDouble() * 0.24);
        double strikeSkew = phase + turnSign * (0.35 + rng.nextDouble() * 0.95);
        double pullBack = (-0.18 + rng.nextDouble() * 0.48) * reach;

        Vec3 outBend = radial(right, up, phase, outRadius);
        Vec3 retBend = radial(right, up, retAngle, retRadius);
        Vec3 strikeVel = axis.scale(reach * (0.85 + rng.nextDouble() * 0.55))
                .add(radial(right, up, strikeSkew, outRadius * (0.55 + rng.nextDouble() * 0.65)));
        double overshoot = 0.95 + rng.nextDouble() * 0.65;

        Vec3 p1 = from.add(outBend).add(axis.scale(pullBack));
        Vec3 p2 = to.subtract(strikeVel.scale(1. / 3));
        Vec3 q1 = to.add(strikeVel.scale(overshoot / 3));
        Vec3 q2 = from.lerp(to, 0.18 + rng.nextDouble() * 0.42).add(retBend);
        Vec3 q3 = from.add(radial(right, up, retAngle + turnSign * 0.5, s * (0.3 + rng.nextDouble() * 0.55)));
        double waveAngle = rng.nextDouble() * TAU;
        double waveAmp = rng.nextDouble() < 0.55 ? s * (0.24 + rng.nextDouble() * 0.42) : 0;

        int[] prism = {0x55F5FF, 0xFF82DF, 0xFFE678, 0x7CFFCB, 0xB894FF, 0xFF9678};
        int i0 = rng.nextInt(prism.length);
        int i1 = (i0 + 1 + rng.nextInt(prism.length - 1)) % prism.length;
        int c0 = tint(prism[i0]), c1 = tint(prism[i1]);

        Vec3 head = bladePath(t, p1, p2, q1, q2, q3, waveAngle, waveAmp), last = head;
        int n = compact ? 9 : 20;
        for (int i=1;i<=n;i++) {
            double u = (double)i/n, k = 1-u+1./n;
            Vec3 next = bladePath(t-min(t,.34)*u, p1, p2, q1, q2, q3, waveAngle, waveAmp);
            ribbon(last,next,.125*k,.125*(1-u),mix(c0,c1,u),.74*k,.74*(1-u));
            if (!compact) line(last,next,.018,WHITE,.7*k);
            last = next;
        }
        Vec3 delta = bladePath(min(1,t+.002), p1, p2, q1, q2, q3, waveAngle, waveAmp)
                .subtract(bladePath(max(0,t-.002), p1, p2, q1, q2, q3, waveAngle, waveAmp));
        Vec3 dir = delta.lengthSqr() > 1e-8 ? delta.normalize() : axis;
        lightBlade(head,dir,1.08*s,mix(c0,c1,t));
        if (t >= 0.46 && t <= 0.66) {
            double flash = sin((t - 0.46) / 0.20 * PI);
            star(to, right, up, s * (0.42 + 0.35 * flash), phase + t * 4, mix(c0, WHITE, 0.45));
        }
    }

    private void draw() {
        Vec3 focus = from;
        switch (p.fxType) {
            case FX_STARFALL_METEOR -> {
                focus = from.lerp(to,t*t);
                meteor(focus);
                if (t>=1) return;
            }
            case FX_SPIRIT_TREE -> tree();
            case FX_SPIRIT_PULSE -> pulse();
            case FX_PRISM_BEAM -> prism();
            case FX_BIT_FUNNEL_SPAWN -> funnel();
            case FX_BIT_FUNNEL_LASER -> {
                laser();
                focus = to;
            }
            case FX_CHAIN_RELAY -> {
                focus = arc(t);
                relay(focus);
            }
            case FX_METRONOME_PULSE -> focus = metronome();
            case FX_SINGULARITY_COLLAPSE -> { collapse(); return; }
            case FX_DANDELION_SPORE -> focus = spore();
            case FX_FROST_CLUSTER -> frost();
            case FX_TESLA_ARC -> {
                tesla();
                focus = to;
            }
            case FX_OVERDRIVE_BURST -> burst();
            default -> { return; }
        }
        if (p.domainOrdinal >= 0 && p.domainOrdinal == p.inheritedDomainOrdinal) {
            double r = (.34+.04*sin(age*.4))*s;
            ring(focus,X,Z,r,24,phase,base,.5);
            for (int i=0; i<4; i++) {
                star(focus.add(radial(X,Z,age*.14+i*PI/2,r)),X,Z,.09*s,age*.14,WHITE);
            }
        }
    }

    private void meteor(Vec3 head) {
        if (t < 1) {
            double spin = phase+age*.42;
            Vec3 side = radial(X,Z,spin,1);
            star(head,side,Y,.62*s,spin,base);
            star(head,radial(X,Z,spin+PI/2,1),Y,.56*s,-spin,rim);
            Vec3 last = head;
            int segments = compact ? 6 : 12;
            for (int i=1; i<=segments; i++) {
                double u = (double)i/segments, k = max(0,t-.48*u);
                Vec3 next = from.lerp(to,k*k);
                double a = 1-u+1./segments, b = 1-u;
                ribbon(last,next,.15*a,.15*b,rim,.56*a,.56*b);
                ribbon(last,next,.045*a,.045*b,base,.92*a,.92*b);
                if (!compact && i%3 == 0) {
                    int dust = p.inheritedDomainOrdinal == ChordDomain.BOTANIC.ordinal() ? 0xFFB7D5 : rim;
                    gem(next.add(radial(right,up,spin+i,.23*s)),.04*s,.09*s,spin,dust,dust);
                }
                last = next;
            }
            return;
        }
        starSplash(to,(age-p.durationTicks)/12,2.2*s,0xFFE3A3);
    }

    private void starSplash(Vec3 impact, double q, double radius, int tint) {
        Vec3 c = impact.add(0,.045,0), x = screenX(), y = screenY();
        opacity = smooth((1-q)*1.55);
        double r = radius*(1-pow(1-q,3));
        Vec3 prev = c.add(X.scale(r));
        for (int i=1;i<=72;i++) {
            Vec3 next = c.add(radial(X,Z,TAU*i/72,r));
            line(prev,next,.008/s,tint,.52*(1-q));
            prev = next;
        }
        int n = 5+(p.seed&3);
        for (int i=0;i<n;i++) {
            double a = phase+i*TAU/n+.19*sin(i*43);
            int hue = p.fxType==FX_STARFALL_METEOR && i%2==0 ? 0xDCC1FF : tint;
            Vec3 drift = radial(X,Z,a,radius*(.64+.22*cos(i*17)));
            double lift = min(1.65,radius*.62)*(3.5+sin(i*23));
            Vec3 last = null;
            for (int j=0;j<=10;j++) {
                double u = max(0,q-j*.024), k = 1-j*.1;
                Vec3 v = c.add(drift.scale(u)).add(0,lift*u*(1-u),0);
                if (last==null) {
                    star(v,x,y,.105+.022*cos(i),a+q*3,hue);
                    star(v,x,y,.052,a+q*3+PI/4,WHITE);
                } else ribbon(last,v,.012*(k+.1)/s,.012*k/s,hue,.66*(k+.1),.66*k);
                if (u==0) break;
                last = v;
            }
        }
    }

    private void tree() {
        double k = min(1,age/10)-1;
        double size = s*(1+2.70158*k*k*k+1.70158*k*k);
        opacity = min(1,(p.durationTicks-age)/14);
        Vec3 root = from.add(0,.045,0);
        double wind = .09*sin(phase+age*.11);
        Vec3 bend = root.add(-.14*size,1.03*size,.08*size);
        Vec3 fork = root.add((.12+wind)*size,1.86*size,0);
        Vec3 crown = root.add(wind*size,(2.96+.04*sin(age*.14))*size,wind*.5*size);
        tube(root,bend,.21*size,.125*size,6,base,.23);
        tube(bend,fork,.125*size,.095*size,6,base,.22);
        tube(fork,crown,.095*size,.025*size,6,base,.19);
        gem(crown,.81*size,.86*size,phase,base,rim);
        for (int i=0; i<4; i++) {
            double angle = phase+i*PI/2+.16*sin(phase+i);
            Vec3 d = radial(X,Z,angle,size);
            Vec3 joint = fork.add(d.scale(.62)).add(0,(.13+.1*i)*size,0);
            Vec3 leaf = joint.add(d.scale(.33)).add(0,(.51+.19*(i%2))*size,0);
            tube(fork,joint,.072*size,.045*size,6,base,.18);
            tube(joint,leaf,.045*size,.01*size,6,base,.18);
            gem(leaf,.65*size,.57*size,angle+wind,base,rim);
            gem(leaf.lerp(crown,.4).add(0,.4*size,0),.065*size,.14*size,angle,rim,rim);
        }
        double a = phase+age*.025;
        ring(root,X,Z,1.57*size,48,a,base,.55);
        ring(root,X,Z,1.38*size,p.inheritedDomainOrdinal == ChordDomain.MECHA.ordinal() ? 6 : 48,-a,rim,.65);
        for (int i=0; i<12; i++) {
            Vec3 d = radial(X,Z,a+i*PI/6,size);
            line(root.add(d.scale(1.46)),root.add(d.scale(1.65)),.022,rim,.78);
            double fall = (i/12.+age*.019)%1;
            Vec3 petal = root.add(radial(X,Z,phase+i*2.4+fall*2.7,(.64+fall)*size))
                    .add(0,3.1*(1-fall)*size,0);
            gem(petal,.055*size,.105*size,a+i,rim,rim);
            line(petal,petal.add(0,.065*size,0),.015,rim,.85);
        }
    }

    private void pulse() {
        opacity = 1-t*t;
        double r = s*4.8*(2*t-t*t);
        ring(from,X,Z,r,48,phase,base,.62);
        ring(from,X,new Vec3(0,.28,.96),r*.84,40,-phase,rim,.74);
        for (int i=0; i<12; i++) {
            Vec3 v = from.add(radial(X,Z,phase+i*PI/6+t*.31,r*.88)).add(0,sin(i*4)*r*.33,0);
            star(v,radial(X,Z,phase+i,1),Y,.15*s,t+i,rim);
        }
    }

    private void prism() {
        opacity = min(1,(1-t)*3);
        double a = phase+age*.45;
        gem(from,.31*s,.51*s,a,base,rim);
        int hue = net.minecraft.util.Mth.hsvToRgb((float)(.67+.15*sin(a)),.56f,1);
        tube(from,to,.086*s,.066*s,8,rim,.17);
        line(from,to,.046,hue,.65);
        line(from,to,.014,WHITE,1);
        for (int i=0; i<3; i++) {
            Vec3 d = radial(right,up,a*.48+i*TAU/3,s*(.25+.42*t));
            Vec3 tip = to.add(d);
            ribbon(to,tip,.105,0,i==0 ? base : rim,.9,.33);
            line(to,tip,.009,WHITE,.87);
        }
    }

    private void funnel() {
        double open = min(1,min(age/8,(p.durationTicks-age)/10));
        opacity = open;
        double a = phase+age*.04;
        Vec3 c = from.add(0,.055*s*sin(age*.18),0);
        Vec3 nose = c.add(axis.scale(.29*s)), back = c.subtract(axis.scale(.24*s));
        tube(back,nose,.165*s,.096*s,6,base,.34);
        line(back,nose,.055,WHITE,.95);
        star(nose,right,up,.17*s,a,base);
        for (int sign=-1; sign<=1; sign+=2) {
            Vec3 wing = right.scale(sign*s*open);
            Vec3 tip = back.add(wing.scale(.86)).add(up.scale(.36*s)).subtract(axis.scale(.27*s));
            Vec3 heel = back.add(wing.scale(.32)).subtract(up.scale(.17*s));
            tri(nose,tip,heel,base,.32);
            line(nose,tip,.018,WHITE,.77);
            line(heel,tip,.024,rim,.91);
            line(heel.lerp(nose,.33),tip.lerp(nose,.19),.011,base,.88);
        }
        ring(c,right,up,.45*s,6,a,base,.66);
        ring(c,right,up,.52*s,6,-a,rim,.57);
        for (int i=0; i<6; i++) {
            Vec3 d = radial(right,up,a+i*PI/3,s);
            line(c.add(d.scale(.42)),c.add(d.scale(.49)),.016,0xFFB347,.9);
        }
    }

    private void laser() {
        if (age < 2) {
            line(from,to,.007,base,.74);
            return;
        }
        double u = (age-2)/max(1,p.durationTicks-2);
        opacity = 1-u;
        double w = s*opacity*opacity;
        tube(from,to,.15*w,.12*w,8,rim,.24);
        line(from,to,.086*opacity,base,.73);
        line(from,to,.031*opacity,WHITE,1);
        ring(to,right,up,s*(.15+.89*sqrt(u)),32,0,rim,.83);
        for (int i=0; i<4; i++) {
            Vec3 d = radial(right,up,i*PI/2,s);
            line(to.add(d.scale(.12)),to.add(d.scale(.46)),.017,WHITE,.94);
        }
    }

    private Vec3 arc(double u) {
        return from.lerp(to,u).add(0,4*u*(1-u)*s*(.48+.035*sin(age*1.5)),0);
    }

    private void relay(Vec3 bead) {
        opacity = min(1,(1-t)*4);
        Vec3 last = from;
        for (int i=1; i<=10; i++) {
            Vec3 next = arc(i*.1);
            line(last,next,.009,i<=5 ? rim : base,.64);
            last = next;
        }
        gem(bead,.07*s,.09*s,phase+age,WHITE,rim);
        star(bead,X,Y,.13*s,age*.3,rim);
    }

    private Vec3 metronome() {
        opacity = min(1,4*(1-t));
        Vec3 pivot = from.add(0,1.35*s,0);
        Vec3 side = new Vec3(-pivot.z,0,pivot.x).normalize();
        if (side.lengthSqr() == 0) side = X;
        Vec3 last = pivot.add(side.scale(-.94*s));
        for (int i=0; i<=24; i++) {
            Vec3 d = radial(side,Y,PI+i*PI/24,s);
            Vec3 mark = pivot.add(d.scale(.94));
            if (i>0) line(last,mark,.009,base,.57);
            if (i%2 == 0) line(mark,pivot.add(d.scale(i%6==0 ? 1.09 : 1.01)),.014,rim,.87);
            last = mark;
        }
        star(pivot,side,Y,.13*s,0,rim);
        Vec3 bob = pivot;
        for (int i=0; i<=9; i++) {
            double angle = -PI/2-1.14*cos(PI*max(0,t-i*.024));
            Vec3 tip = pivot.add(radial(side,Y,angle,.84*s));
            if (i==0) {
                bob = tip;
                line(pivot,bob,.018,base,.96);
                gem(bob,.15*s,.21*s,age*.3,0xFFC45E,rim);
                star(bob,side,Y,.11*s,angle,WHITE);
            } else ribbon(last,tip,.05,.035,rim,.6-.06*i,.54-.06*i);
            last = tip;
        }
        ring(from.add(0,.045,0),X,Z,(.22+1.6*t)*s,32,phase,base,.62);
        return bob;
    }

    private void hourglass(boolean ink) {
        opacity = smooth(5*(1-t));
        Vec3 c = from.add(0,(.86+.05*sin(age*.2))*s,0);
        double spin = phase-age*.052;
        Vec3 x = radial(X,Z,spin,1.12*s), y = Y.scale(1.12*s), z = x.cross(Y);
        var model = ChordObjMeshRegistry.get().hourglass();
        if (ink) {
            if (model != null) {
                mesh(model,"frame",c,x,y,z,0xFFC875,1,false);
                mesh(model,"sand",c,x,y,z,HONEY,1,true);
                mesh(model,"glass",c,x,y,z,0xC4F6FF,.29,false);
            }
            return;
        }
        if (model != null) mesh(model,"sand",c,x,y,z,0xFFB642,.44,true);
        else for (int sign : new int[]{-1,1}) tube(c,c.add(0,.52*s*sign,0),.025*s,.32*s,32,0xCAFAFF,.23);
        ring(c,X,Z,.69*s,96,spin,0xFFE4A6,.48);
        for (int i=0;i<12;i++) {
            Vec3 d = radial(X,Z,spin+i*PI/6,s);
            line(c.add(d.scale(.66)),c.add(d.scale(i%3==0?.81:.73)),.009,HONEY,.84);
            if (i%3==0) flash(c.add(d.scale(.69)),.053*s,WHITE);
        }
    }

    private boolean overlay;

    private void well(boolean inner) {
        // Server dispatches collapse at tick 26 despite the 30-tick well lifetime.
        double q = age/26;
        if (q>=1) return;
        double pull = pow(max(0,(q-.7)/.28),3);
        double size = s*(1-pull);
        if (inner) {
            if (pull>=1) flash(from,.15*s,0xDAB8FF);
            else {
                Vec3 x = screenX(), y = screenY();
                ring(from,x,y,.27*size,64,phase,0x984CFF,.86);
                ring(from,x,y,.22*size,64,phase,0xEBDFFF,.91);
                flash(from.add(radial(x,y,age*.33,.27*size)),.064*size,WHITE);
            }
            return;
        }
        if (pull>=1) return;
        for (int i=0;i<2;i++) {
            double a = phase+(age+pull*5)*(i==0?.32:-.24);
            Vec3 tilt = radial(X,Z,a+PI/2,.8).add(0,i==0?.6:-.6,0);
            ring(from,radial(X,Z,a,1),tilt,(.66+i*.29)*size,72,a,i==0?VIOLET:0xEBDFFF,.68);
        }
        for (int i=0;i<9;i++) {
            Vec3 last = from;
            for (int j=0;j<=6;j++) {
                double u = ((i*.37+2-q*1.9)%1)*.72+j*.046;
                Vec3 point = from.add(radial(X,Z,phase+i*TAU/9+age*.16-u*3,(.25+u*1.7)*size))
                        .add(0,sin(i*4)*u*.62*size,0);
                if (j>0) ribbon(last,point,.015,.009,i%2==0?VIOLET:WHITE,(7-j)*.12,(6-j)*.12);
                last = point;
            }
        }
    }

    private void collapse() {
        opacity = 1-smooth(t);
        ring(from,X,new Vec3(0,.26,.966),s*(.03+2.05*sqrt(t)),96,phase,0xDFBCFF,1);
    }

    private Vec3 spore() {
        double bloom = max(0,(age-p.durationTicks)/8);
        opacity = 1-bloom*bloom;
        double wind = sin(t*PI)*s;
        Vec3 c = from.lerp(to,t).add(radial(X,Z,phase+t*4,.26*wind)).add(0,1.16*wind,0);
        gem(c,.115*s,.18*s,phase+age*.12,base,rim);
        star(c,X,Y,.13*s,age*.1,base);
        for (int i=0; i<8; i++) {
            double a = phase+i*PI/4+age*.073;
            Vec3 d = radial(X,Z,a,1);
            Vec3 tip = c.add(d.scale((.29+bloom*.67)*s))
                    .add(0,(.22+.12*sin(a*3)+bloom*(.62+.23*cos(i)))*s,0);
            ribbon(c,tip,.009,.005,base,.71*(1-bloom),.45*(1-bloom));
            star(tip,d,Y,(.073+.038*bloom)*s,a,rim);
            if (bloom>0) gem(tip,.052*s,.096*s,a,rim,WHITE);
        }
        return c;
    }

    private void frost() {
        double melt = max(0,(t-.56)/.44);
        double grow = min(1,age/3);
        Vec3 root = from.add(0,.04,0);
        opacity = 1-melt;
        ring(root,X,Z,1.29*s*grow,6,phase+t,base,.58);
        for (int i=0; i<6; i++) {
            double angle = phase+t+i*PI/3;
            Vec3 d = radial(X,Z,angle,1);
            Vec3 joint = root.add(d.scale(.91*s*grow));
            line(root,root.add(d.scale(1.44*s*grow)),.012,rim,.71);
            for (int sign=-1; sign<=1; sign+=2)
                line(joint,joint.add(radial(X,Z,angle+sign*.89,.34*s*grow)),.011,base,.72);
        }
        for (int i=0; i<7; i++) {
            double angle = phase+i*PI/3;
            Vec3 d = radial(X,Z,angle,s);
            Vec3 foot = root.add(d.scale(i==6?0:.43));
            Vec3 tip = foot.add(d.scale(i==6?.08:.45+.12*cos(i)))
                    .add(0,s*grow*(i==6?1.84:1+.35*sin(i*4)),0);
            opacity = 1-melt;
            Vec3 last = foot.add(d.scale(.23));
            for (int j=1; j<=4; j++) {
                Vec3 next = foot.add(radial(X,Z,angle+j*PI/2,.23*s));
                tri(last,next,tip,j%2==0?base:0x558DEE,.16+.05*j);
                line(last,tip,.009,j%2==0?WHITE:rim,.69);
                last = next;
            }
            if (melt>0) {
                opacity = sin(PI*melt);
                Vec3 chip = tip.add(d.scale(.6*melt)).add(0,melt*.52*s,0);
                gem(chip,.08*s,.15*s,angle+age*.28,rim,WHITE);
                star(chip,d.normalize(),Y,.08*s,angle,WHITE);
            }
        }
    }

    private void tesla() {
        opacity = min(1,3*(1-t));
        var random = new java.util.Random(p.seed+0x9E3779B9L*(long)(age/2));
        Vec3 last = from;
        double jitter = min(.29*s,from.distanceTo(to)*.11);
        for (int i=1; i<=8; i++) {
            Vec3 point = i==8 ? to : from.lerp(to,i/8.).add(
                    radial(right,up,random.nextDouble()*TAU,jitter*(.35+.65*random.nextDouble())));
            line(last,point,.069,base,.36);
            line(last,point,.019,WHITE,.96);
            last = point;
        }
        for (int i=0; i<2; i++) {
            last = from;
            for (int j=1; j<=24; j++) {
                double q = j/24.;
                Vec3 point = from.lerp(to,q).add(radial(right,up,phase+age*.45+i*PI+q*TAU*2,
                        jitter*sin(PI*q)));
                line(last,point,.012,i==0?base:rim,.77);
                last = point;
            }
        }
        for (int i=0; i<5; i++) {
            Vec3 d = radial(right,up,phase+i*TAU/5,1);
            Vec3 spark = to.add(d.scale((.12+.53*t)*s));
            star(spark,d,axis,.16*s,0,rim);
            gem(spark,.058*s,.13*s,age,base,rim);
        }
    }

    private void burst() {
        opacity = min(1,(1-t)*3);
        for (int i=0; i<4; i++) {
            double a = phase+i*PI/4+t*1.7;
            Vec3 c = from.add(0,(1.44*t-.62+.12*i)*s,0);
            Vec3 tilt = radial(X,Z,a+PI/2,.8).add(0,i%2==0?.6:-.6,0);
            ring(c,radial(X,Z,a,1),tilt,(.21+sqrt(t)*(1.1+.14*i))*s,36,a,i%2==0?base:rim,.71);
        }
        for (int i=0; i<12; i++) {
            double a = phase+i*PI/6+t;
            Vec3 point = from.add(radial(X,Z,a,s*(.56+.72*t+.15*cos(i*4))))
                    .add(0,s*(t*(1.62+i%4*.31)-.78),0);
            star(point,radial(X,Z,a+PI/2,1),Y,.092*s,0,i%3==0?rim:base);
        }
    }

    private static final int INK = 0x101421;

    private static double smooth(double x) {
        x = max(0,min(1,x));
        return x*x*(3-2*x);
    }

    private static int mix(int a, int b, double q) {
        int result = 0;
        for (int shift=0;shift<=16;shift+=8) {
            int x = (a>>shift)&255, y = (b>>shift)&255;
            result |= (int)round(x+(y-x)*q)<<shift;
        }
        return result;
    }

    private static int avatarEdge(S2CChordFxPacket packet) {
        return packet.inheritedColor < 0 ? 0xffc45e : mix(0xffc45e,packet.inheritedColor,.5);
    }

    private void arcLine(Vec3 c, Vec3 u, Vec3 v, double r, double start, double span,
                         double width, int color, double alpha) {
        int n = max(3,(int)ceil(abs(span)*10));
        Vec3 a = c.add(radial(u,v,start,r));
        for (int i=1;i<=n;i++) {
            Vec3 b = c.add(radial(u,v,start+span*i/n,r));
            ribbon(a,b,width,width,color,alpha*(i-1)/n,alpha*i/n);
            a = b;
        }
    }

    private void slash(boolean ink) {
        opacity = smooth((1-t)*4);
        Vec3 c = inkAnchor(), side = radial(right,up,phase,1);
        int gold = tint(0xffdf95);
        Vec3 last = null, inner = null;
        for (int i=0;i<=40;i++) {
            double k = i/40., a = (k-.5)*2.65, w = sin(PI*k);
            Vec3 edge = c.add(side.scale(1.6*s*sin(a))).add(axis.scale(s*(cos(a)-1)));
            Vec3 back = edge.subtract(axis.scale(w*s*(.32+.055*sin(i*4))));
            if (i>0 && ink) {
                double alpha = .74+.19*sin(i*1.8);
                tri(last,edge,back,INK,alpha);
                if (i%7!=2) tri(last,inner,back,INK,alpha);
                if (i%5<3) line(inner.subtract(axis.scale(.07*s)),back.subtract(axis.scale(.07*s)),.025,INK,.52);
            } else if (i>0) {
                line(last,edge,.013,gold,.62+.34*cos(i*.45-age));
                if (i%8==3) star(edge.subtract(axis.scale(.24*s*t)),side,axis,.064*s,phase,gold);
            }
            last=edge;
            inner=back;
        }
        if (ink) for (int i=1;i<=7;i++) {
            Vec3 drop = last.subtract(axis.scale(s*(.1*i+.44*t))).add(side.scale(.17*s*sin(i*5)));
            ribbon(drop,drop.subtract(axis.scale(.14*s)),.048,0,INK,.9,.24);
        }
    }

    private void bagua(Vec3 c, double r, double spin, int color, double alpha) {
        for (int i=0;i<8;i++) {
            Vec3 n = radial(X,Z,spin+i*PI/4,1), d = n.cross(Y);
            for (int row=0;row<3;row++) {
                Vec3 mid = c.add(n.scale(r*(.82+.055*row)));
                double gap = (i & (1<<row))==0 ? .035 : 0;
                for (int sign=-1;sign<=1;sign+=2)
                    line(mid.add(d.scale(sign*r*gap)),mid.add(d.scale(sign*r*.14)),.016,color,alpha);
            }
        }
    }

    private void swords(boolean ink) {
        if ((p.seed & 0x80000000)!=0) {
            int index = (p.seed>>>16)&255;
            double fall = 4.3+.55*sin(phase+index*2.4);
            double hit = max(0,age-fall), q = min(1,age/fall);
            opacity = smooth(age*2)*smooth((1-t)*2.8);
            Vec3 tip = to.lerp(from,q*q);
            Vec3 side = radial(right,up,phase+index,1);
            Vec3 hilt = tip.add(axis.scale(1.38*s)).add(side.scale(.09*s*sin(hit*6)*exp(-hit)));
            Vec3 guard = side.scale(.21*s);
            int hue = ink ? INK : 0x98FFF5;
            ribbon(hilt,tip,ink?.112:.078,0,hue,.78,1);
            line(hilt.subtract(guard),hilt.add(guard),ink?.043:.024,ink?INK:HONEY,1);
            line(hilt,hilt.add(axis.scale(.28*s)),.023,hue,1);
            if (!ink) {
                line(tip,hilt,.012,WHITE,.9);
                if (hit>0) flash(tip,.26*s*exp(-hit),HONEY);
            }
            return;
        }
        if ((p.seed & 0x40000000)==0) return;
        opacity = smooth(t*9)*smooth((1-t)*8);
        double spin = phase+age*.021, r = 2.45*s;
        int gold = tint(0xffd37d);
        if (ink) {
            arcLine(to,X,Z,.88*r,spin,TAU,.22,INK,.76);
            arcLine(to,X,Z,.88*r,spin+PI,TAU,.22,INK,.62);
        } else {
            ring(to,X,Z,r,56,spin,gold,.54);
            ring(to,X,Z,.74*r,48,spin,gold,.46);
            bagua(to,r,spin,gold,.82);
        }
    }

    // Slice both fish along the same S curve. Leave a hole for the dark eye
    // since additive light cannot be darkened by painting black over it.
    private void taiji(boolean ink) {
        opacity = smooth(age/7)*smooth((p.durationTicks-age)/9);
        Vec3 c = from.add(0,.06,0);
        double spin = -age*.018+phase, r = s*.69;
        Vec3 u = radial(X,Z,spin,r), v = u.cross(Y);
        int gold = tint(0xffde91);
        for (int i=0;i<80;i++) {
            double y = (i-40)/40., z = y+.025;
            double a = sqrt(max(0,1-y*y)), b = sqrt(max(0,1-z*z));
            double m = copySign(sqrt(max(0,.25-pow(abs(y)-.5,2))),y);
            double n = copySign(sqrt(max(0,.25-pow(abs(z)-.5,2))),z);
            Vec3 l = c.add(v.scale(y)), h = c.add(v.scale(z));
            if (ink) {
                strip(l,h,u,-a,-b,m,n,INK,.84);
            } else {
                double e = sqrt(max(0,.011-pow(y+.5,2))), f = sqrt(max(0,.011-pow(z+.5,2)));
                if (e+f>0) {
                    strip(l,h,u,m,n,-e,-f,WHITE,.48);
                    strip(l,h,u,e,f,a,b,WHITE,.48);
                } else strip(l,h,u,m,n,a,b,WHITE,.48);
            }
        }
        Vec3 eye = c.add(v.scale(ink ? -.5 : .5));
        for (int i=0;i<20;i++)
            tri(eye,eye.add(radial(u,v,i*PI/10,.106)),eye.add(radial(u,v,(i+1)*PI/10,.106)),ink?INK:WHITE,.95);
        bagua(c,s,-spin,ink?INK:gold,ink?.94:.45);
        if (ink) arcLine(c,X,Z,.76*s,spin,PI,.04,INK,.88);
        else {
            ring(c,X,Z,s,64,spin,gold,.45);
            arcLine(c,X,Z,.96*s,spin*3,PI,.021,gold,.95);
        }
    }

    private void strip(Vec3 l, Vec3 h, Vec3 u, double a, double b, double x, double y, int color, double alpha) {
        Vec3 p0=l.add(u.scale(a)), p1=h.add(u.scale(b)), p2=h.add(u.scale(y)), p3=l.add(u.scale(x));
        tri(p0,p1,p2,color,alpha);
        tri(p0,p2,p3,color,alpha);
    }

    private void avatar(float partial) {
        var mc = Minecraft.getInstance();
        var entity = mc.level.getEntity(p.seed);
        Vec3 feet = entity == null ? from : entity.getPosition(partial).subtract(new Vec3(p.x,p.y,p.z)).add(from);
        double spin = age*.039+phase;
        int gold = rim;
        if (mc.player != null && mc.player.getId()==p.seed && mc.options.getCameraType().isFirstPerson()) {
            for (int i=0;i<2;i++)
                arcLine(feet.add(0,.07,0),X,Z,.93,spin+i*PI,2.3,.01,gold,.24);
            return;
        }
        double yaw = entity instanceof net.minecraft.world.entity.LivingEntity body
                ? toRadians(net.minecraft.util.Mth.rotLerp(partial,body.yBodyRotO,body.yBodyRot))
                : atan2(-p.toX,p.toZ);
        Vec3 side = radial(X,Z,yaw,1), back = Y.cross(side);
        Vec3 c = feet.add(back.scale(.48*s)).add(0,1.65+.055*sin(spin*2),0);
        for (int sign : new int[]{-1,1}) {
            double r = (1.02+.12*sign)*s;
            ring(c,side,Y,r,48,spin*sign,gold,.29);
            for (int i=0;i<4;i++)
                arcLine(c,side,Y,r,spin*sign+i*PI/2,1.08,.022,base,.88);
            Vec3 out = side.scale(sign*s);
            Vec3 shoulder = c.add(out.scale(.65)).subtract(back.scale(.31*s));
            Vec3 peak = shoulder.add(out.scale(.37)).add(0,.34*s,0);
            Vec3 low = shoulder.add(out.scale(.13)).add(0,-.43*s,0);
            line(shoulder,peak,.024,base,.84);
            ribbon(peak,low,.064,0,gold,.8,.21);
            line(low,shoulder,.012,gold,.58);
            for (int i=0;i<5;i++) {
                Vec3 root = c.add(out.scale(.85)).add(0,-.13*i*s,0);
                Vec3 bend = root.add(out.scale(.53)).add(back.scale(.23*s));
                Vec3 tip = bend.add(out.scale(1.12-.16*i)).add(0,s*(1.18-.34*i+.09*sin(spin)),0);
                ribbon(root,bend,0,.048,base,.05,.53);
                ribbon(bend,tip,.048,0,gold,.53,.17);
            }
        }
    }

    private void cleave() {
        double q = smooth(t/.61), k = smooth((t-.61)/.39);
        Vec3 start = from.lerp(to,.13);
        Vec3 end = to.add(Y.scale(4*s*(1-q))).add(right.scale(2*s*cos(phase)*(1-q)));
        Vec3 mid = start.lerp(end,.62);
        ribbon(start,mid,.062,.32,base,.12,.4*(1-k));
        ribbon(mid,end,.32,0,base,.4*(1-k),.12);
        line(start,end,.038,tint(0xffd07a),.96*(1-k));
        opacity = 1-k;
        if (t>=.61) star(to,right,up,s*(.65+k),0,tint(0xffde92));
    }

    private void crystal(Vec3 c, double r, int color) {
        for (int i=-2;i<2;i++) {
            double a=i*PI/4, b=a+PI/4;
            Vec3 l=c.add(Y.scale(r*sin(a))), h=c.add(Y.scale(r*sin(b)));
            for (int j=0;j<8;j++) {
                double angle=phase+age*.09+j*PI/4+i*.22;
                Vec3 u=radial(X,Z,angle,r*cos(a)), v=radial(X,Z,angle+.22,r*cos(b));
                Vec3 x=radial(X,Z,angle+PI/4,r*cos(a)), y=radial(X,Z,angle+.22+PI/4,r*cos(b));
                tri(l.add(u),l.add(x),h.add(v),color,.13+.09*sin(angle+i));
                tri(h.add(v),h.add(y),l.add(x),base,.11);
                line(l.add(u),h.add(v),.006,color,.33);
            }
        }
        gem(c,.49*r,.73*r,phase-age*.11,base,WHITE);
    }

    private void cut() {
        double split = min(p.durationTicks-1,ChordConfig.dimensionCutDelayTicks());
        if (age>=split) {
            iceBurst(from,(age-split)/(p.durationTicks-split),1.55);
            return;
        }
        boolean white = age>=split-.56;
        for (int i=0;i<7;i++) {
            double dt = age-i*(split-.65)/7;
            if (dt<0) break;
            Vec3 d = radial(screenX(),screenY(),phase+i*2.4,1);
            Vec3 c = from.add(radial(X,Z,i*5,.53*s)).add(0,.46*s*sin(i*7),0);
            Vec3 span = d.scale(s*(1.65+.41*sin(i)));
            int color = white ? WHITE : i%2==0 ? 0x4194FF : 0x82E7FF;
            for (int sign=-1;sign<=1;sign+=2) {
                Vec3 tip = c.add(span.scale(sign));
                ribbon(c,tip,white?.045:.016,0,color,white?1:.75+.25*exp(-dt),0);
                ribbon(c,tip,.069,0,white?WHITE:0x184FFF,.12+.33*exp(-dt*3),0);
            }
        }
    }

    private void iceBurst(Vec3 center,double q,double spread) {
        double saved = opacity;
        opacity *= 1-smooth(q);
        Vec3 x = screenX(), y = screenY();
        boolean wave = p.fxType==FX_GLACIER_SURGE;
        for (int i=0;i<(compact?12:23);i++) {
            double a = phase+i*2.4, spin = a+q*(5+3*cos(i));
            Vec3 d = radial(X,Z,a,s*spread*(.67+.32*sin(14*i))*(1-exp(-4*q)));
            Vec3 c = center.add(d).add(0,s*q*(1.36+1.42*sin(i*7)-2.38*q),0);
            Vec3 u = radial(x,y,spin,s*(.105+.051*cos(i)));
            Vec3 v = radial(x,y,spin+PI/2,.052*s*cos(spin*.83));
            Vec3 tip = c.add(u), tail = c.subtract(u.scale(.68));
            tri(tip,c.add(v),tail,0x58BEFF,.38);
            tri(tip,c.subtract(v),tail,0xC6F5FF,.55);
            line(tip,c.add(v),.006,0xD6FFFF,.56);
            flash(c.add(d.scale(.24)),s*(.034+.014*sin(i+age)),0xBDEFFF);
            if (wave && i%3==0) glow(center.add(d).add(0,-1.68,0),.57*s,0x9ADFFF,.12);
        }
        opacity = saved;
    }

    private void laserRing() {
        Vec3 c=from.lerp(to,t);
        double r=s*(.09+.91*smooth(t)), spin=phase+age*.13;
        opacity=smooth((1-t)*9);
        ring(c,right,up,r,56,spin,base,.82);
        ring(c,right,up,.77*r,48,-spin,rim,.51);
        for (int i=0;i<12;i++) {
            arcLine(c,right,up,.91*r,spin+i*PI/6,.29,.012,WHITE,.81);
            if (i%3==0) arcLine(c,right,up,.77*r,-spin+i*PI/6,.89,.021,rim,1);
        }
    }

    private Vec3 flight(double q, double height) {
        return from.lerp(to,q).add(0,4*q*(1-q)*height,0);
    }

    private void orb() {
        boolean small=p.fxType==FX_BURST_DROPLET;
        int color=tint(0xffce65);
        if (age>=p.durationTicks) {
            double q=(age-p.durationTicks)/7;
            opacity=1-smooth(q);
            Vec3 c=to.add(0,.063,0);
            double r=s*(small?.52:1.78)*sqrt(q);
            ring(c,X,Z,r,32,phase,color,.84);
            if (!small) ring(c,X,Z,.74*r,28,phase,base,.5);
            return;
        }
        double h=s*(small?.62:2.15), w=small?.102:.31;
        Vec3 c=flight(t,h);
        if (small) gem(c,w*s,w*s,phase+age*.17,base,color);
        else crystal(c,w*s,color);
        for (int i=1;i<=9;i++) {
            double q=max(0,t-i*.026), f=1-i/9.;
            Vec3 next=flight(q,h);
            ribbon(c,next,w*(f+1./9)*.55,w*f*.55,color,.56*(f+1./9),.56*f);
            if (q==0) break;
            c=next;
        }
    }
    private static final int[] SPECTRUM = {0xFF285B,0xFF8129,0xFFE343,0x46FF84,0x28E7FF,0x4862FF,0xC04BFF};
    private static final int[] JEWELS = {0xED204B,0x17C97E,0xFFBD32,0x63CDFF};
    private static final int[] METEORS = {0xFFE066,0xFF66B2,0xFF8C3B};
    private static final int[] CHORUS = {0x7DF9FF,0xFF70B6,0xFFE066,0x95FFAB,0xAB79FF};
    private static final int ICE_BLUE = 0x38C6FF, EMERALD = 0x4BF5A8;
    private static final ResourceLocation CAT = new ResourceLocation("chord","textures/fx/meow_star.png");
    private static final ResourceLocation BEAM = new ResourceLocation("chord","textures/fx/terra_beam_sword.png");
    private boolean itemRendered;
    private final boolean trailing;

    private Vec3 screenX() {
        return new Vec3(Minecraft.getInstance().gameRenderer.getMainCamera().getLeftVector()).scale(-1);
    }

    private Vec3 screenY() {
        return new Vec3(Minecraft.getInstance().gameRenderer.getMainCamera().getUpVector());
    }

    private void flash(Vec3 center, double r, int color) {
        star(center,screenX(),screenY(),r,.1*sin(age),color);
    }

    private void finale(boolean ink) {
        switch (p.fxType) {
            case FX_TRUE_EXCALIBUR_ARC, FX_TERRA_SLASH, FX_TERRA_SPIN,
                    FX_TERRA_CRESCENT, FX_HORSEMAN_SLASH -> sweep(ink);
            case FX_HORSEMAN_PUMPKIN, FX_FESTIVE_STAR, FX_FESTIVE_BAUBLE -> ornament(ink);
            case FX_MEOW_TRAIL -> rainbow(ink);
            case FX_TERRA_BEAM_SWORD -> {
                Vec3 c = from.lerp(to,t);
                Vec3 across = radial(right,up,.52+age*.14,1);
                opacity = .72;
                sprite(BEAM,c,across.scale(.91*s),axis.scale(.91*s),axis.cross(across).scale(.91*s/24));
                line(c.subtract(axis.scale(.4*s)),c.add(axis.scale(.72*s)),.018,WHITE,.94);
                dust(c,3*s,EMERALD);
            }
            case FX_STAR_WRATH_METEOR -> {
                int color = METEORS[Math.floorMod(p.seed,3)];
                Vec3 head = from.lerp(to,t*t), tail = from.lerp(to,max(0,t*t-.72));
                ribbon(head,tail,.61,0,color,.48,0);
                ribbon(head,tail,.21,0,WHITE,.95,0);
                for (int i=0;i<5;i++) ribbon(head,tail.add(radial(right,up,i*TAU/5,.43*s)),.046,0,color,.92,0);
                flash(head,1.36*s,color);
                star(head,screenX(),screenY(),.72*s,PI/4,WHITE);
                dust(head,6*s,color);
            }
            case FX_ZENITH_ORBIT -> orbitTrail();
            default -> finaleBurst();
        }
    }

    // Positive angle is toward the caster's right. Decreasing angles travel left.
    private void sweep(boolean ink) {
        boolean holy = p.fxType == FX_TRUE_EXCALIBUR_ARC;
        boolean spin = p.fxType == FX_TERRA_SPIN;
        boolean fire = p.fxType == FX_HORSEMAN_SLASH;
        boolean wave = p.fxType == FX_TERRA_CRESCENT;
        boolean reverse = p.fxType == FX_TERRA_SLASH && (p.seed & 1) != 0;
        double q = wave ? max(0,(age-3)/(p.durationTicks-3.0)) : t;
        double radius = holy || spin ? s : wave ? 2.45*s : fire ? 2.25*s : from.distanceTo(to);
        Vec3 wing = spin ? X : radial(right,up,holy || fire ? 0 : reverse ? .32 : -.32,1);
        Vec3 forward = spin ? Z : axis;
        Vec3 head = from.lerp(to,q);
        if (wave && age < 3) {
            if (!ink) for (int i=0;i<3;i++) {
                Vec3 d = radial(right,up,i*TAU/3+age*.48,1.6*s);
                Vec3 tip = from.add(axis.scale(.52*s)).add(d.scale(1-smooth(age/3)));
                ribbon(tip,tip.add(d.scale(.56)),.12,0,i==1?ICE_BLUE:EMERALD,.92,0);
                flash(tip,.21*s,WHITE);
            }
            return;
        }
        Vec3 center = wave ? head.subtract(axis.scale(radius)) : from;
        double span = wave ? 2.45 : spin ? 4.48 : PI;
        double start = spin ? age*.64 : wave ? span/2 : PI*(.75-.5*smooth(q));
        double fade = smooth((1-q)*3.5);
        if (ink) {
            int n = compact ? 24 : 48;
            slashes = new Stroke[holy ? 2 : 1][n+1];
            for (int layer=0;layer<slashes.length;layer++) {
                double outer = radius*(1-layer*.115);
                for (int i=0;i<=n;i++) {
                    double u = (double)i/n;
                    Vec3 dir = radial(forward,wing,(start-span*u)*(reverse?-1:1),1);
                    int hue = holy ? (layer==0?0xFF8EC8:0xFFE48A) : fire ? 0xFF6B14
                            : spin ? mix(0x17D488,EMERALD,u)
                            : wave && u>.55 ? mix(EMERALD,0xDAFF56,(u-.55)/.45)
                            : mix(ICE_BLUE,EMERALD,wave?u/.55:u);
                    double width = radius*(holy?.16:wave?.43:.29)*(.42+.58*sin(PI*u));
                    slashes[layer][i] = new Stroke(center.add(dir.scale(outer)),center.add(dir.scale(outer-width)),
                            (float)u,fire?0x170E20:hue,hue,smooth(min(u,1-u)*10)*fade*globalOpacity);
                }
            }
        } else {
            opacity = fade;
            if (wave) dust(head,4*s,EMERALD);
            for (int i=0;i<(compact?6:15);i++) {
                double u = (i*.618+q*.27)%1;
                Vec3 point = center.add(radial(forward,wing,(start-span*u)*(reverse?-1:1),
                        radius*(1+.085*sin(i*73+age*.42))));
                flash(point,radius*(.023+.02*cos(age+i)),holy?(i%2==0?0xFF8EC8:0xFFE48A)
                        :fire?0xFF7722:EMERALD);
            }
        }
    }

    private void dust(Vec3 head, double length, int color) {
        length = min(length,head.distanceTo(from));
        for (int i=0;i<(compact?7:16);i++) {
            double q = (i*.618+age*.074)%1;
            Vec3 c = head.subtract(axis.scale(q*length)).add(radial(right,up,i*2.4,s*(.1+.36*q)));
            flash(c,s*(1-q)*(.125+.08*sin(age*1.8+i)),i%3==0?WHITE:color);
        }
    }

    // The two lit faces are separated by one texel. The spine stays visible edge-on.
    private void sprite(ResourceLocation texture, Vec3 center, Vec3 x, Vec3 y, Vec3 halfDepth) {
        Tesselator.getInstance().end();
        int previous = RenderSystem.getShaderTexture(0);
        try {
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            RenderSystem.setShaderTexture(0,texture);
            out.begin(VertexFormat.Mode.TRIANGLES,DefaultVertexFormat.POSITION_TEX_COLOR);
            for (int sign=-1;sign<=1;sign+=2) {
                Vec3 c = center.add(halfDepth.scale(sign));
                Vec3 a = c.subtract(x).add(y), b = c.subtract(x).subtract(y);
                Vec3 d = c.add(x).add(y), e = c.add(x).subtract(y);
                maskVertex(a,0,0); maskVertex(b,0,1); maskVertex(e,1,1);
                maskVertex(a,0,0); maskVertex(e,1,1); maskVertex(d,1,0);
                if (texture == CAT) break;
            }
            Tesselator.getInstance().end();
        } finally {
            RenderSystem.setShaderTexture(0,previous);
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            out.begin(VertexFormat.Mode.TRIANGLES,DefaultVertexFormat.POSITION_COLOR);
        }
    }

    private void ornament(boolean ink) {
        var assets = ChordObjMeshRegistry.get();
        if (p.fxType == FX_HORSEMAN_PUMPKIN) {
            Vec3 c = from.lerp(to,p.durationTicks==2 ? min(1,age) : t);
            Vec3 nose = radial(axis,up,.19,.88*s), top = radial(up,axis,-.19,-.88*s);
            if (assets.pumpkin()!=null) {
                if (ink) {
                    mesh(assets.pumpkin(),"shell",c,right.scale(.88*s),top,nose,0x8D330F,1,false);
                    mesh(assets.pumpkin(),"stem",c,right.scale(.88*s),top,nose,0x48202A,1,false);
                }
                mesh(assets.pumpkin(),"glow",c,right.scale(.88*s),top,nose,ink?0xFF6312:0xFF8939,1,true);
            } else if (ink) {
                for (int i=0;i<8;i++) {
                    Vec3 rib = c.add(radial(right,nose.normalize(),i*PI/4,.21*s));
                    tube(rib.subtract(top.scale(.31)),rib.add(top.scale(.31)),.145*s,.17*s,6,0xB44915,.96);
                }
                tube(c,c.add(top.scale(.53)),.08*s,.05*s,6,0x49202A,1);
            } else for (int i : new int[]{-1,1})
                flash(c.add(nose.scale(.43)).add(right.scale(.14*s*i)),.105*s,0xFF9332);
            if (!ink) {
                flash(c.add(nose.scale(.43)),.25*s,0xA32AFF);
                for (int i=0;i<7;i++) {
                    Vec3 d = radial(right,up,i*2.4,.19*s);
                    Vec3 end = c.subtract(axis.scale(s*(1.45+.72*sin(i*31+clock*.63))));
                    ribbon(c.add(d),end.add(d.scale(1.6)),.18,0,i%2==0?0xFF4813:0x892AFF,.8,0);
                }
            }
        } else if (p.fxType == FX_FESTIVE_STAR) {
            Vec3 c = from.lerp(to,t);
            if (assets.star()!=null) {
                mesh(assets.star(),null,c,up.scale(s),axis.scale(s),right.scale(s),
                        ink?0xFFAE24:0xFFE263,ink?1:.54,!ink);
            } else for (int i=0;i<10;i++) {
                Vec3 a = c.add(radial(axis,up,i*PI/5,s*(i%2==0?.54:.22)));
                Vec3 b = c.add(radial(axis,up,(i+1)*PI/5,s*(i%2==0?.22:.54)));
                tri(c,a,b,i%2==0?0xFF9E21:0xFFDF56,ink?1:.55);
            }
            if (!ink) {
                flash(c,.47*s,0xFFE066);
                dust(c,3*s,0xFFCA42);
            }
        } else {
            Vec3 c = from.lerp(to,t).add(0,(from.y-to.y)*t*(1-t),0);
            double spin = age*.18;
            Vec3 x = radial(X,Z,spin,.62*s), z = radial(X,Z,spin+PI/2,.62*s);
            Vec3 y = Y.scale(.62*s);
            int color = JEWELS[p.seed&3];
            if (ink && assets.bauble()!=null) {
                mesh(assets.bauble(),"ball",c,x,y,z,color,1,false);
                mesh(assets.bauble(),"cap",c,x,y,z,0xFFDA83,1,false);
            } else if (ink) {
                tube(c.subtract(y.scale(.46)),c,.065*s,.28*s,10,color,.93);
                tube(c,c.add(y.scale(.46)),.28*s,.065*s,10,color,.93);
                tube(c.add(y.scale(.42)),c.add(y.scale(.61)),.096*s,.07*s,8,HONEY,1);
            } else {
                flash(c.add(y.scale(.5)),.12*s,HONEY);
                flash(c.add(screenX().scale(.11*s)).add(Y.scale(.12*s)),.14*s,WHITE);
            }
        }
    }

    private void finaleBurst() {
        if (p.fxType == FX_STAR_WRATH_BURST) {
            starSplash(from,t,s,mix(METEORS[Math.floorMod(p.seed,3)],WHITE,.48));
            return;
        }
        boolean flame = p.fxType == FX_HORSEMAN_IGNITE;
        boolean glass = p.fxType == FX_FESTIVE_SHATTER;
        int color = flame ? 0xFF5C12 : JEWELS[p.seed&3];
        double r = 1.48*s*(1-pow(1-t,3));
        opacity = smooth((1-t)*1.6);
        if (flame) {
            ring(from,X,Z,r,40,phase,color,.94);
            ring(from,X,Z,r*.82,36,phase,flame?VIOLET:WHITE,.51);
            flash(from,s*(1-t),color);
        }
        int count = compact ? 14 : 28;
        for (int i=0;i<count;i++) {
            double a = phase+i*TAU/count;
            Vec3 d = radial(X,Z,a,r*(.85+.15*sin(i*56))).add(0,r*(.58*sin(i*17)+.55-t),0);
            Vec3 tip = from.add(d);
            int hue = flame ? (i%3==0?VIOLET:color)
                    : glass ? JEWELS[(p.seed+i)&3] : SPECTRUM[i%7];
            if (glass) {
                Vec3 w = radial(screenX(),screenY(),a+age*.32,.065*s);
                Vec3 h = radial(screenX(),screenY(),a+age*.32+PI/2,.155*s);
                tri(tip.add(w),tip.subtract(w),tip.add(h),hue,.95);
                tri(tip.add(w),tip.subtract(w),tip.subtract(h),mix(hue,WHITE,.6),.83);
            } else {
                ribbon(from.add(d.scale(.52)),tip,flame?.17:.036,0,hue,.68,0);
                flash(tip,s*.19*(1-t),hue);
            }
        }
    }

    private Vec3 catPoint(double u) {
        return from.lerp(to,u).add(0,.12*s*u*(1-u),0);
    }

    private void rainbow(boolean ink) {
        double q = min(1,age);
        opacity = smooth((5-age)/4);
        Vec3 n = from.cross(to).normalize();
        if (n.lengthSqr()<.5) n = screenY();
        if (n.dot(screenY())<0) n = n.scale(-1);
        for (int i=0;i<7;i++) {
            Vec3 offset = n.scale((3-i)*.094*s);
            int color = SPECTRUM[i];
            Vec3 a = from.add(offset);
            for (int k=1;k<=4;k++) {
                Vec3 b = catPoint(q*k/4).add(offset);
                line(a,b,ink?.05:.083,color,ink?.82:.26);
                a = b;
            }
        }
        if (ink && !trailing && age<2) sprite(CAT,catPoint(q),screenX().scale(.61*s),screenY().scale(.61*s),Vec3.ZERO);
    }

    private com.chordmod.chord.core.AimBasis orbitBasis;
    private double orbitRadius;

    private Vec3 orbit(double q) {
        if (orbitBasis == null) {
            orbitBasis = com.chordmod.chord.core.ChordAimPolicy.resolve(
                    com.chordmod.chord.core.ChordAimPolicy.FULL_3D,axis,0);
            orbitRadius = ChordConfig.zenithChorusOrbitRadius();
        }
        return com.chordmod.chord.core.ChordV090BladeManager.zenithEllipsePoint(
                from,to,orbitBasis,orbitRadius,(p.seed>>>4)&15,q);
    }

    private void orbitTrail() {
        int color = ChordZenithSwordPool.color((p.seed>>>8)&255,CHORUS[(p.seed&15)%5]);
        Vec3 head = orbit(t), last = head;
        int n = compact ? 8 : 18;
        for (int i=1;i<=n;i++) {
            double u = (double)i/n;
            Vec3 next = orbit(max(0,t-.24*u));
            ribbon(last,next,.18*(1-u+1.0/n),.18*(1-u),mix(color,CHORUS[(p.seed&15)%5],u),.6*(1-u),.51*(1-u));
            line(last,next,.022,WHITE,.86*(1-u));
            last = next;
        }
        if (!itemRendered) {
            Vec3 dir = orbit(t+.003).subtract(orbit(t-.003)).normalize();
            Vec3 hilt = head.subtract(dir.scale(.35*s)), tip = head.add(dir.scale(.68*s));
            ribbon(hilt,tip,.136,0,color,.93,.73);
            line(hilt,tip,.033,WHITE,.96);
            Vec3 guard = perpendicular(dir).scale(.23*s);
            line(hilt.add(guard),hilt.subtract(guard),.043,color,1);
        }
    }

}
