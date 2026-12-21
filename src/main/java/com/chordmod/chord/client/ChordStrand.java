package com.chordmod.chord.client;

import net.minecraft.world.phys.Vec3;
import java.util.List;
import static java.lang.Math.*;

final class ChordStrand {
    static final Vec3 Y=new Vec3(0,1,0), X=new Vec3(1,0,0);

    // Low-pass the signed turn along the strip. Straight sections relax to zero roll.
    static double bankAngle(double previous,Vec3 tangent,Vec3 dir,Vec3 normal) {
        if (tangent==null) return 0;
        double bend=dir.subtract(tangent).dot(normal);
        return previous*.72+.28*atan(9*bend);
    }
    // Solve sinh(u)/u = horizontal arc ratio, then invert arc length.
    static Vec3[] chain(Vec3 start, Vec3 end, double length, int n) {
        Vec3 d=end.subtract(start);
        double h=d.horizontalDistance(), y=d.y;
        Vec3[] path=new Vec3[n+1];
        path[0]=start;
        path[n]=end;
        if (length<=d.length()+1e-6 || h<1e-5) {
            for (int i=1;i<n;i++) {
                double t=(double)i/n;
                path[i]=start.lerp(end,t);
                if (length>d.length()+1e-6)
                    path[i]=new Vec3(path[i].x,start.y+abs(length*t-(length-y)/2)-(length-y)/2,path[i].z);
            }
            return path;
        }
        double ratio=sqrt(length*length-y*y)/h, lo=0, hi=40;
        for (int i=0;i<44;i++) {
            double u=(lo+hi)/2;
            if (sinh(u)/u<ratio) lo=u; else hi=u;
        }
        double a=h/(2*hi), s0=(y/tanh(hi)-length)/2;
        for (int i=1;i<n;i++) {
            double s=s0+length*i/n;
            double x=a*(asinh(s/a)-asinh(s0/a));
            path[i]=start.add(d.x*x/h,hypot(a,s)-hypot(a,s0),d.z*x/h);
        }
        return path;
    }

    private static double asinh(double x) {
        return copySign(log(abs(x)+hypot(x,1)),x);
    }

    static Vec3[] sample(List<Vec3> points,int n) {
        double[] lengths=new double[points.size()];
        for (int i=1;i<points.size();i++)
            lengths[i]=lengths[i-1]+points.get(i).distanceTo(points.get(i-1));
        double total=lengths[lengths.length-1];
        if (total<.001) return new Vec3[0];
        Vec3[] path=new Vec3[n+1];
        for (int i=0,k=1;i<=n;i++) {
            double s=total*i/n;
            while (k<lengths.length-1 && (lengths[k]<s || lengths[k]==lengths[k-1])) k++;
            path[i]=points.get(k-1).lerp(points.get(k),(s-lengths[k-1])/max(1e-10,lengths[k]-lengths[k-1]));
        }
        return path;
    }

    static int mix(int a,int b,double t) {
        t=max(0,min(1,t));
        int c=0;
        for (int shift=0;shift<24;shift+=8)
            c|=(int)(((a>>shift)&255)*(1-t)+((b>>shift)&255)*t)<<shift;
        return c;
    }

    // Rodrigues rotation around the common perpendicular. Keep the normal at exact reversal.
    static Vec3 transport(Vec3 n,Vec3 old,Vec3 next) {
        Vec3 v=old.cross(next);
        double c=old.dot(next);
        if (c>-.99999) n=n.add(v.cross(n)).add(v.cross(v.cross(n)).scale(1/(1+c)));
        return n.subtract(next.scale(next.dot(n))).normalize();
    }
}
