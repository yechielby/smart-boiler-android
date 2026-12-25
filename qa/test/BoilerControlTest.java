package il.boiler.demo;

import java.io.IOException;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;
import static il.boiler.demo.BoilerControl.Action.*;

public class BoilerControlTest {
    private static final long T=1760000000000L;
    final List<String> calls=new ArrayList<>();
    final Queue<TuyaClient.Snapshot> snapshots=new ArrayDeque<>();
    final Set<String> broken=new HashSet<>();
    boolean watch;long wait;int attempts;Boolean together;
    final BoilerControl.Device dev=new BoilerControl.Device(){
        private void log(String call)throws IOException{calls.add(call);if(broken.contains(call))throw new IOException();}
        public TuyaClient.Snapshot read()throws IOException{log("read");if(snapshots.isEmpty())throw new IOException();return snapshots.remove();}
        public void relay(boolean b)throws IOException{log("relay:"+b);}
        public void timer(long n)throws IOException{log("timer:"+n);}
        public void start(long n)throws IOException{log("start:"+n);}
    };
    final BoilerControl.State state=new BoilerControl.State(){
        public boolean watching(){return watch;}
        public void watch(boolean w){watch=w;}
        public long waitFromAttempt(){return wait;}
        public long interval(){return 240000;}
        public void recordAttempt(){attempts++;}
        public void startsTogether(boolean ok){together=ok;}
    };
    final BoilerControl c=new BoilerControl(dev,state,x->{},()->{});
    void assertCalls(String... items){assertEquals(Arrays.asList(items),calls);}
    void q(Boolean on,long relay,long server,long timerAt,long seconds){
        long ms=Boolean.TRUE.equals(on)&&seconds>0&&timerAt>=relay?Math.max(0,seconds*1000-server+timerAt):0;
        snapshots.add(new TuyaClient.Snapshot(on,T+relay,T+server,ms,T+timerAt,seconds,"off"));
    }
    void offOld(){q(false,-300000,0,-300000,0);}
    @Test public void startSendsOneMessageThenFreshReport() {
        offOld();q(true,100,300,200,1800);
        assertFalse(c.execute(ON).alarm);assertTrue(watch);assertEquals(1,attempts);
        assertEquals(Boolean.TRUE,together);assertCalls("read","start:1800","read");
    }
    @Test public void eachSelectedDurationUsesSecondsAndExactVerifiedValue(){
        for(long duration:new long[]{60,1800,3600,5400,7200,8220,86400}){
            BoilerControlTest test=new BoilerControlTest();test.offOld();test.q(true,100,300,200,duration);
            assertFalse(test.c.execute(ON,duration).alarm);assertTrue(test.watch);assertEquals(1,test.attempts);
            test.assertCalls("read","start:"+duration,"read");
        }
    }
    @Test public void switchThatDropsTheCountdownGetsItSeparatelyAndIsRemembered(){
        offOld();for(int i=1;i<4;i++)q(true,100,100+i*100,-300000,0);q(true,100,800,700,1800);
        assertFalse(c.execute(ON).alarm);assertTrue(watch);assertEquals(Boolean.FALSE,together);
        assertCalls("read","start:1800","read","read","read","timer:1800","read");
    }
    @Test public void failedStartNeverCountsAsAnAnswerAboutTheSwitch(){
        offOld();broken.add("start:1800");q(false,100,200,130,0);q(false,100,350,300,0);
        assertTrue(c.execute(ON).alarm);assertNull(together);
    }
    @Test public void invalidStartDurationNeverReadsOrWrites(){
        for(long duration:new long[]{-60,0,59,61,86401,86460,Long.MAX_VALUE})assertFalse(c.execute(ON,duration).alarm);
        assertCalls();assertFalse(watch);assertEquals(0,attempts);
    }
    @Test public void anotherCountdownDoesNotVerifySelectedStartAndRollsBack(){
        offOld();q(true,100,300,200,1800);q(true,100,400,200,1800);q(true,100,500,200,1800);
        q(true,100,600,200,1800);q(true,100,700,200,1800);q(true,100,800,200,1800);
        q(false,900,1000,960,0);q(false,900,1100,960,0);
        assertTrue(c.execute(ON,7200).alarm);assertFalse(watch);
        assertCalls("read","start:7200","read","read","read","timer:7200","read","read","read","relay:false","read","timer:0","read");
    }
    @Test public void unconfirmedTimerRollsBackAndAlarms() {
        offOld();q(false,100,200,130,0);broken.add("start:1800");q(false,100,350,300,0);
        assertTrue(c.execute(ON).alarm);assertFalse(watch);assertEquals(1,attempts);
        assertCalls("read","start:1800","relay:false","read","timer:0","read");
    }
    @Test public void ambiguousFirstWriteStillAttemptsOff() {
        offOld();broken.add("start:1800");q(false,100,200,130,0);q(false,100,300,260,0);
        assertTrue(c.execute(ON).alarm);assertFalse(watch);
        assertCalls("read","start:1800","relay:false","read","timer:0","read");
    }
    @Test public void failedOffKeepsPossibleCutoff() {
        offOld();broken.add("start:1800");broken.add("relay:false");
        q(true,100,200,130,1780);q(true,100,300,130,1780);q(true,100,400,130,1780);
        assertTrue(c.execute(ON).alarm);assertTrue(watch);
        assertCalls("read","start:1800","relay:false","read","read","read");
    }
    @Test public void staleReportCannotVerifyStart() {
        offOld();offOld();offOld();offOld();q(false,100,200,120,0);q(false,100,300,240,0);
        assertTrue(c.execute(ON).alarm);assertFalse(watch);
        assertCalls("read","start:1800","read","read","read","relay:false","read","timer:0","read");
    }
    @Test public void startTurnsOnOnlyFromKnownOffAndDisarmed() {
        q(false,-300000,0,-300000,-1);assertFalse(c.execute(ON).alarm);assertCalls("read");
    }
    @Test public void startRespectsRecentPhysicalOffEvenWithoutLocalHistory() {
        q(false,-4000,0,-4000,0);BoilerControl.Result result=c.execute(ON);assertFalse(result.alarm);assertEquals(236L,result.waitSeconds);assertEquals(0,attempts);assertCalls("read");
    }
    @Test public void startStillWaitsAfterEmergency() {
        wait=235000;offOld();BoilerControl.Result result=c.execute(ON);assertFalse(result.alarm);assertEquals(235L,result.waitSeconds);assertCalls("read");
    }
    @Test public void extendUsesFreshRemainingNotOriginalDuration() {
        q(true,-300000,0,-20000,120);q(true,-300000,350,250,400);
        assertFalse(c.execute(EXTEND).alarm);assertTrue(watch);assertEquals(0,attempts);
        assertCalls("read","timer:400","read");
    }
    @Test public void extendWhenOffClearsButNeverArms() {
        q(false,-500,0,-1000,300);q(false,-500,100,70,0);
        assertFalse(c.execute(EXTEND).alarm);assertFalse(watch);assertCalls("read","timer:0","read");
    }
    @Test public void extendWhenDisarmedDoesNotWrite() {
        q(true,-1000,0,-1000,0);assertTrue(c.execute(EXTEND).alarm);assertCalls("read");
    }
    @Test public void extendNearExpiryDoesNotWrite() {
        q(true,-10000,0,-5000,10);assertFalse(c.execute(EXTEND).alarm);assertCalls("read");
    }
    @Test public void extendThatRacesOffTriesToClear() {
        q(true,-300000,0,-20000,120);q(false,100,400,250,400);q(false,100,500,250,400);q(false,100,600,550,0);
        assertTrue(c.execute(EXTEND).alarm);assertFalse(watch);
        assertCalls("read","timer:400","read","read","timer:0","read");
    }
    @Test public void shortenUsesFreshRemainingMinusFiveMinutes() {
        q(true,-300000,0,-20000,500);q(true,-300000,350,250,180);
        assertFalse(c.execute(SHORTEN).alarm);assertTrue(watch);assertEquals(0,attempts);
        assertCalls("read","timer:180","read");
    }
    @Test public void smallTimerDoesNotWriteAndRequestsOffConfirmation() {
        q(true,-300000,0,-20000,370);
        assertTrue(c.execute(SHORTEN).confirmShortenOff);assertTrue(watch);assertEquals(0,attempts);assertCalls("read");
    }
    @Test public void shortenedTimerOfExactlyOneMinuteIsAllowed() {
        q(true,-300000,0,-20000,380);q(true,-300000,350,250,60);
        assertFalse(c.execute(SHORTEN).confirmShortenOff);assertCalls("read","timer:60","read");
    }
    @Test public void confirmedShortenOffReadsBeforeStop() {
        q(true,-300000,0,-20000,370);assertTrue(c.execute(SHORTEN).confirmShortenOff);
        q(true,-300000,200,-20000,370);q(false,300,400,310,0);q(false,300,700,650,0);
        assertFalse(c.execute(SHORTEN_OFF).alarm);assertFalse(watch);assertEquals(1,attempts);
        assertCalls("read","read","relay:false","read","timer:0","read");
    }
    @Test public void confirmingDoesNotTurnOffIfTimerChangedOrMinimumWaitStillApplies() {
        q(true,-300000,0,-20000,370);assertTrue(c.execute(SHORTEN).confirmShortenOff);
        q(true,-300000,100,-20,1800);assertFalse(c.execute(SHORTEN_OFF).alarm);assertEquals(0,attempts);
        q(true,-4000,200,-2000,300);assertFalse(c.execute(SHORTEN_OFF).alarm);assertEquals(0,attempts);
        assertCalls("read","read","read");
    }
    @Test public void shortenNeverWritesWithoutArmedTimer() {
        q(true,-500,0,-100,0);assertTrue(c.execute(SHORTEN).alarm);assertCalls("read");
    }
    @Test public void shorteningWithUnverifiedOffPreservesPossibleCutoff() {
        q(true,-300000,0,-20000,360);q(true,-300000,100,-20000,360);q(true,-300000,200,-20000,360);q(true,-300000,300,-20000,360);
        assertTrue(c.execute(SHORTEN_OFF).alarm);assertTrue(watch);assertCalls("read","relay:false","read","read","read");
    }
    @Test public void pollingClearsReportedOffTimer() {
        watch=true;q(false,-500,0,-1000,300);q(false,-500,100,70,0);
        assertTrue(c.execute(READ).alarm);assertFalse(watch);assertCalls("read","timer:0","read");
    }
    @Test public void pollingArmedThenMissingWhileOnAlarms() {
        q(true,-500,0,-200,300);assertFalse(c.execute(READ).alarm);assertTrue(watch);
        q(true,-500,500,300,0);assertTrue(c.execute(READ).alarm);assertTrue(watch);assertCalls("read","read");
    }
    @Test public void pollingConnectionFailureAlarmsWhenWatching() {
        watch=true;assertTrue(c.execute(READ).alarm);assertTrue(watch);assertCalls("read");
    }
    @Test public void ordinaryOffWaitsAfterRecentOnButEmergencyDoesNot() {
        q(true,-500,0,-200,300);assertFalse(c.execute(OFF).alarm);assertCalls("read");
        q(true,-500,0,-200,300);q(false,100,200,110,0);q(false,100,400,320,0);
        assertFalse(c.execute(EMERGENCY).alarm);assertEquals(1,attempts);assertFalse(watch);
        assertCalls("read","read","relay:false","read","timer:0","read");
    }
    @Test public void duplicateEmergencyOffDoesNotReanchorCooldown() {
        offOld();assertFalse(c.execute(EMERGENCY).alarm);assertEquals(0,attempts);assertCalls("read");
    }
}
