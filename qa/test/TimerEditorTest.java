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
    @Test public void oneOffAndWeeklyJson()throws Exception{
        JSONObject once=once("07:10","07:15").on.json(null);
        assertEquals("20270121",once.getString("date"));assertEquals("0000000",once.getString("loops"));assertEquals("07:10",once.getString("time"));
        assertEquals("Asia/Jerusalem",once.getString("timezone_id"));assertFalse(once.has("timer_id"));
        assertEquals("switch_1",once.getJSONArray("functions").getJSONObject(0).getString("code"));
        JSONObject weekly=weekly("07:10","07:15").off.json("100");
        assertFalse(weekly.has("date"));assertEquals("0000100",weekly.getString("loops"));assertEquals("100",weekly.getString("timer_id"));
        assertEquals(Boolean.FALSE,weekly.getJSONArray("functions").getJSONObject(0).get("value"));
    }
    @Test public void rejectsMissingOrEarlierOffAndSubFourMinutes(){
        try{once("07:10",null);fail("missing off");}catch(IllegalArgumentException expected){}
        assertTrue(has(validate(once("07:10","07:09")),"אחרי ההדלקה"));
        assertTrue(has(validate(weekly("07:10","07:13")),"4 דקות"));
    }
    @Test public void fiveMinutesExactAllowedJustUnderBlocked(){
        assertTrue(has(validate(once(null,"05:04")),"5 דקות"));
        assertTrue(validate(once(null,"05:05")).isEmpty());
    }
    @Test public void weeklyTransitionCannotLoseOff(){
        TimerEditor.Plan spring=new TimerEditor.Plan(NAME,"0000010",null,time("01:30"),time("02:30"),true);
        assertTrue(has(validate(spring),"מעבר שעון"));
    }
    @Test public void overlappingWindowAndNearExistingCommandBlocked(){
        TimerEditor.Plan existing=once("07:00","08:00");
        ScheduleBook book=new ScheduleBook(Arrays.asList(row("a",existing.on,true),row("b",existing.off,true)),false);
        assertTrue(has(TimerEditor.validate(once("07:20","07:30"),book,Collections.emptySet(),CLOCK.instant(),4),"חופף"));
        assertTrue(TimerEditor.validate(once("08:03","08:10"),book,Collections.emptySet(),CLOCK.instant(),4).isEmpty());
        assertTrue(TimerEditor.planWarning(once("08:03","08:10"),book,Collections.emptySet(),CLOCK.instant(),4).contains("4 דקות"));
    }
    private static List<String> validate(TimerEditor.Plan plan){
        return TimerEditor.validate(plan,new ScheduleBook(Collections.emptyList(),false),Collections.emptySet(),CLOCK.instant(),4);
    }
}
