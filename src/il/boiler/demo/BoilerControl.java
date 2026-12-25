package il.boiler.demo;

import java.io.IOException;

/** Serialized state machine. A command acknowledgement is never a device report. */
final class BoilerControl {
    static final long START=1800, EXTEND=300, MAX=86400, EXTEND_GUARD_MS=15000, MIN_SHORTEN=60;
    interface Device {
        TuyaClient.Snapshot read() throws Exception;
        void relay(boolean on) throws Exception;
        void timer(long seconds) throws Exception;
        /** ON and the countdown in a single message. */
        void start(long seconds) throws Exception;
    }
    interface State {
        boolean watching();
        void watch(boolean active) throws IOException;
        long waitFromAttempt();
        long interval();
        void recordAttempt() throws IOException;
        /** Whether the switch applied ON and the countdown from one message. Schedules depend on it. */
        void startsTogether(boolean confirmed);
    }
    interface Progress { void stage(String message); }
    interface Sleep { void waitForReport() throws InterruptedException; }
    enum Action { READ, ON, EXTEND, SHORTEN, SHORTEN_OFF, OFF, EMERGENCY }
    static final String PHYSICAL="בדקו מיד את המתג הפיזי. אם אין ודאות, כבו בו את הדוד ובדקו שאין טיימר פעיל.";
    static final class Result {
        final TuyaClient.Snapshot report;
        final String message;
        final boolean alarm, confirmShortenOff;
        final long waitSeconds;
        Result(TuyaClient.Snapshot report,String message,boolean alarm){this(report,message,alarm,false);}
        Result(TuyaClient.Snapshot report,String message,boolean alarm,boolean confirmShortenOff){
            this(report,message,alarm,confirmShortenOff,0);
        }
        Result(TuyaClient.Snapshot report,String message,boolean alarm,boolean confirmShortenOff,long waitSeconds){
            this.report=report;this.message=message;this.alarm=alarm;this.confirmShortenOff=confirmShortenOff;this.waitSeconds=waitSeconds;
        }
    }
    private final Device device;
    private final State state;
    private final Progress progress;
    private final Sleep sleep;
    private TuyaClient.Snapshot last;
    BoilerControl(Device device,State state,Progress progress,Sleep sleep){this.device=device;this.state=state;this.progress=progress;this.sleep=sleep;}
    private TuyaClient.Snapshot read() throws Exception {last=device.read();return last;}
    private Result note(String message){return new Result(last,message,false);}
    private Result alarm(String message){return new Result(last,message+"\n"+PHYSICAL,true);}
    private void valid(TuyaClient.Snapshot view) throws IOException {
        if(!view.hasRelay())throw new IOException("Unknown relay report");
    }
    static boolean validStart(long seconds){return seconds>=60&&seconds<=MAX&&seconds%60==0;}
    Result execute(Action action){return execute(action,START);}
    Result execute(Action action,long selectedSeconds){
        if(action==Action.ON&&!validStart(selectedSeconds))return note("משך חימום לא תקין. לא נשלחה פקודת הדלקה.");
        try{
            if(action!=Action.READ)progress.stage("קורא דיווח מ־Tuya…");
            if(action==Action.EMERGENCY)return emergency();
            TuyaClient.Snapshot before=read();valid(before);
            switch(action){
                case ON:return start(before,selectedSeconds);
                case EXTEND:return adjust(before,false,false);
                case SHORTEN:return adjust(before,true,false);
                case SHORTEN_OFF:return adjust(before,true,true);
                case OFF:return stop(before,false);
                default:return watch(before);
            }
        }catch(Exception ignored){
            if(action==Action.READ&&!state.watching())return note("לא התקבל דיווח תקין. בדקו את החיבור ל־Tuya.");
            return alarm(action==Action.READ?"לא התקבל דיווח תקין בזמן המעקב.":"לא ניתן היה להשלים את הפעולה או לאמת את התוצאה.");
        }
    }
    private long remainingWait(TuyaClient.Snapshot before){
        long wait=Math.max(state.waitFromAttempt(),state.interval()-(before.serviceTime-before.relayTime));
        return wait>0?(wait+999)/1000:0;
    }
    private Result waits(long seconds,String context){
        return new Result(last,context+"יש להמתין עוד "+seconds+" שניות לפני שינוי מצב רגיל.",false,false,seconds);
    }
    private Result start(TuyaClient.Snapshot before,long selectedSeconds) throws Exception {
        if(Boolean.TRUE.equals(before.relay)){
            return before.timerMillis>0?note("המתג כבר דווח כדולק. אפשר להוסיף זמן לטיימר קיים."):
                alarm("המתג דווח כדולק, אבל לא נקלט טיימר פעיל.");
        }
        if(!before.hasTimer())return note("לא התקבל דיווח תקין על הטיימר. לא נשלחה פקודת הדלקה.");
        if(before.timerSeconds>0){
            clearTimer(before);
            return alarm("התקבל דיווח על טיימר כשהמתג כבוי. נעשה ניסיון לבטלו. לא נשלחה פקודת הדלקה.");
        }
        long wait=remainingWait(before);if(wait>0)return waits(wait,"");
        // Persist the uncertainty BEFORE touching the relay. After a process kill, resuming will recheck.
        state.watch(true);state.recordAttempt();
        try{
            String minutes=selectedSeconds==60?"לדקה אחת":"ל־"+(selectedSeconds/60)+" דקות";
            progress.stage("שולח הדלקה "+minutes+"…");device.start(selectedSeconds);
            progress.stage("Tuya קיבלה את הפקודה. ממתין לדיווח המתג…");
            boolean together=confirmArmed(before,selectedSeconds,true);
            if(!together){
                // The switch may be ON without having taken the countdown. Send it once more on its own.
                if(!last.hasRelay()||!Boolean.TRUE.equals(last.relay)||last.relayTime<=before.relayTime)throw new IOException("Start not confirmed");
                progress.stage("ההדלקה דווחה בלי ספירה. שולח את הטיימר בנפרד…");device.timer(selectedSeconds);
                if(!confirmArmed(before,selectedSeconds,true))throw new IOException("Start not confirmed");
            }
            state.startsTogether(together);
            return note("דיווח Tuya: המתג דולק ונקלט טיימר "+minutes+".");
        }catch(Exception failure){
            progress.stage("ההדלקה או הטיימר לא אומתו. שולח פקודת כיבוי…");
            boolean cleaned=false;
            try{device.relay(false);}catch(Exception ignored){/* Packet may have reached device. Verify independently. */}
            try{
                progress.stage("בודק דיווח כיבוי לפני ביטול הטיימר…");
                if(confirmOff(before,true)){cleaned=clearTimer(last);if(cleaned)state.watch(false);}
            }catch(Exception ignored){}
            return alarm(cleaned?"טיימר ההדלקה לא אומת. התקבל דיווח כיבוי וביטול טיימר.":
                "טיימר ההדלקה לא אומת. נעשה ניסיון כיבוי, אך לא אומתו כיבוי וביטול טיימר. טיימר אפשרי לא יבוטל בלי דיווח כיבוי.");
        }
    }
    private Result adjust(TuyaClient.Snapshot before,boolean shorter,boolean confirmed) throws Exception {
        String action=shorter?"קיצור":"הארכה";
        if(Boolean.FALSE.equals(before.relay)){
            if(before.hasTimer()&&before.timerSeconds==0){state.watch(false);return note("המתג דווח ככבוי ואין טיימר לשנות.");}
            state.watch(true);boolean cleared=clearTimer(before);if(cleared)state.watch(false);
            return cleared?note("המתג דווח ככבוי. טיימר שנשאר בוטל."):alarm("המתג דווח ככבוי. לא אומת ביטול הטיימר.");
        }
        if(before.timerMillis<=0){
            // Never clear a timer while the relay is reported ON. A positive but unusable
            // report is not proof there is no live cutoff, and an explicit zero needs no write.
            return alarm("המתג דווח כדולק ללא ספירה תקפה. לא שונה הטיימר.");
        }
        state.watch(true);
        long remaining=(before.timerMillis+999)/1000;
        long target=remaining+(shorter?-EXTEND:EXTEND);
        if(shorter&&before.timerMillis-EXTEND*1000<MIN_SHORTEN*1000){
            long wait=remainingWait(before);if(wait>0)return waits(wait,"קיצור לפחות מדקה דורש כיבוי. ");
            if(confirmed)return stop(before,false);
            return new Result(last,"יישאר פחות מדקה. לא שונה הטיימר.",false,true);
        }
        if(confirmed)return note("הטיימר השתנה. לא בוצע כיבוי. לחצו שוב על −5 לקיצור.");
        if(!shorter&&before.timerMillis<=EXTEND_GUARD_MS)return note("הספירה קרובה לסיום. לא נשלחה הארכה.");
        if(target>MAX)return note("ההארכה חורגת מהמגבלה של המתג. לא נשלחה הארכה.");
        try{
            progress.stage("שולח "+action+" של 5 דקות…");device.timer(target);
            progress.stage("Tuya קיבלה פקודת "+action+". בודק דיווח חדש…");
            if(confirmArmed(before,target,false))return note("דיווח Tuya: נקלט "+(shorter?"קיצור":"עדכון להארכה")+" של 5 דקות והמתג עדיין מדווח כדולק.");
        }catch(Exception ignored){}
        try{
            TuyaClient.Snapshot after=read();
            if(after.hasRelay()&&Boolean.FALSE.equals(after.relay)&&clearTimer(after))state.watch(false);
        }catch(Exception ignored){}
        return alarm("שינוי הטיימר לא אומת. אל תסתמכו על הספירה.");
    }
    private Result emergency() throws Exception {
        TuyaClient.Snapshot before=null;
        try{before=read();valid(before);}catch(Exception ignored){before=null;}
        return stop(before,true);
    }
    private Result stop(TuyaClient.Snapshot before,boolean emergency) throws Exception {
        if(before!=null&&Boolean.FALSE.equals(before.relay)){
            if(before.hasTimer()&&before.timerSeconds==0){state.watch(false);return note("המתג כבר דווח ככבוי, ללא טיימר פעיל.");}
            state.watch(true);boolean cleared=clearTimer(before);if(cleared)state.watch(false);
            return cleared?note("המתג כבר דווח ככבוי ונקלט ביטול הטיימר."):alarm("המתג דווח ככבוי, אך ביטול הטיימר לא אומת.");
        }
        if(!emergency){long wait=remainingWait(before);if(wait>0)return waits(wait,"");}
        // An already-off duplicate above never changes either cooldown anchor.
        // Do not let a local storage error block an emergency OFF attempt.
        boolean saved=true;
        try{state.watch(true);state.recordAttempt();}catch(IOException error){if(!emergency)throw error;saved=false;}
        progress.stage(emergency?"שולח פקודת כיבוי דחוף…":"שולח פקודת כיבוי…");
        try{device.relay(false);}catch(Exception ignored){/* Outcome is unknown, read even after HTTP failure. */}
        progress.stage("בודק דיווח כיבוי לפני ביטול הטיימר…");
        if(!confirmOff(before,true))return alarm("לא התקבל דיווח כיבוי תקין. טיימר אפשרי לא בוטל.");
        if(!clearTimer(last))return alarm("דווח שהמתג כבוי, אבל ביטול הטיימר לא אומת.");
        state.watch(false);
        return saved?note("דיווח Tuya: המתג כבוי ואין טיימר פעיל."):alarm("דווח כיבוי ללא טיימר, אבל נעילת ההפעלה בטלפון לא נשמרה.");
    }
    private Result watch(TuyaClient.Snapshot before) throws Exception {
        if(Boolean.FALSE.equals(before.relay)){
            if(before.hasTimer()&&before.timerSeconds>0){
                state.watch(true);
                if(!clearTimer(before))return alarm("המתג דווח ככבוי עם טיימר. ביטול הטיימר לא אומת.");
                state.watch(false);
                return alarm("המתג דווח ככבוי עם טיימר. התקבל דיווח על ביטול הטיימר.");
            }
            if(state.watching()&&!before.hasTimer())return alarm("דווח כיבוי, אבל אין דיווח תקין על מצב הטיימר.");
            state.watch(false);
        }else if(before.timerMillis>0){state.watch(true);}
        else if(state.watching()){return alarm("המתג עדיין מדווח כדולק, אך לא התקבל טיימר פעיל או אישור כיבוי.");}
        else if(before.hasTimer()&&before.timerSeconds==0){return alarm("המתג דווח כדולק ללא טיימר פעיל.");}
        return note("");
    }
    private boolean confirmArmed(TuyaClient.Snapshot before,long target,boolean started) throws Exception {
        for(int i=0;i<3;i++){
            if(i>0)sleep.waitForReport();
            TuyaClient.Snapshot s=read();
            if(s.hasRelay()&&Boolean.FALSE.equals(s.relay)&&s.relayTime>before.relayTime)return false;
            if(s.hasRelay()&&Boolean.TRUE.equals(s.relay)&&s.hasTimer()&&s.timerMillis>0&&
                s.timerTime>before.timerTime&&s.timerTime>=before.serviceTime-3000&&s.timerSeconds==target&&
                (started?s.relayTime>before.relayTime&&s.relayTime>=before.serviceTime-3000:s.relayTime==before.relayTime))return true;
        }
        return false;
    }
    private boolean confirmOff(TuyaClient.Snapshot before,boolean newer) throws Exception {
        for(int i=0;i<3;i++){
            if(i>0)sleep.waitForReport();
            TuyaClient.Snapshot s=read();
            if(s.hasRelay()&&Boolean.FALSE.equals(s.relay)&&
                (before!=null?(!newer||s.relayTime>before.relayTime)&&s.relayTime>=before.serviceTime-3000:
                    s.serviceTime-s.relayTime<=10000))return true;
        }
        return false;
    }
    private boolean clearTimer(TuyaClient.Snapshot off) throws Exception {
        if(!off.hasRelay()||!Boolean.FALSE.equals(off.relay))return false;
        progress.stage("שולח ביטול טיימר…");
        try{device.timer(0);}catch(Exception ignored){/* A newer report can confirm delivery. */}
        progress.stage("בודק דיווח ביטול טיימר…");
        for(int i=0;i<3;i++){
            if(i>0)sleep.waitForReport();
            TuyaClient.Snapshot s=read();
            if(s.hasRelay()&&Boolean.TRUE.equals(s.relay))return false;
            if(s.hasRelay()&&Boolean.FALSE.equals(s.relay)&&s.hasTimer()&&s.timerSeconds==0&&
                (off.hasTimer()&&off.timerSeconds==0||s.timerTime>off.timerTime&&s.timerTime>=off.serviceTime-3000))return true;
        }
        return false;
    }
}
