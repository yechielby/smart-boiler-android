package il.boiler.demo;

import java.time.*;
import java.util.*;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(manifest=Config.NONE,sdk=34)
public class ScheduleBookTest {
    private static JSONObject timer(String time,String mask,String date,String zone,boolean on,Boolean enabled)throws Exception{
        JSONObject row=new JSONObject().put("timer_id","f001").put("time",time).put("loops",mask).put("date",date).put("timezone_id",zone)
            .put("functions",new JSONArray().put(new JSONObject().put("code","switch_1").put("value",on)));
        if(enabled!=null)row.put("enable",enabled);
        return row;
    }
    private static ScheduleBook parse(JSONObject... rows)throws Exception{
        JSONArray entries=new JSONArray();for(JSONObject row:rows)entries.put(row);
        return ScheduleBook.parse(new JSONObject().put("result",entries));
    }
    @Test public void emptyAndMissingAreDifferent()throws Exception{
        assertTrue(parse().rules.isEmpty());
        try{ScheduleBook.parse(new JSONObject());fail();}catch(java.io.IOException expected){}
    }
    @Test public void weeklySundayBitAndConversionToIsrael()throws Exception{
        ScheduleBook.Rule r=parse(timer("07:10","1000000","00000000","UTC",true,true)).rules.get(0);
        Instant next=r.next(Instant.parse("2027-01-21T00:00:00Z"));
        assertEquals("ראשון",ScheduleBook.days(r.mask));assertEquals("24.01.2027 09:10",ScheduleBook.israel(next));
    }
    @Test public void enabledMissingIsUnknownEvenWhenTimeLooksValid()throws Exception{
        ScheduleBook b=parse(timer("07:10","1000000","00000000","Asia/Jerusalem",true,null));
        assertNull(b.rules.get(0).enabled);assertTrue(b.upcoming(Instant.parse("2027-01-21T00:00:00Z")).isEmpty());
        assertFalse(b.warnings(Instant.parse("2027-01-21T00:00:00Z"),4).isEmpty());
    }
    @Test public void oneOffAndInvalidZoneRemainDistinct()throws Exception{
        ScheduleBook b=parse(timer("07:10","0000000","20270122","Asia/Jerusalem",false,true),timer("07:10","1000000","00000000","Mars/Base",true,true));
        assertEquals(Instant.parse("2027-01-22T05:10:00Z"),b.rules.get(0).next(Instant.parse("2027-01-21T00:00:00Z")));
        assertNull(b.rules.get(1).next(Instant.parse("2027-01-21T00:00:00Z")));
    }
    @Test public void daylightGapIsNotSilentlyShifted()throws Exception{
        ScheduleBook b=parse(timer("02:30","0000000","20260327","Asia/Jerusalem",true,true));
        assertNull(b.rules.get(0).next(Instant.parse("2026-03-26T00:00:00Z")));
        assertTrue(String.join(" ",b.warnings(Instant.parse("2026-03-26T00:00:00Z"),4)).contains("מעבר שעון"));
    }
    @Test public void raisesMissingOffOverlapAndFourMinuteWarnings()throws Exception{
        ScheduleBook b=parse(timer("07:10","1000000","00000000","Asia/Jerusalem",true,true),timer("07:12","1000000","00000000","Asia/Jerusalem",true,true),timer("07:13","1000000","00000000","Asia/Jerusalem",false,false));
        String notes=String.join(" ",b.warnings(Instant.parse("2027-01-21T00:00:00Z"),4));
        assertTrue(notes.contains("4 דקות"));assertTrue(notes.contains("חופפים"));assertTrue(notes.contains("בלי כיבוי"));
    }
    @Test public void candidateOffIsOnlyAnOccurrenceAndNeverPhysicalProof()throws Exception{
        ScheduleBook b=parse(timer("07:00","1000000","00000000","Asia/Jerusalem",true,true),timer("08:00","1000000","00000000","Asia/Jerusalem",false,true));
        Instant on=b.rules.get(0).next(Instant.parse("2027-01-21T00:00:00Z"));
        assertEquals(Instant.parse("2027-01-24T06:00:00Z"),b.candidateOff(on));
    }
    @Test public void logKeepsObservedSwitchOnlyAndNeverMarksTimingAsPhysical()throws Exception{
        JSONObject observed=new JSONObject().put("event_id",7).put("code","switch").put("value","false").put("event_from","1").put("status","1").put("event_time",90);
        JSONObject cloud=new JSONObject().put("event_id",7).put("code","switch").put("value","true").put("event_from","4").put("status","1").put("event_time",83);
        JSONObject timing=new JSONObject().put("event_id",10).put("code","switch_1").put("value","true").put("event_time",89);
        JSONObject envelope=new JSONObject().put("result",new JSONObject().put("device_id","FixtureDevice").put("has_next",true).put("logs",new JSONArray().put(observed).put(cloud).put(timing)));
        ScheduleBook.Log log=ScheduleBook.Log.parse(envelope,"FixtureDevice",7,1,100);
        assertEquals(1,log.entries.size());assertEquals(Boolean.FALSE,log.entries.get(0).on);assertTrue(log.truncated);
        ScheduleBook.Log timingOnly=ScheduleBook.Log.parse(envelope,"FixtureDevice",10,1,100);assertEquals(1,timingOnly.entries.size());assertNull(timingOnly.entries.get(0).on);
        try{ScheduleBook.Log.parse(envelope,"OtherDevice",7,1,100);fail();}catch(java.io.IOException expected){}
    }
}
