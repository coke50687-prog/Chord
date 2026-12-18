package com.chordmod.chord.client;

import com.chordmod.chord.config.ChordConfig;
import com.chordmod.chord.core.ChordDomain;
import com.chordmod.chord.network.S2CChordFxPacket;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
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
        if (packet.fxType == FX_DIVINE_AVATAR_AURA || packet.fxType == FX_GOLDEN_BELL_AURA) {
            for (Live live : ACTIVE) {
                if (live.packet.fxType == packet.fxType && live.packet.seed == packet.seed) {
                    live.renew(packet,end);
                    return;
                }
            }
        } else if (packet.fxType != FX_GOLDEN_BELL_RIPPLE && ChordConfig.clientEnableFxCoalescing()) {
            for (var it = ACTIVE.descendingIterator(); it.hasNext();) {
                Live live = it.next();
                if (clock-live.start > 5) break;
                var old = live.packet;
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
        while (ACTIVE.size() >= cap) ACTIVE.removeFirst();
        ACTIVE.addLast(new Live(packet,clock,end));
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
            var ink = new java.util.ArrayList<ChordFxRenderer>();
            var light = new java.util.ArrayList<ChordFxRenderer>(ACTIVE.size());
            float partial = event.getPartialTick();
            for (Live live : ACTIVE) {
                boolean aura = live.packet.fxType == FX_DIVINE_AVATAR_AURA
                        || live.packet.fxType == FX_GOLDEN_BELL_AURA;
                double age = aura ? clock-live.start+partial : live.age(partial);
                var fx = new ChordFxRenderer(buffer, event.getPoseStack().last().pose(),
                        event.getCamera().getPosition(), live, age, partial);
                if (aura) fx.opacity = smooth(age/5)*smooth((live.end-clock-partial)/6);
                if (fx.inkAnchor() != null) ink.add(fx);
                light.add(fx);
            }
            if (!ink.isEmpty()) {
                ink.sort(java.util.Comparator.comparingDouble(ChordFxRenderer::inkDistance).reversed());
                RenderSystem.blendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
                pass(buffer, ink, true, partial);
            }
            RenderSystem.blendFuncSeparate(GL_SRC_ALPHA, GL_ONE, GL_ZERO, GL_ONE);
            pass(buffer, light, false, partial);
        } finally {
            RenderSystem.setShader(() -> shader);
            RenderSystem.setShaderColor(color[0], color[1], color[2], color[3]);
            RenderSystem.depthMask(mask);
            if (!depth) RenderSystem.disableDepthTest();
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
    private final double age, t, s, phase;
    private final int base, rim;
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
        this.age = age;
        this.globalOpacity = ChordConfig.clientFxOpacityMultiplier();
        compact = ACTIVE.size() >= max(24, (int)(ChordConfig.clientMaxActiveFx() * 0.72));
        t = min(1, age / (p.fxType == FX_OVERDRIVE_BURST ? 24 : p.durationTicks));
        s = live.oldScale+(p.scale-live.oldScale)*blend;
        phase = (p.seed & 65535) * TAU / 65536;
        from = new Vec3(p.x,p.y,p.z).subtract(camera);
        to = new Vec3(p.toX,p.toY,p.toZ).subtract(camera);
        axis = to.distanceToSqr(from) < 1e-6 ? Z : to.subtract(from).normalize();
        right = perpendicular(axis);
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

    private Vec3 inkAnchor() {
        return switch (p.fxType) {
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
                    case FX_CRIMSON_LANCE -> fx.lance();
                    case FX_CRIMSON_BLOSSOM -> fx.blossom();
                    case FX_JUDGMENT_SWORD -> fx.judgment();
                    case FX_AURORA_VORTEX -> fx.aurora();
                    case FX_ASTRAL_ORBIT -> fx.orbit();
                    case FX_CROSS_BEAM -> fx.crossBeam();
                    case FX_HOLY_PILLAR -> fx.pillar();
                    case FX_SKY_FRACTURE -> fx.fracture();
                    case FX_ETHEREAL_BLADES -> fx.ethereal();
                    default -> fx.draw();
                }
            }
        } finally {
            Tesselator.getInstance().end();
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
            double r = s*(.035+.29*pow(age/12,2));
            crystal(from,r,gold);
            star(from,X,Y,r*1.4,phase,WHITE);
            star(from,Z,Y,r*1.4,phase,gold);
            ring(from,X,Z,1.23*r,32,phase,gold,.68);
            ring(from,X,Z,1.55*r,32,phase,gold,.32);
            return;
        }
        double q = (age-12)/20, r = s*(.32+.68*sqrt(q));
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

    private void lance() {
        Vec3 tip = from.lerp(to,t), neck = tip.subtract(axis.scale(.69*s));
        Vec3 end = tip.subtract(axis.scale(2.3*s));
        int red = tint(0xff214f);
        tube(neck,tip,.13*s,0,4,red,.64);
        line(tip,end,.024,0xffd0ad,.95);
        line(neck,end,.057,red,.64);
        for (int i=0;i<6;i++) {
            Vec3 d = radial(right,up,phase+i*PI/3,.22*s);
            ribbon(end.add(axis.scale(.56*s)),end.add(d).subtract(axis.scale(.64*s)),.048,0,red,.8,0);
        }
    }

    private void blossom() {
        int red = tint(0xff2456);
        opacity = smooth((1-t)*6);
        if (t<.36) star(from,X,Y,.3*s*(1-t/.36),phase,0xffb673);
        for (int j=0;j<2;j++) for (int i=0;i<8;i++) {
            double delay = j*.16+i*.013;
            if (t<=delay) continue;
            double q = (t-delay)/(1-delay), a = phase+(i+.5*j)*PI/4+.31*q;
            Vec3 u = radial(X,Z,a,1).add(0,j==0?.16:-.16,0).normalize();
            Vec3 v = radial(X,Z,a+PI/2,.046*s);
            Vec3 tip = from.add(u.scale(s*(1-pow(1-q,2))));
            Vec3 tail = tip.subtract(u.scale(.17*s)), c = tip.lerp(tail,.62);
            int color = j==0 ? red : mix(red,0xffba9a,.46);
            tri(tip,c.add(v),tail,color,.87);
            tri(tip,c.subtract(v),tail,color,.52);
            line(tip,tail,.006,WHITE,.88);
            ribbon(tail,from.lerp(tail,.54),.005,0,color,.84,0);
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
            case FX_HOURGLASS_ECHO -> focus = hourglass();
            case FX_SINGULARITY_WELL -> well();
            case FX_SINGULARITY_COLLAPSE -> collapse();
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
        double u = (age-p.durationTicks)/12;
        opacity = 1-u;
        Vec3 c = to.add(0,.06,0);
        for (int i=0; i<2; i++) {
            double r = (.18+2.2*(2*u-u*u))*s*(1-i*.31);
            double angle = phase+(1-2*i)*u*1.6;
            int color = i == 0 ? rim : base;
            ring(c,X,Z,r,40,angle,color,.8);
            star(c,X,Z,r*1.24,angle,color);
        }
        for (int i=0; i<8; i++) {
            Vec3 spark = c.add(radial(X,Z,phase+i*PI/4,(.22+u*1.7)*s)).add(0,u*s*(1+i%3*.45),0);
            star(spark,X,Y,.14*s,phase+u,i%2==0 ? base : rim);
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

    private Vec3 hourglass() {
        opacity = min(1,5*(1-t));
        Vec3 c = from.add(0,(.86+.05*sin(age*.2))*s,0);
        for (int sign=-1;sign<=1;sign+=2) {
            Vec3 cap = c.add(0,sign*.56*s,0);
            tube(c,cap,.025*s,.36*s,6,rim,.15);
            ring(cap,Z,X,.36*s,6,0,base,.88);
        }
        double spin = phase-age*.052;
        ring(c,X,Z,.69*s,32,spin,rim,.39);
        for (int i=0; i<12; i++) {
            double a = spin+i*PI/6;
            Vec3 d = radial(X,Z,a,s);
            line(c.add(d.scale(.66)),c.add(d.scale(i%3==0?.81:.73)),.012,base,.84);
            double h = ((i/12.+t*1.35)%1-.5);
            Vec3 grain = c.add(radial(X,Z,a*5+h*4,abs(h)*.47*s)).add(0,h*s,0);
            star(grain,d.normalize(),Y,.043*s,a,i%3==0 ? rim : base);
        }
        return c;
    }

    private void well() {
        opacity = min(1,(1-t)*6);
        Vec3 n = from.normalize(), u = perpendicular(n), v = n.cross(u);
        // Additive blending leaves the eye hollow.
        ring(from,u,v,.27*s,24,phase,0x742DFF,.77);
        ring(from,u,v,.22*s,24,phase,WHITE,.89);
        for (int i=0; i<2; i++) {
            double a = phase+age*(i==0?.32:-.24);
            Vec3 tilt = radial(X,Z,a+PI/2,.8).add(0,i==0?.6:-.6,0);
            ring(from,radial(X,Z,a,1),tilt,(.66+i*.29)*s,32,a,i==0?base:rim,.68);
        }
        for (int i=0; i<9; i++) {
            Vec3 last = from;
            for (int j=0; j<=6; j++) {
                double q = ((i*.37+2-t*1.9)%1)*.72+j*.046;
                Vec3 point = from.add(radial(X,Z,phase+i*TAU/9+age*.16-q*3,(.25+q*1.7)*s))
                        .add(0,sin(i*4)*q*.62*s,0);
                if (j>0) ribbon(last,point,.015,.009,i%2==0?base:rim,(7-j)*.12,(6-j)*.12);
                last = point;
            }
        }
    }

    private void collapse() {
        double q = max(0,(age-3)/(p.durationTicks-3.0));
        opacity = 1-q*q;
        double r = s*(.06+max(0,1-age/3)+2.05*sqrt(q));
        ring(from,X,Z,r,36,phase,rim,.83);
        ring(from,X,new Vec3(0,.42,.91),r*.76,32,-phase,base,.71);
        star(from,X,Y,s*(.12+.32*exp(-abs(age-3))),0,WHITE);
        for (int i=0; i<8; i++) {
            Vec3 d = radial(X,Z,phase+i*PI/4,1);
            Vec3 tip = from.add(d.scale(r));
            ribbon(tip,tip.add(d.scale(.48*s)),.028,0,rim,.87,0);
            star(tip,d,Y,.13*s,0,base);
        }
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
        opacity = smooth(t*9)*smooth((1-t)*8);
        double spin = phase+age*.021, r = 2.45*s;
        int gold = tint(0xffd37d), frost = tint(0x98fff5);
        if (ink) {
            arcLine(to,X,Z,.88*r,spin,TAU,.22,INK,.76);
            arcLine(to,X,Z,.88*r,spin+PI,TAU,.22,INK,.62);
        } else {
            ring(to,X,Z,r,56,spin,gold,.54);
            ring(to,X,Z,.74*r,48,spin,gold,.46);
            bagua(to,r,spin,gold,.82);
        }
        for (int i=0;i<15;i++) {
            double a = phase+i*2.4, q = (t-.06-.095*(i%5))/.36;
            Vec3 d = radial(X,Z,a,1);
            if (ink) {
                ribbon(to.add(d.scale(.66*r)),to.add(d.scale(.27*r)),.067,0,INK,.75,.35);
                continue;
            }
            if (q<0 || q>=1.5) continue;
            Vec3 offset = d.scale(r*(.18+.5*sqrt(i/15.)));
            Vec3 foot = from.add(offset).add(0,.055,0);
            Vec3 tip = to.add(offset).lerp(foot,min(1,q*q));
            Vec3 hilt = tip.add(0,1.38*s,0);
            double fade = 1-smooth((q-1)*2);
            ribbon(hilt,tip,.084,0,frost,.44*fade,.89*fade);
            line(hilt,tip,.012,WHITE,.65*fade);
            line(hilt.subtract(d.scale(.21*s)),hilt.add(d.scale(.21*s)),.024,gold,fade);
            line(hilt,hilt.add(0,.28*s,0),.023,frost,fade);
            if (q>1) ring(foot,X,Z,(q-1)*s,16,a,frost,.55*fade);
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
        int hue = tint(0xbe94ff);
        if (t<.35) {
            double q=t/.35;
            opacity=smooth(q*4);
            crystal(from,s*(.83-.32*q),hue);
            ring(from,right,up,s*(1.1-.6*q),36,phase,hue,.49);
            return;
        }
        double q=(t-.35)/.65;
        opacity=1-smooth(q);
        for (int i=0;i<14;i++) {
            Vec3 d=radial(right,up,phase+i*2.4,1).add(axis.scale(.67*sin(i*7))).normalize();
            Vec3 c=from.add(radial(X,Y,i*5,.48*s));
            Vec3 span=d.scale(s*(1.45+.69*sin(i)+sqrt(q)));
            int color=i%3==0 ? 0xffda90 : hue;
            ribbon(c.subtract(span),c,0,.032,color,0,.93);
            ribbon(c,c.add(span),.032,0,0xe8faff,1,0);
            Vec3 shard=c.add(d.scale(s*(.43+2.1*sqrt(q))));
            tri(shard,shard.add(d.scale(.32*s)),shard.add(radial(right,up,i+q*8,.16*s)),color,.57);
        }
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
}
