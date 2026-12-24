package il.boiler.demo;

import static org.junit.Assert.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import java.io.IOException;
import java.time.*;
import java.util.*;
import org.json.*;

@RunWith(RobolectricTestRunner.class) @Config(manifest=Config.NONE,sdk=34)
public class TimerEditorTest {
    private static final LocalDate DATE=LocalDate.of(2027,1,21);
    private static final Clock CLOCK=Clock.fixed(Instant.parse("2027-01-21T03:00:00Z"),ZoneOffset.UTC);
    private static final String NAME="BY-123456789ab";
    private static LocalTime time(String s){return LocalTime.parse(s);}
    private static TimerEditor.Plan once(String on,String off){return new TimerEditor.Plan(NAME,null,DATE,on==null?null:time(on),off==null?null:time(off),on!=null);}
    private static TimerEditor.Plan weekly(String on,String off){return new TimerEditor.Plan(NAME,"0000100",null,time(on),time(off),true);}
    private static boolean has(List<String> problems,String detail){return problems.stream().anyMatch(x->x.contains(detail));}
    private static ScheduleBook.Rule row(String id,TimerEditor.Spec s,boolean enabled){return new ScheduleBook.Rule(id,s.alias,s.mask,ScheduleBook.ISRAEL,s.clock,s.date,s.on,enabled);}
    private static final class Fake implements TimerEditor.Server {
        final Map<String,ScheduleBook.Rule> rows=new LinkedHashMap<>();
        final List<String> writes=new ArrayList<>();
        boolean lostOff,loseOnReceipt,partial,updateFlips,cloneOnModify,reactivateOldOnClone,failDelete;
        int next=100;
        @Override public ScheduleBook schedules(){return new ScheduleBook(new ArrayList<>(rows.values()),partial);}
        @Override public String create(TimerEditor.Spec spec)throws Exception{
            String id=String.valueOf(next++);writes.add("create "+spec.on);
            if(!lostOff||spec.on)rows.put(id,row(id,spec,true));
            if(spec.on&&loseOnReceipt)throw new IOException("Response lost after write");
            return id;
        }
        @Override public void modify(String id,TimerEditor.Spec spec){
            writes.add("modify "+id);
            if(cloneOnModify&&spec.on){
                String replacement=String.valueOf(next++);rows.put(replacement,row(replacement,spec,true));
                if(reactivateOldOnClone)rows.put(id,row(id,TimerEditor.Spec.from(rows.get(id)),true));
                return;
            }
            rows.put(id,row(id,spec,updateFlips||rows.get(id).enabled));
        }
        @Override public void enable(String id,boolean enable){ScheduleBook.Rule r=rows.get(id);writes.add("enable "+id+" "+enable);rows.put(id,row(id,TimerEditor.Spec.from(r),enable));}
        @Override public void delete(String id){writes.add("delete "+id);if(!failDelete)rows.remove(id);}
    }
    private static ScheduleBook apply(Fake f,TimerEditor.Change change,ScheduleBook.Rule row,TimerEditor.Plan plan)throws Exception{
        return TimerEditor.apply(f,change,row,plan,CLOCK,4);
    }
    private static void blocked(Fake f,TimerEditor.Change change,ScheduleBook.Rule row,TimerEditor.Plan plan,String text)throws Exception{
        try{apply(f,change,row,plan);fail("should block");}catch(TimerEditor.Blocked e){assertTrue(e.getMessage(),e.getMessage().contains(text));}
    }
    @Test public void oneOffAndWeeklyJson()throws Exception{
        JSONObject once=once("07:10","07:15").on.json(null);
        assertEquals("20270121",once.getString("date"));assertEquals("0000000",once.getString("loops"));assertEquals("07:10",once.getString("time"));
        assertEquals("Asia/Jerusalem",once.getString("timezone_id"));assertFalse(once.has("timer_id"));
        assertEquals("switch_1",once.getJSONArray("functions").getJSONObject(0).getString("code"));
        JSONObject weekly=weekly("07:10","07:15").off.json("100");
        assertFalse(weekly.has("date"));assertEquals("0000100",weekly.getString("loops"));assertEquals("100",weekly.getString("timer_id"));
        assertEquals(Boolean.FALSE,weekly.getJSONArray("functions").getJSONObject(0).get("value"));
    }
    @Test public void rejectsMissingOrEarlierOffAndSubFourMinutes()throws Exception{
        Fake f=new Fake();
        try{once("07:10",null);fail("missing off");}catch(IllegalArgumentException expected){}
        blocked(f,TimerEditor.Change.SAVE,null,once("07:10","07:09"),"אחרי ההדלקה");
        blocked(f,TimerEditor.Change.SAVE,null,weekly("07:10","07:13"),"4 דקות");
        assertTrue(f.writes.isEmpty());
    }
    @Test public void fiveMinutesExactAllowedJustUnderBlocked()throws Exception{
        Fake f=new Fake();
        blocked(f,TimerEditor.Change.SAVE,null,once(null,"05:04"),"5 דקות");
        assertEquals(1,apply(f,TimerEditor.Change.SAVE,null,once(null,"05:05")).rules.size());
        assertEquals(Arrays.asList("create false"),f.writes);
    }
    @Test public void createsAndConfirmsOffBeforeOnForWeeklyPlan()throws Exception{
        Fake f=new Fake();ScheduleBook r=apply(f,TimerEditor.Change.SAVE,null,weekly("07:10","07:40"));
        assertEquals(Arrays.asList("create false","create true"),f.writes);
        TimerEditor.Rows p=TimerEditor.pairFor(r,f.rows.get("101"));assertNotNull(p);assertTrue(p.off.enabled);assertTrue(p.on.enabled);
    }
    @Test public void noOnIfOffNotConfirmed()throws Exception{
        Fake f=new Fake();f.lostOff=true;
        try{apply(f,TimerEditor.Change.SAVE,null,once("07:00","07:05"));fail();}catch(IOException expected){}
        assertEquals(Arrays.asList("create false"),f.writes);assertTrue(f.rows.isEmpty());
    }
    @Test public void unresolvedOnIsNotRetriedAndOffRemains()throws Exception{
        Fake f=new Fake();f.loseOnReceipt=true;
        try{apply(f,TimerEditor.Change.SAVE,null,once("07:00","07:05"));fail();}catch(IOException expected){}
        assertEquals(Arrays.asList("create false","create true"),f.writes);
        assertEquals(Boolean.FALSE,f.rows.get("100").on);assertTrue(f.rows.get("100").enabled);
    }
    @Test public void togglesAndEditsThenDeletesOnlyOn()throws Exception{
        Fake f=new Fake();apply(f,TimerEditor.Change.SAVE,null,once("07:00","08:00"));f.writes.clear();
        apply(f,TimerEditor.Change.SAVE,f.rows.get("101"),once("06:30","08:30"));
        assertEquals(Arrays.asList("enable 101 false","modify 100","modify 101","enable 101 true"),f.writes);
        f.writes.clear();apply(f,TimerEditor.Change.DISABLE,f.rows.get("101"),null);
        assertEquals(Arrays.asList("enable 101 false"),f.writes);assertTrue(f.rows.get("100").enabled);
        f.writes.clear();apply(f,TimerEditor.Change.ENABLE,f.rows.get("101"),null);
        assertEquals(Arrays.asList("enable 101 true"),f.writes);
        f.writes.clear();ScheduleBook deleted=apply(f,TimerEditor.Change.DELETE,f.rows.get("101"),null);
        assertNull(TimerEditor.find(deleted,"101"));assertTrue(TimerEditor.find(deleted,"100").enabled);
        assertEquals(Collections.singletonList("delete 101"),f.writes);
    }
    @Test public void changingOnlyOffDoesNotModifyOnOrMoveItsTime()throws Exception{
        Fake f=new Fake();apply(f,TimerEditor.Change.SAVE,null,once("16:00","17:00"));f.writes.clear();
        ScheduleBook saved=apply(f,TimerEditor.Change.SAVE,f.rows.get("101"),once("16:00","19:00"));
        assertEquals(Arrays.asList("enable 101 false","modify 100","enable 101 true"),f.writes);
        assertEquals(time("16:00"),TimerEditor.find(saved,"101").clock);
        assertEquals(time("19:00"),TimerEditor.find(saved,"100").clock);
    }
    @Test public void inPlaceOnEditRemovesOldOccurrenceAndLeavesOffUnchanged()throws Exception{
        Fake f=new Fake();apply(f,TimerEditor.Change.SAVE,null,once("16:00","19:00"));f.writes.clear();
        ScheduleBook saved=apply(f,TimerEditor.Change.SAVE,f.rows.get("101"),once("18:00","19:00"));
        assertEquals(Arrays.asList("enable 101 false","modify 101","enable 101 true"),f.writes);
        assertFalse(saved.rules.stream().anyMatch(r->Boolean.TRUE.equals(r.on)&&time("16:00").equals(r.clock)));
        assertEquals(time("18:00"),TimerEditor.find(saved,"101").clock);
        assertEquals(time("19:00"),TimerEditor.find(saved,"100").clock);
    }
    @Test public void replacingOnViaTuyaStopsWithNoAutomaticPermanentDeletion()throws Exception{
        Fake f=new Fake();apply(f,TimerEditor.Change.SAVE,null,once("16:00","19:00"));f.writes.clear();
        f.cloneOnModify=true;f.reactivateOldOnClone=true;
        blocked(f,TimerEditor.Change.SAVE,f.rows.get("101"),once("18:00","19:00"),"לא בוצעה מחיקה אוטומטית");
        assertEquals(Arrays.asList("enable 101 false","modify 101","enable 101 false"),f.writes);
        assertFalse(f.rows.get("101").enabled);assertTrue(f.rows.get("100").enabled);assertTrue(f.rows.get("102").enabled);
    }
    @Test public void duplicateLiveStartsBeforeSameOffAreVisibleInReadback(){
        Fake f=new Fake();f.rows.put("101",row("101",once("16:00","19:00").on,true));
        f.rows.put("102",row("102",once("18:00","19:00").on,true));f.rows.put("100",row("100",once("18:00","19:00").off,true));
        List<Instant> events=f.schedules().sharedOffStarts(CLOCK.instant());assertEquals(3,events.size());
        assertEquals(time("16:00"),events.get(0).atZone(ScheduleBook.ISRAEL).toLocalTime());
        assertEquals(time("18:00"),events.get(1).atZone(ScheduleBook.ISRAEL).toLocalTime());
        assertEquals(time("19:00"),events.get(2).atZone(ScheduleBook.ISRAEL).toLocalTime());
    }
    @Test public void disabledPairEditKeepsOnDisabled()throws Exception{
        Fake f=new Fake();apply(f,TimerEditor.Change.SAVE,null,once("07:00","08:00"));
        apply(f,TimerEditor.Change.DISABLE,f.rows.get("101"),null);f.writes.clear();
        apply(f,TimerEditor.Change.SAVE,f.rows.get("101"),once("07:25","08:30"));
        assertFalse(f.rows.get("101").enabled);assertTrue(f.rows.get("100").enabled);
        assertEquals(Arrays.asList("modify 100","modify 101"),f.writes);
    }
    @Test public void overlappingWindowAndNearExistingCommandBlocked()throws Exception{
        Fake f=new Fake();apply(f,TimerEditor.Change.SAVE,null,once("07:00","08:00"));f.writes.clear();
        TimerEditor.Plan inside=new TimerEditor.Plan("BY-ee000000000",null,DATE,time("07:20"),time("07:30"),true);
        blocked(f,TimerEditor.Change.SAVE,null,inside,"חופף");
        blocked(f,TimerEditor.Change.SAVE,null,once("08:03","08:10"),"4 דקות");assertTrue(f.writes.isEmpty());
    }
    @Test public void externalOffAllowedButCannotRemoveNeededOff()throws Exception{
        Fake f=new Fake();f.rows.put("33",new ScheduleBook.Rule("33","external",null,ScheduleBook.ISRAEL,time("07:10"),DATE,true,true));
        apply(f,TimerEditor.Change.SAVE,null,once(null,"07:25"));f.writes.clear();
        blocked(f,TimerEditor.Change.DELETE,f.rows.get("100"),null,"נחוץ");
        blocked(f,TimerEditor.Change.DISABLE,f.rows.get("100"),null,"נחוץ");assertTrue(f.writes.isEmpty());
    }
    @Test public void externalOnCannotBeEnabledAndStaleRowCannotBeChanged()throws Exception{
        Fake f=new Fake();f.rows.put("33",new ScheduleBook.Rule("33","external",null,ScheduleBook.ISRAEL,time("07:10"),DATE,true,false));
        ScheduleBook.Rule stale=f.rows.get("33");blocked(f,TimerEditor.Change.ENABLE,stale,null,"אין זוג");
        f.rows.put("33",new ScheduleBook.Rule("33","external",null,ScheduleBook.ISRAEL,time("07:15"),DATE,true,false));
        blocked(f,TimerEditor.Change.DELETE,stale,null,"השתנה");assertTrue(f.writes.isEmpty());
    }
    @Test public void deletingOnDuringPotentialRunPreservesOff()throws Exception{
        Fake f=new Fake();apply(f,TimerEditor.Change.SAVE,null,once("07:00","08:00"));f.writes.clear();
        Clock during=Clock.fixed(Instant.parse("2027-01-21T05:30:00Z"),ZoneOffset.UTC);
        TimerEditor.apply(f,TimerEditor.Change.DELETE,f.rows.get("101"),null,during,4);
        assertEquals(Collections.singletonList("delete 101"),f.writes);assertTrue(f.rows.get("100").enabled);
    }
    @Test public void weeklyTransitionCannotLoseOff()throws Exception{
        Fake f=new Fake();
        TimerEditor.Plan spring=new TimerEditor.Plan(NAME,"0000010",null,time("01:30"),time("02:30"),true);
        blocked(f,TimerEditor.Change.SAVE,null,spring,"מעבר שעון");assertTrue(f.writes.isEmpty());
    }
}
