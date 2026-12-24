package il.boiler.demo;

/** Local duration editor. Angles are clockwise from twelve o'clock. */
final class DurationDial {
    static final int STEP=5, MIN=1, DEFAULT=0, MAX=(int)(BoilerControl.MAX/60), DIAL_MAX=120;
    static final float ARC=360f;
    private static final float SEAM_ZONE=12f;
    private int minutes=DEFAULT;
    private float lastAngle, dragAngle;
    private boolean tracking;
    static boolean valid(int minutes){return minutes>=MIN&&minutes<=MAX;}
    int value(){return minutes;}
    boolean set(int value){if((value!=0&&!valid(value))||value==minutes)return false;minutes=value;return true;}
    boolean step(int direction){return set(Math.max(0,Math.min(DIAL_MAX,Math.min(DIAL_MAX,minutes)+direction*STEP)));}
    static float degrees(float m){return Math.max(0,Math.min(DIAL_MAX,m))*3f;}
    static int minuteAt(float a){return STEP*Math.round(Math.max(0,Math.min(ARC,a))/3f/STEP);}
    private static boolean seam(float a){return a<=SEAM_ZONE||a>=ARC-SEAM_ZONE;}
    private float seamSide(float a){return seam(a)?(minutes>=DIAL_MAX/2?ARC:0f):a;}
    boolean pick(float a){return set(minuteAt(seamSide(a)));}
    void begin(float a){lastAngle=a;dragAngle=seamSide(a);tracking=true;}
    void end(){tracking=false;}
    boolean move(float a){
        if(!tracking){begin(a);return false;}
        float delta=(a-lastAngle+540)%360-180;
        lastAngle=a;
        // Hold a boundary at twelve o’clock. Never wrap 120 to 0 mid-drag.
        dragAngle=Math.max(-30f,Math.min(ARC+30f,dragAngle+delta));
        return set(minuteAt(dragAngle));
    }
    static float angle(float dx,float dy){return ((float)Math.toDegrees(Math.atan2(dx,-dy))+360f)%360f;}
}
