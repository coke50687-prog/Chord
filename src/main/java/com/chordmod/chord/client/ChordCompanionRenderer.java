package com.chordmod.chord.client;

import com.chordmod.chord.config.ChordConfig;
import com.chordmod.chord.network.*;
import com.chordmod.chord.registry.ChordItems;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.*;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import org.joml.Matrix4f;

import java.util.*;
import static java.lang.Math.*;
import static org.lwjgl.opengl.GL14.*;
import static com.chordmod.chord.client.ChordStrand.*;
import static com.chordmod.chord.network.S2CChordFxPacket.*;

public final class ChordCompanionRenderer {
    @Mod.EventBusSubscriber(modid="chord",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
    public static final class Setup {
        @SubscribeEvent
        public static void init(FMLClientSetupEvent e) {
            e.enqueueWork(() -> {
                MinecraftForge.EVENT_BUS.register(ChordCompanionRenderer.class);
                ChordClientBridge.setCompanionSnapshotHandler(ChordCompanionRenderer::accept);
                ChordClientBridge.setFxHandler(p -> {
                    if (p.fxType>=96 && p.fxType<=103) effect(p);
                    else ChordFxRenderer.onFxPacket(p);
                });
                ItemProperties.register(ChordItems.STAR_CHAIN_FLAIL.get(),new ResourceLocation("chord","cast"),
                        (stack,level,entity,seed) -> {
                            var player=Minecraft.getInstance().player;
                            if (player==null || entity!=player || player.getMainHandItem()!=stack) return 0;
                            var track=tracks.get(player.getUUID());
                            return track!=null && track.now.flail.active ? 1 : 0;
                        });
            });
        }
    }

    private static final int WHITE=0xffffff, ICE=0xadf5ff;
    private static final int[][] STYLES={
            {0x12735c,0xcaffb2,0x45ffac},{0x923531,0xffea8a,0xff722a},
            {0x4283b7,0xffffff,0x93efff},{0x911939,0xffc2d6,0xff4365},{0x442973,0xffffcd,0xffc559}};
    private static final Map<UUID,Track> tracks=new HashMap<>();
    private static final List<Flash> flashes=new ArrayList<>();
    private static Object world;
    private static long clock;
    private static class Track {
        S2CChordCompanionSnapshotPacket old,now;
        long stamp,mark,release=-100,chime=-100,wave=-100;
        int hue=-1;
        final Deque<Vec3> smoothTrail=new ArrayDeque<>();
        long lastTrailUpdate=-1;
    }
    private static class Flash {
        final S2CChordFxPacket p;
        final long start=clock;
        int duration;
        Flash(S2CChordFxPacket p) {
            this.p=p;
            duration=p.fxType==FX_PRISM_RIBBON_MARK?7:p.durationTicks;
        }
    }

    private static void reset(Object level) {
        tracks.clear();
        flashes.clear();
        ChordClientBridge.clearCompanionSnapshots();
        world=level;
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e) { reset(null); }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase!=TickEvent.Phase.END) return;
        var mc=Minecraft.getInstance();
        if (world!=mc.level) reset(mc.level);
        if (world==null || mc.isPaused()) return;
        clock++;
        flashes.removeIf(f -> clock-f.start>=f.duration);
        tracks.values().removeIf(t -> {
            if (clock-t.stamp<=14) return false;
            ChordClientBridge.forgetCompanion(t.now.ownerId);
            return true;
        });
    }

    private static void accept(S2CChordCompanionSnapshotPacket p) {
        var level=Minecraft.getInstance().level;
        if (world!=level) {
            reset(level);
            if (level!=null) ChordClientBridge.dispatchCompanionSnapshot(p);
            return;
        }
        if (p.isEmpty()) { tracks.remove(p.ownerId); return; }
        Track t=tracks.computeIfAbsent(p.ownerId,k->new Track());
        if (t.now==null || t.stamp!=clock) t.old=t.now==null?p:t.now;
        t.now=p;
        t.stamp=clock;
        var r=p.ribbon;
        if (r.markActive && (t.hue!=r.markHue || t.old.ribbon.markExpireTick!=r.markExpireTick)) {
            t.mark=clock;
            t.release=Long.MAX_VALUE;
            t.hue=r.markHue;
        }
        if ((!r.markActive || r.phase==2) && t.release==Long.MAX_VALUE) t.release=clock;
    }

    private static void effect(S2CChordFxPacket p) {
        var level=Minecraft.getInstance().level;
        if (world!=level) reset(level);
        if (level==null || !ChordConfig.clientEnableFx()) return;
        if (p.fxType==FX_CHAKRAM_SHEATH_CHIME || p.fxType==FX_FLAIL_TAUT_WAVE) {
            boolean moon=p.fxType==FX_CHAKRAM_SHEATH_CHIME;
            Vec3 hand=moon?new Vec3(p.toX,p.toY,p.toZ):new Vec3(p.x,p.y,p.z);
            Track nearest=null;
            double best=5;
            for (Track t:tracks.values()) {
                var owner=level.getEntity(t.now.ownerEntityId);
                if (owner==null || (!moon && !t.now.flail.active)) continue;
                double d=owner.getEyePosition().distanceToSqr(hand);
                if (d<best) { best=d; nearest=t; }
            }
            if (nearest!=null) {
                if (moon) nearest.chime=clock;
                else { nearest.wave=clock; return; }
            }
        }
        // Raid packets arrive together. Bind their timing to one continuous curve.
        if (p.fxType==FX_RIBBON_PIERCE || p.fxType==FX_RIBBON_GLIDE_FADE) {
            for (Flash f:flashes) if (f.p.fxType==FX_RIBBON_FADE_IN && f.p.seed==p.seed && clock-f.start<4) {
                if (p.fxType==FX_RIBBON_GLIDE_FADE) f.duration=7+max(6,min(9,p.durationTicks));
                return;
            }
        }
        if (flashes.size()>=max(1,ChordConfig.clientMaxActiveFx())) flashes.remove(0);
        Flash f=new Flash(p);
        if (p.fxType==FX_RIBBON_FADE_IN) f.duration=15;
        flashes.add(f);
    }

    private final BufferBuilder out=Tesselator.getInstance().getBuilder();
    private final Matrix4f matrix;
    private final Vec3 camera;
    private final float partial;
    private final double time,opacity=ChordConfig.clientFxOpacityMultiplier();
    private ChordCompanionRenderer(RenderLevelStageEvent e) {
        matrix=e.getPoseStack().last().pose();
        camera=e.getCamera().getPosition();
        partial=e.getPartialTick();
        time=clock+partial;
    }
    @SubscribeEvent public static void render(RenderLevelStageEvent e) {
        if (e.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES || !ChordConfig.clientEnableFx()
                || world!=Minecraft.getInstance().level || tracks.isEmpty() && flashes.isEmpty()) return;
        new ChordCompanionRenderer(e).draw();
    }
    private void draw() {
        boolean blend=glIsEnabled(GL_BLEND),cull=glIsEnabled(GL_CULL_FACE),depth=glIsEnabled(GL_DEPTH_TEST);
        boolean mask=glGetBoolean(GL_DEPTH_WRITEMASK);
        int src=glGetInteger(GL_BLEND_SRC_RGB),dst=glGetInteger(GL_BLEND_DST_RGB);
        int sa=glGetInteger(GL_BLEND_SRC_ALPHA),da=glGetInteger(GL_BLEND_DST_ALPHA);
        var shader=RenderSystem.getShader();
        float[] color=RenderSystem.getShaderColor().clone();
        try {
            RenderSystem.enableBlend();
            RenderSystem.enableDepthTest();
            RenderSystem.disableCull();
            RenderSystem.setShaderColor(1,1,1,1);
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            RenderSystem.defaultBlendFunc();
            for (int pass=0;pass<4;pass++) {
                RenderSystem.depthMask(pass==0 && opacity>=.99);
                if (pass==2) RenderSystem.blendFuncSeparate(GL_SRC_ALPHA,GL_ONE,GL_ZERO,GL_ONE);
                if (pass==3) {
                    RenderSystem.defaultBlendFunc();
                    RenderSystem.disableDepthTest();
                }
                out.begin(VertexFormat.Mode.TRIANGLES,DefaultVertexFormat.POSITION_COLOR);
                try {
                    for (Track t:tracks.values()) companion(t,pass);
                    if (pass==2) for (Flash f:flashes) flash(f);
                } finally {
                    var batch=out.endOrDiscardIfEmpty();
                    if (batch!=null) BufferUploader.drawWithShader(batch);
                }
            }
        } finally {
            RenderSystem.setShader(() -> shader);
            RenderSystem.setShaderColor(color[0], color[1], color[2], color[3]);
            RenderSystem.depthMask(mask);
            if (depth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
            RenderSystem.blendFuncSeparate(src, dst, sa, da);
            if (blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
            if (cull) RenderSystem.enableCull(); else RenderSystem.disableCull();
        }

    }

    private void vertex(Vec3 p,int c,double alpha) {
        out.vertex(matrix,(float)(p.x-camera.x),(float)(p.y-camera.y),(float)(p.z-camera.z))
                .color(c>>16&255,c>>8&255,c&255,(int)(255*min(1,max(0,alpha*opacity)))).endVertex();
    }
    private void tri(Vec3 a,Vec3 b,Vec3 c,int rgb,double alpha) {
        vertex(a,rgb,alpha); vertex(b,rgb,alpha); vertex(c,rgb,alpha);
    }
    private void line(Vec3 a,Vec3 b,double width,int rgb,double alpha) {
        Vec3 side=a.subtract(camera).cross(b.subtract(a)).normalize().scale(width);
        tri(a.add(side),a.subtract(side),b.add(side),rgb,alpha);
        tri(b.add(side),a.subtract(side),b.subtract(side),rgb,alpha);
    }
    private void glow(Vec3 a,Vec3 b,double w,int c,double alpha) {
        line(a,b,w*3,c,alpha*.15);
        line(a,b,w,c,alpha);
    }

    private Vec3 hand(Player p) {
        Vec3 look=p.getViewVector(partial);
        var mc=Minecraft.getInstance();
        if (p==mc.player && mc.options.getCameraType().isFirstPerson()) {
            var cam=mc.gameRenderer.getMainCamera();
            return camera.add(look.scale(.48)).subtract(new Vec3(cam.getLeftVector()).scale(.27))
                    .subtract(new Vec3(cam.getUpVector()).scale(.19));
        }
        double yaw=toRadians(Mth.rotLerp(partial,p.yBodyRotO,p.yBodyRot));
        return p.getPosition(partial).add(-.37*cos(yaw),p.getBbHeight()*.53,-.37*sin(yaw)).add(look.scale(.28));
    }

    private void companion(Track t,int pass) {
        var mc=Minecraft.getInstance();
        var s=t.now;
        if (!(mc.level.getEntity(s.ownerEntityId) instanceof Player p) || !p.isAlive()
                || !p.getUUID().equals(s.ownerId) || p.distanceToSqr(camera)>68*68) return;
        var r=s.ribbon;
        if (r.markActive && pass==(p==mc.player?3:1)) {
            var target=mc.level.getEntity(r.markTargetId);
            if (target!=null && target.isAlive()) {
                Vec3 center=target.getBoundingBox().getCenter().subtract(target.position()).add(target.getPosition(partial));
                gem(center,.25,r.markHue,p==mc.player?.93:.45);
            }
        }
        if (pass==3) return;
        double q=min(1,(time-t.stamp)/max(1,min(4,s.serverTick-t.old.serverTick)));
        if (pass>0 && r.active) {
            Vec3 nowHead=new Vec3(r.x,r.y,r.z);
            Vec3 head=t.old.ribbon.active
                    ? new Vec3(t.old.ribbon.x,t.old.ribbon.y,t.old.ribbon.z).lerp(nowHead,q)
                    : nowHead;
            if (!t.smoothTrail.isEmpty() && t.smoothTrail.peekFirst().distanceToSqr(head)>9.0*9.0) {
                t.smoothTrail.clear();
            }
            if (t.smoothTrail.isEmpty()) {
                for (int i=r.samples.size()-1;i>=0;i--) {
                    var v=r.samples.get(i);
                    Vec3 pt=new Vec3(v.x,v.y,v.z);
                    if (pt.distanceToSqr(head)<=20.0*20.0) t.smoothTrail.addLast(pt);
                }
                if (t.smoothTrail.isEmpty()) t.smoothTrail.addFirst(head);
            }
            if (pass==1) {
                Vec3 front=t.smoothTrail.peekFirst();
                if (front==null || front.distanceToSqr(head)>=0.15*0.15) {
                    t.smoothTrail.addFirst(head);
                    while (t.smoothTrail.size()>42) t.smoothTrail.removeLast();
                }
            }
            var points=new ArrayList<Vec3>(t.smoothTrail.size()+1);
            points.add(head);
            for (Vec3 pt:t.smoothTrail) {
                if (points.get(points.size()-1).distanceToSqr(pt)>=0.04*0.04) points.add(pt);
            }
            ribbon(points,.30,1,t.hue,time-t.mark,time-t.release,pass==2);
        } else if (!r.active && !t.smoothTrail.isEmpty()) {
            t.smoothTrail.clear();
        }
        if (pass==1) return;
        var assets=ChordObjMeshRegistry.get();
        Vec3 hand=hand(p);
        for (var v:s.yoyos) {
            Vec3 pos=new Vec3(v.x,v.y,v.z);
            for (var a:t.old.yoyos) if (a.id==v.id) pos=new Vec3(a.x,a.y,a.z).lerp(pos,q);
            if (pos.distanceToSqr(hand)>1024) continue;
            int[] palette=STYLES[floorMod(v.styleOrdinal,5)];
            if (pass==0) mesh(assets.yoyo(),pos,.54,time*1.23,.8,palette,0);
            else glow(hand,pos,.006,palette[2],.61);
        }
        if (pass==2) for (var v:s.counterweights) {
            Vec3 pos=new Vec3(v.x,v.y,v.z);
            for (var a:t.old.counterweights) if (a.id==v.id) pos=new Vec3(a.x,a.y,a.z).lerp(pos,q);
            Vec3 radial=pos.subtract(p.getPosition(partial));
            if (radial.lengthSqr()>1024) continue;
            int c=STYLES[v.slotIndex<s.yoyos.size() && v.slotIndex>=0?
                    floorMod(s.yoyos.get(v.slotIndex).styleOrdinal,5):0][2];
            gem(pos,.145,c,.65);
            for (int i=1;i<=7;i++) {
                Vec3 next=p.getPosition(partial).add(radial.yRot(i*.04f));
                glow(pos,next,.018*(8-i)/7,c,.48*(8-i)/7);
                pos=next;
            }
        }
        var moon=s.chakram;
        double light=max(0,1-(time-t.chime)/8);
        int[] frost={0xb6cfe4,0x73e6ed,0xf6feff};
        double moonPhase=Mth.lerp(q,t.old.chakram.idlePhase,moon.idlePhase);
        int flyingTotal=moon.blades.size();
        int count=max(0,min(6,moon.idleLayers)-max(0,flyingTotal-1));
        for (int i=0;i<count;i++) {
            double angle=moonPhase*.24+i*.53;
            Vec3 pos=p.getPosition(partial).add(1.12*cos(angle),1.24+.37*sin(i*.57)+.065*sin(moonPhase+i),1.12*sin(angle));
            if (pass==0) mesh(assets.chakram(),pos,.43,angle*2,1.07,frost,light);
            else if (light>0) gem(pos,.16,ICE,light*.49);
        }
        for (var v:moon.blades) {
            Vec3 pos=new Vec3(v.x,v.y,v.z),velocity=new Vec3(v.vx,v.vy,v.vz);
            for (var a:t.old.chakram.blades) if (a.id==v.id) {
                Vec3 old=new Vec3(a.x,a.y,a.z);
                pos=old.lerp(pos,q);
                velocity=new Vec3(a.vx,a.vy,a.vz).lerp(velocity,q);
            }
            boolean launched=velocity.lengthSqr()>0.0025;
            double scale=launched?.62:.43;
            if (pass==0) mesh(assets.chakram(),pos,scale,time*.93,launched?.46:1.07,frost,launched?0:light);
            else if (launched) arc(pos,pos.subtract(velocity.scale(1.8)),.14,ICE,.62);
        }
        var f=s.flail;
        if (!f.active || !(p.getMainHandItem().getItem() instanceof com.chordmod.chord.core.ChordFlailItem)) return;
        Vec3 head=new Vec3(f.x,f.y,f.z);
        var old=t.old.flail;
        if (old.active && old.ageTicks<=f.ageTicks) head=new Vec3(old.x,old.y,old.z).lerp(head,q);
        double wave=(time-t.wave)/8, pulse=max(0,1-abs(wave-.91)*5);
        if (pass==0) mesh(assets.flailHead(),head,1.04,time*.19,.65,
                new int[]{0x31395c,mix(0x6cdfff,WHITE,pulse),0xaf99ca},0);
        else {
            Vec3[] path=chain(hand,head,max(4,ChordConfig.starChainFlailMaxRopeLength()),64);
            for (int i=1;i<path.length;i++) {
                Vec3 a=path[i-1],b=path[i];
                double spark=max(0,1-abs(i/64.-wave)*9);
                Vec3 side=a.subtract(camera).cross(b.subtract(a)).normalize().scale(i%2==0?.028:.013);
                Vec3 mid=a.lerp(b,.5);
                for (int sign:new int[]{-1,1}) {
                    Vec3 bend=mid.add(side.scale(sign));
                    line(a,bend,.009,0xaca7ff,.54);
                    line(bend,b,.009,ICE,.66);
                }
                glow(a,b,.009+spark*.023,ICE,.15+spark*.83);
            }
            gem(head,.27+.14*pulse,ICE,.13+.39*pulse);
        }
    }

    private void mesh(ChordObjMesh mesh,Vec3 center,double scale,double spin,double tilt,int[] colors,double flash) {
        if (mesh==null) { gem(center,scale*.45,colors[2],1); return; }
        for (var f:mesh.faces()) {
            boolean core=f.group().equals("core");
            float yaw=(float)(core?spin*1.92:spin),pitch=(float)tilt;
            Vec3 normal=f.normal().yRot(yaw).xRot(pitch);
            int color=switch (f.group()) {
                case "hub","core" -> colors[1];
                case "facet","rim","crown" -> colors[2];
                case "socket" -> 0x756887;
                default -> colors[0];
            };
            double shade=.73+.24*normal.y+.12*normal.x;
            color=mix(core?color:mix(0x12192a,color,shade),WHITE,flash*.85);
            tri(center.add(f.a().yRot(yaw).xRot(pitch).scale(scale)),
                center.add(f.b().yRot(yaw).xRot(pitch).scale(scale)),
                center.add(f.c().yRot(yaw).xRot(pitch).scale(scale)),color,1);
        }
    }

    private void gem(Vec3 center,double size,int color,double alpha) {
        Vec3 top=center.add(0,size,0),bottom=center.add(0,-size,0);
        for (int i=0;i<6;i++) {
            Vec3 a=center.add(X.scale(size*.59).yRot((float)(time*.12+i*PI/3)));
            Vec3 b=center.add(X.scale(size*.59).yRot((float)(time*.12+(i+1)*PI/3)));
            tri(top,a,b,mix(color,WHITE,.18+.28*(i%3)),alpha);
            tri(bottom,a,b,mix(color,0x462573,.15+.18*(i%3)),alpha);
            if (i%2==0) line(a,top,.007,WHITE,alpha);
        }
    }

    private void arc(Vec3 start,Vec3 end,double rise,int color,double alpha) {
        Vec3 prev=start;
        for (int i=1;i<=16;i++) {
            double u=i/16.;
            Vec3 next=start.lerp(end,u).add(0,rise*sin(PI*u),0);
            glow(prev,next,.022*(1-u),color,alpha*(1-u));
            prev=next;
        }
    }

    private static final double[] BANDS={-1.13,-.94,-.15,.15,.94,1.13};
    private void ribbon(List<Vec3> points,double width,double alpha,int hue,double mark,double release,boolean edges) {
        if (points.size()<2 || alpha<=0) return;
        Vec3[] path=sample(points,40);
        Vec3 tangent=null,normal=null,prev=null;
        double arc=0,lastAlpha=0,bank=0;
        int lastColor=0;
        for (int i=0;i<path.length;i++) {
            Vec3 p=path[i];
            Vec3 dir=path[min(i+1,path.length-1)].subtract(path[max(0,i-1)]).normalize();
            if (dir.lengthSqr()<.5) dir=tangent==null?X:tangent;
            if (i==0) normal=dir.cross(abs(dir.y)>.98?X:Y).normalize();
            else {
                normal=transport(normal,tangent,dir);
                arc+=p.distanceTo(path[i-1]);
            }
            bank=bankAngle(bank,tangent,dir,normal);
            tangent=dir;
            double u=i/40., angle=bank;
            Vec3 span=normal.scale(cos(angle)).add(dir.cross(normal).scale(sin(angle)))
                    .scale(width*(.16+.84*pow(sin(PI*pow(u,.73)),.55)));
            double phase=.51+arc*.18-time*.026;
            int color=Mth.hsvToRgb((float)(phase-floor(phase)),.58f,1);
            if (hue>=0) color=mix(color,hue,min((mark-u*9)/3,1-(release-u*9)/4));
            double strength=alpha*(1-u*u);
            if (i>0) for (int k=0;k<5;k++) {
                if ((k==0 || k==4)!=edges) continue;
                double left=BANDS[k],right=BANDS[k+1];
                Vec3 a=path[i-1].add(prev.scale(left)),b=path[i-1].add(prev.scale(right));
                Vec3 c=p.add(span.scale(left)),d=p.add(span.scale(right));
                int l=k==2?mix(lastColor,WHITE,.79):lastColor;
                int r=k==2?mix(color,WHITE,.79):color;
                double gain=edges?.29:k==2?.84:.54;
                vertex(a,l,lastAlpha*gain); vertex(b,l,lastAlpha*gain); vertex(c,r,strength*gain);
                vertex(c,r,strength*gain); vertex(b,l,lastAlpha*gain); vertex(d,r,strength*gain);
            }
            prev=span;
            lastColor=color;
            lastAlpha=strength;
        }
    }

    private void flash(Flash f) {
        var p=f.p;
        Vec3 a=new Vec3(p.x,p.y,p.z),b=new Vec3(p.toX,p.toY,p.toZ);
        double age=time-f.start,t=min(1,age/max(1,f.duration)),fade=1-t;
        switch (p.fxType) {
            case FX_YOYO_ELEMENT_BURST -> {
                int style=min(4,p.seed>>>24);
                int[] colors=STYLES[style];
                for (int i=0;i<10;i++) {
                    double angle=i*PI/5+(p.seed&31)+t*(style==3?2:.32);
                    Vec3 d=new Vec3(cos(angle),sin(i*4)*.55,sin(angle));
                    Vec3 pos=b.add(d.scale(.12+.56*(1-fade*fade)));
                    switch (style) {
                        case 0 -> gem(pos,.085*fade,colors[2],fade*.61);
                        case 1 -> glow(pos.add(0,t*.62,0),pos.add(0,t*.62+.24*fade,0),.025,colors[i%3],fade);
                        case 2 -> tri(pos.add(d.scale(.29*fade)),pos.add(0,.06,0),pos.add(0,-.06,0),ICE,fade);
                        case 3 -> arc(pos,pos.subtract(d.scale(.26)),.09,colors[2],fade);
                        default -> glow(pos.add(0,.14*fade,0),pos.add(0,-.14*fade,0),.016,i%2==0?0xffdb75:0xac75ff,fade);
                    }
                }
            }
            case FX_CHAKRAM_SHEATH_CHIME, FX_PRISM_RIBBON_MARK -> {
                int c=p.fxType==FX_PRISM_RIBBON_MARK?p.seed>>>8:0xeaffff;
                double radius=.68*fade*fade+.035;
                for (int i=0;i<36;i++) {
                    Vec3 v=X.scale(radius);
                    glow(b.add(v.yRot((float)(i*PI/18)).xRot(.65f)),
                         b.add(v.yRot((float)((i+1)*PI/18)).xRot(.65f)),.014,c,sin(PI*t));
                }
            }
            case FX_FLAIL_TAUT_WAVE -> gem(a.lerp(b,t),.14,ICE,.52);
            case FX_FLAIL_RECALL_SWEEP -> arc(a.lerp(b,sqrt(t)),a.lerp(b,t*t),.48*sin(PI*t),ICE,fade);
            case FX_RIBBON_FADE_IN, FX_RIBBON_PIERCE, FX_RIBBON_GLIDE_FADE -> {
                boolean raid=p.fxType==FX_RIBBON_FADE_IN;
                double glide=raid?max(0,(age-7)/(f.duration-7)):t;
                double progress=raid?max(0,min(1,(age-3)/4)):t;
                double gain=raid?min(1,age/3)*(1-glide*glide):sin(PI*t);
                Vec3 dir=b.subtract(a).normalize();
                if (dir.lengthSqr()<.5) dir=X;
                Vec3 side=dir.cross(abs(dir.y)>.95?X:Y).normalize();
                var points=new ArrayList<Vec3>();
                if (raid && a.distanceTo(b)<3.5) a=b.subtract(dir.scale(3.5));
                double len=max(.8,a.distanceTo(b));
                double travel=progress*len+1.4*(1-exp(-4*glide));
                for (int i=0;i<=20;i++) {
                    double x=travel-i*.15;
                    double bend=x<0?x*.42:x>len?0:sin(PI*x/len)*min(1.1,len*.24);
                    points.add(a.add(dir.scale(x)).add(side.scale(bend)).add(0,.43*bend,0));
                }
                for (boolean edge:new boolean[]{false,true})
                    ribbon(points,.30*gain,.85*gain,-1,0,0,edge);
            }
        }
    }
}
