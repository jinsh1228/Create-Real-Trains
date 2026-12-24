package net.createrealtrain.client;

import java.util.Arrays;

/** Run with the game-independent BloodFlow class on the class path. */
public final class BloodFlowQa {
    public static void main(String[] args) {
        testVariation();
        testCorner();
        float last=0;
        for (float[] size:new float[][]{{.6f,1.8f},{.9f,2.9f},{16,8}}) {
            float litres=BloodFlow.litres(size[0],size[1]);
            if (litres<=last || litres>48) throw new AssertionError("Mob scale");
            last=litres;
            for (int terrain=0;terrain<3;terrain++) {
                var flow=new BloodFlow(litres,11);
                Arrays.fill(flow.surface,(byte)1);
                int n=BloodFlow.SIZE;
                for (int k=0;k<n*n;k++) {
                    float x=Math.abs(k%n-n*.5f)*flow.step;
                    if (terrain==1) flow.surface[k]=(byte)(Math.abs(x-.966)<.12?34:x<1.37?14:1);
                    if (terrain==2 && k%n==38) flow.surface[k]=0;
                }
                flow.splash(litres,0,1,1.09f,13L);
                int first=0;
                for (int tick=0;tick<=65;tick++) {
                    flow.advance(tick);
                    int wet=0;
                    double total=0;
                    for (int i=0;i<n*n;i++) {
                        float thickness=flow.film[i];
                        if (thickness<0 || !Float.isFinite(thickness) || flow.surface[i]==0 && thickness!=0)
                            throw new AssertionError("Invalid film or leak into a wall");
                        if (thickness>=BloodFlow.VISIBLE) wet++;
                        total+=thickness*flow.step*flow.step;
                    }
                    if (Math.abs(total-litres)>.00005) throw new AssertionError("Volume changed");
                    if (tick==0) first=wet;
                    if (tick==65) {
                        if (wet<first*1.5) throw new AssertionError("No spread");
                        System.out.printf("litres=%.3f terrain=%d area=%.2f -> %.2f%n",
                            litres,terrain,first*flow.step*flow.step,wet*flow.step*flow.step);
                    }
                }
            }
        }
    }

    private static BloodFlow spill(long seed,float dir) {
        var flow=new BloodFlow(2,seed);
        Arrays.fill(flow.surface,(byte)1);
        flow.splash(2,0,dir,1,seed);
        for (int i=0;i<64;i++) flow.advance(i);
        return flow;
    }

    private static void testVariation() {
        var a=spill(27,1);
        if (!Arrays.equals(a.film,spill(27,1).film)) throw new AssertionError("Unstable surface");
        var b=spill(83,1);
        var reverse=spill(27,-1);
        int changed=0;
        double along=0;
        for (int i=0;i<BloodFlow.CELLS;i++) {
            if ((a.film[i]>=BloodFlow.VISIBLE)!=(b.film[i]>=BloodFlow.VISIBLE)) changed++;
            along+=(a.film[i]-reverse.film[i])*(i/BloodFlow.SIZE-BloodFlow.SIZE/2);
        }
        if (changed<125 || along<=0) throw new AssertionError("Outline or direction repeated "+changed+" "+along);
    }

    private static void testCorner() {
        var flow=new BloodFlow(2,31);
        int i=BloodFlow.SIZE+1;
        flow.surface[i]=flow.surface[i+BloodFlow.SIZE+1]=1;
        flow.surface[i+1]=34;
        flow.film[i]=10;
        for (int tick=0;tick<64;tick++) flow.advance(tick);
        if (flow.film[i]!=10) throw new AssertionError("Flow through a corner or up a rail");
    }
}
