package net.createrealtrain.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Project a voxel-sized spray from outside the train. Keep only the outermost triangle
 * under each texel, even when the glass, shell and lettering are separate draw calls.
 * This runs once per impact. The resulting quads live in the struck part's coordinates.
 */
public final class ImpactPrint {
    public static final int LIFETIME = 15 * 20;
    private static final int SIZE = 72;
    private static final int[] RED = {0xff490407,0xff680508,0xff8c090d,0xffae0b11,0xffce1921};
    private final int[] ink = new int[SIZE * SIZE];
    private final float[] depth = new float[SIZE * SIZE];
    private final int[] owner = new int[SIZE * SIZE];
    private final float[] du = new float[SIZE * SIZE], dv = new float[SIZE * SIZE];
    private final boolean side;
    private final int sign;
    private final float pitch, left, bottom;

    public record Patch(int group, int color, float u, float y, float depth, float halfWidth,
                        float halfHeight, float slopeU, float slopeY) {}

    public ImpactPrint(boolean side, int sign, float u, float y, float force, long seed) {
        this.side = side;
        this.sign = sign;
        pitch = .031f + .028f * force;
        left = u - SIZE * .5f * pitch;
        bottom = y - SIZE * .5f * pitch;
        var r = new Random(seed);
        // Several overlapping lobes, radial jets, satellite drops and streaks down the panel.
        oval(0, 0, 7, 9, 1);
        int jets = 12+r.nextInt(15);
        for (int i = 0; i < jets; i++) {
            double angle = r.nextDouble() * Math.PI * 2;
            double dx = Math.cos(angle), dy = Math.sin(angle);
            double size = 2 + r.nextDouble() * 4, reach = 8 + r.nextDouble() * 18;
            oval(dx*7, dy*8, size, size*.85, 1+r.nextInt(3));
            double drift=0, slope=r.nextGaussian()*.17;
            for (int d = 9; d < reach; d++) {
                drift+=slope+r.nextGaussian()*.26;
                if (d > 14 && r.nextFloat() < .28f) continue;
                double rad = .52 + 2.4 * (1 - d/reach);
                oval(dx*d-dy*drift, dy*d+dx*drift, rad, rad, 1+r.nextInt(2));
            }
        }
        for (int i = 0; i < 100; i++) {
            double size = .55 + r.nextDouble() * 1.15;
            oval(r.nextGaussian()*15, r.nextGaussian()*14, size, size, r.nextInt(4));
        }
        int runs=3+r.nextInt(8);
        for (int i = 0; i < runs; i++) {
            double x=r.nextDouble()*20-10, width=.68+r.nextDouble()*.87;
            int length=9+r.nextInt(24);
            for (int j=3; j<length; j++) {
                x+=r.nextGaussian()*.19;
                oval(x,-j,width*(1-.34*j/length),1.2,1);
            }
            oval(x,-length,width*1.18,width*1.53,2);
        }
        for (int i = 0; i < 15; i++)
            oval(r.nextGaussian()*5, r.nextGaussian()*5, .8+r.nextDouble()*2, 1+r.nextDouble()*3, r.nextInt(5));
    }

    private void oval(double x, double y, double w, double h, int tint) {
        x += SIZE*.5;
        y += SIZE*.5;
        for (int j = Math.max(0,(int)(y-h)); j < SIZE && j <= y+h; j++)
            for (int i = Math.max(0,(int)(x-w)); i < SIZE && i <= x+w; i++) {
                double a = (i+.5-x)/w, b = (j+.5-y)/h;
                if (a*a+b*b <= 1) ink[j*SIZE+i] = RED[tint];
            }
    }

    /** Mesh format: four XYZUV vertices per face and one outward normal. */
    public void project(int group, float[] vertices, float[] normals) {
        int axis = side ? 0 : 2;
        for (int v = 0, n = 0; v < vertices.length; v += 20, n += 3) {
            if (normals[n+axis]*sign < .25f) continue;
            float far = Math.max(Math.max(vertices[v+axis]*sign,vertices[v+5+axis]*sign),
                                 Math.max(vertices[v+10+axis]*sign,vertices[v+15+axis]*sign));
            if (far < (side ? 2.43f : 16.68f)) continue;
            triangle(group, vertices, axis, v, v+5, v+10);
            triangle(group, vertices, axis, v, v+10, v+15);
        }
    }

    private void triangle(int group, float[] v, int axis, int a, int b, int c) {
        int u = 2-axis;
        float x0=v[a+u], y0=v[a+1], z0=v[a+axis]*sign;
        float x1=v[b+u], y1=v[b+1], x2=v[c+u], y2=v[c+1];
        int minX=Math.max(0,(int)((Math.min(x0,Math.min(x1,x2))-left)/pitch));
        int maxX=Math.min(SIZE-1,(int)((Math.max(x0,Math.max(x1,x2))-left)/pitch));
        int minY=Math.max(0,(int)((Math.min(y0,Math.min(y1,y2))-bottom)/pitch));
        int maxY=Math.min(SIZE-1,(int)((Math.max(y0,Math.max(y1,y2))-bottom)/pitch));
        if (minX>maxX || minY>maxY) return;
        x1-=x0; x2-=x0; y1-=y0; y2-=y0;
        float det=x1*y2-y1*x2;
        if (Math.abs(det)<1e-7f) return;
        float z1=v[b+axis]*sign-z0, z2=v[c+axis]*sign-z0;
        float sx=(z1*y2-z2*y1)/det, sy=(x1*z2-x2*z1)/det;
        for (int j=minY; j<=maxY; j++) for (int i=minX; i<=maxX; i++) {
            int p=j*SIZE+i;
            if (ink[p]==0) continue;
            float x=left+(i+.5f)*pitch-x0, y=bottom+(j+.5f)*pitch-y0;
            float s=(x*y2-y*x2)/det, t=(y*x1-x*y1)/det;
            if (s<-.00001f || t<-.00001f || s+t>1.00001f) continue;
            float d=z0+z1*s+z2*t;
            if (d<=depth[p] || d<(side?2.43f:16.68f)) continue;
            depth[p]=d;
            owner[p]=group;
            du[p]=sx;
            dv[p]=sy;
        }
    }

    /** Merge adjacent texels only on the same coplanar surface and moving part. */
    public List<Patch> patches() {
        var result=new ArrayList<Patch>();
        for (int p=0; p<ink.length; ) {
            if (depth[p]==0) { p++; continue; }
            int end=p+1;
            while (end%SIZE!=0 && ink[end]==ink[p] && owner[end]==owner[p]
                    && Math.abs(du[end]-du[p])<.0001f && Math.abs(dv[end]-dv[p])<.0001f
                    && Math.abs(depth[end]-depth[p]-(end-p)*pitch*du[p])<.0005f) end++;
            float w=(end-p)*pitch*.5f;
            result.add(new Patch(owner[p],ink[p],left+(p%SIZE)*pitch+w,bottom+(p/SIZE+.5f)*pitch,
                sign*(depth[p]+(w-pitch*.5f)*du[p]+.006f),w,pitch*.5f,sign*du[p],sign*dv[p]));
            p=end;
        }
        return result;
    }
}
