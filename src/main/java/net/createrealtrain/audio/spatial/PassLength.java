package net.createrealtrain.audio.spatial;

import net.createrealtrain.E235Layout;

/** Preserve the recording's pitch, nose and tail. The 11-car CRT consist is 66 m longer. */
final class PassLength {
    static final int EXTRA = (E235Layout.CAR_PITCH-20)*11*1440; // samples per metre at 48 kHz, 120 km/h
    private static final int JOIN = 360000; // 7.50 s, matching level and no axle transient in either channel
    private static final int FADE = 5760;
    private static final double[] IN = new double[FADE];
    static {
        for (int i=0;i<FADE;i++) IN[i]=Math.sin(Math.PI*.5*i/(FADE-1));
    }

    private PassLength() {}

    static double sample(short[] stereo,int frame,int channel) {
        int p=frame*2+channel;
        if (frame<JOIN) return stereo[p];
        int t=frame-JOIN;
        if (t>=FADE) return stereo[p-2*EXTRA];
        return stereo[p]*IN[FADE-1-t]+stereo[p-2*EXTRA]*IN[t];
    }
}
