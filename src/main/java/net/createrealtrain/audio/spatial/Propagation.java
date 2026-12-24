package net.createrealtrain.audio.spatial;

/** Game coordinates, metre per block. The OpenAL listener owns orientation and panning. */
public final class Propagation {
    private Propagation(){}
    public static double ramp(double x,double a,double b) {
        double t=Math.clamp((x-a)/(b-a),0,1);
        return t*t*(3-2*t);
    }
    /** Positive radial speed means receding. Listener motion is projected independently. */
    public static double doppler(double sourceRadial,double earRadial) {
        double a=Math.clamp(sourceRadial,-68,68), b=Math.clamp(earRadial,-68,68);
        return Math.clamp((343+b)/(343+a),.77,1.28);
    }
    public static double attenuation(double distance) {
        return Math.pow(1+distance*distance/48,-.52)*ramp(distance,55,38);
    }
    // Match the 120 km/h recording to nose position, then let the source follow train speed.
    public static final double NOSE_TIME = 2.23;
    public static final double PASS_LEAD = NOSE_TIME * (120 / 3.6);
    public static double passRate(double kmh) {
        return Math.clamp(kmh / 120, .50, 1.36);
    }
    public static double passOffset(double ahead) {
        return Math.clamp(NOSE_TIME - ahead * (3.6/120), 0, NOSE_TIME);
    }
    public static double passMix(double kmh,double distance) {
        return ramp(kmh,80,118.5) * ramp(distance,48,9);
    }
    public static double passLevel(double distance) {
        return Math.min(1,6 / Math.max(1,distance)) * ramp(distance,48,18);
    }
    public static double fast(double kmh) {
        return ramp(kmh,105,118.5);
    }
    public static double mix(double kmh,boolean motor,boolean high) {
        double blend=fast(kmh);
        double v=ramp(kmh,29,57);
        return (high?blend:1-blend)*v*(motor?.36+.31*blend:.19+.17*blend);
    }
}
