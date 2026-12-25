package il.boiler.demo;

import java.io.IOException;
import java.time.*;
import java.util.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(manifest=Config.NONE,sdk=34)
public class PanelTimerTest {
    private static final String PANEL="/v1.0/devices/"+TuyaClient.CONTROL_DEVICE+"/timers";
    private static final String LEGACY="/v2.0/cloud/timer/device/"+TuyaClient.CONTROL_DEVICE;
    private static final String CAT="scheduleCategory";
    private static final LocalDate FUTURE=LocalDate.now(ScheduleBook.ISRAEL).plusDays(3);
    private static final String SHARED="BY-123456789ab";
    private static LocalTime time(String s){return LocalTime.parse(s);}
    private static JSONObject ok(Object result)throws JSONException{return new JSONObject().put("success",true).put("result",result);}
    private static JSONObject row(String alias,String date,String mask,String time,Boolean on,int status,int n,boolean push)throws Exception{
        return new JSONObject().put("alias_name",alias).put("time",time).put("date",date).put("loops",mask)
            .put("timezone_id","Asia/Jerusalem").put("status",status).put("timer_id",n).put("is_app_push",push)
            .put("functions",new JSONArray().put(new JSONObject().put("code","switch").put("value",on)));
    }
    private static JSONObject category(String name,int status,JSONArray groups)throws Exception{
        return new JSONObject().put("category",new JSONObject().put("category",name).put("status",status)).put("groups",groups);
    }
    private static JSONObject group(String id,JSONObject... rows)throws Exception{
        JSONArray timers=new JSONArray();for(JSONObject row:rows)timers.put(row);
        return new JSONObject().put("id",id).put("timers",timers);
    }
    private static TimerEditor.Plan plan(String on,String off){return new TimerEditor.Plan(SHARED,null,FUTURE,on==null?null:time(on),time(off),on!=null);}
    @Test public void syntheticSundaySmartLifeFixturePreservesIdsStatusAndPush()throws Exception {
        JSONObject fixture=row("","00000000","1000000","10:00",false,1,910000101,true);
        ScheduleBook found=ScheduleBook.parsePanel(ok(new JSONArray().put(category(CAT,1,new JSONArray().put(group("0000000000000101",fixture))))));
        ScheduleBook.Rule r=found.rules.get(0);
        assertEquals("0000000000000101",r.id);assertEquals("910000101",r.timerId);assertFalse(r.on);assertTrue(r.enabled);assertTrue(r.editable);assertTrue(r.appPush);
        assertTrue(r.fires(LocalDate.of(2027,1,3)));assertFalse(r.fires(LocalDate.of(2027,1,4)));
    }
    @Test public void multisAreReadOnlyAndDisabledCategoryNeverReadsAsActive()throws Exception {
        JSONObject one=row("","00000000","1000000","13:00",false,1,301,false),two=row("","00000000","1000000","12:00",true,1,302,false);
        ScheduleBook active=ScheduleBook.parsePanel(ok(new JSONArray().put(category(CAT,1,new JSONArray().put(group("multi1",one,two))))));
        assertEquals(2,active.rules.size());assertTrue(active.rules.stream().noneMatch(r->r.editable));assertTrue(active.rules.get(0).enabled);
        ScheduleBook disabled=ScheduleBook.parsePanel(ok(new JSONArray().put(category(CAT,0,new JSONArray().put(group("solo",one))))));
        assertFalse(disabled.panelWritable);assertFalse(disabled.rules.get(0).enabled);
    }
    @Test public void payloadUsesExactNestedSwitchAndActualIsraelOffset()throws Exception {
        TimerEditor.Spec winter=new TimerEditor.Spec("spec",null,LocalDate.of(2027,1,2),time("12:00"),false);
        JSONObject w=winter.panelJson(Instant.parse("2027-01-01T10:00:00Z"));
        assertEquals("+02:00",w.getString("time_zone")); assertEquals("Asia/Jerusalem",w.getString("timezone_id"));assertEquals(CAT,w.getString("category"));
        assertEquals("0000000",w.getString("loops"));assertFalse(w.has("date"));assertFalse(w.has("timer_id"));
        JSONObject nested=w.getJSONArray("instruct").getJSONObject(0);assertEquals("20270102",nested.getString("date"));
        JSONObject fn=nested.getJSONArray("functions").getJSONObject(0);assertEquals("switch",fn.getString("code"));assertFalse(fn.getBoolean("value"));
        TimerEditor.Spec summer=new TimerEditor.Spec("spec","1000000",null,time("12:00"),false);
        JSONObject s=summer.panelJson(Instant.parse("2027-07-01T10:00:00Z"));assertEquals("+03:00",s.getString("time_zone"));
        assertFalse(s.getJSONArray("instruct").getJSONObject(0).has("date"));assertEquals("1000000",s.getString("loops"));
    }
    private static final class Mock implements TuyaClient.Exchange {
        final List<String> writes=new ArrayList<>();final Map<String,JSONObject> table=new LinkedHashMap<>();
        boolean mirrorExistingOn,legacyUnknown,legacyPartial,legacyFails,legacyStart,changeOtherOnMutation,relayOn,deleteNoOp,deleteAll,legacyFailsAfterOff,rejectOn,loseOnReceipt,normalizeOff,mirrorOff,separateOff,legacySameIdOn,editNoOp;int next=400;
        public JSONObject request(java.net.URL url,Map<String,String> h,String method,String body)throws Exception{
            assertEquals(TuyaClient.HOST,url.getHost());
            assertEquals(TuyaClient.sign(TuyaClientTest.secret(),"FakeClient1",h.get("access_token"),h.get("t"),h.get("nonce"),url.getFile(),method,body),h.get("sign"));
            if(url.getPath().endsWith("/token"))return TuyaClientTest.token();
            if(url.getPath().equals(LEGACY)){
                assertEquals("GET",method);if(legacyFails||legacyFailsAfterOff&&!table.isEmpty())throw new IOException("v2 unavailable");
                JSONArray rows=new JSONArray();if(legacyStart)rows.put(new JSONObject().put("timer_id","55").put("time","04:00").put("loops","1000000")
                    .put("timezone_id","Asia/Jerusalem").put("functions",new JSONArray().put(new JSONObject().put("code","switch_1").put("value",true))).put("enable",true));
                if(mirrorExistingOn)for(JSONObject child:table.values()){
                    if(!child.getJSONArray("functions").getJSONObject(0).getBoolean("value"))continue;
                    rows.put(new JSONObject().put("timer_id",child.getString("timer_id")).put("time",child.getString("time"))
                        .put("date",child.getString("date")).put("loops",child.getString("loops"))
                        .put("timezone_id",child.getString("timezone_id")).put("alias_name",child.getString("alias_name"))
                        .put("enable",child.getInt("status")==1)
                        .put("functions",new JSONArray().put(new JSONObject().put("code","switch_1").put("value",true))));
                }
                if(mirrorOff||separateOff)for(JSONObject child:table.values()){
                    if(child.getJSONArray("functions").getJSONObject(0).getBoolean("value"))continue;
                    rows.put(new JSONObject().put("timer_id",separateOff?"1234":child.getString("timer_id"))
                        .put("time",child.getString("time")).put("date",child.getString("date")).put("loops",child.getString("loops"))
                        .put("timezone_id",child.getString("timezone_id")).put("alias_name",child.getString("alias_name"))
                        .put("enable",child.getInt("status")==1)
                        .put("functions",new JSONArray().put(new JSONObject().put("code","switch_1").put("value",legacySameIdOn))));
                }
                if(legacyUnknown)rows.put(new JSONObject().put("timer_id","56").put("time","04:30")
                    .put("functions",new JSONArray().put(new JSONObject().put("code","switch_1").put("value",true))));
                if(legacyPartial)rows.put(JSONObject.NULL);
                return ok(rows);
            }
            if(url.getPath().endsWith("/shadow/properties")){
                assertEquals("GET",method);long now=System.currentTimeMillis();
                return TuyaClientTest.payload(relayOn,now-1000,now-1000,0).put("t",now);
            }
            if("GET".equals(method)){
                assertEquals(PANEL,url.getPath());JSONArray groups=new JSONArray();
                for(Map.Entry<String,JSONObject> e:table.entrySet())groups.put(group(e.getKey(),e.getValue()));
                return ok(new JSONArray().put(category(CAT,1,groups)));
            }
            if("DELETE".equals(method)){
                assertTrue(TuyaClient.allowedDeleteRoute(url.getFile(),method,body));assertTrue(body.isEmpty());
                String id=url.getPath().substring(url.getPath().lastIndexOf('/')+1);assertTrue(table.containsKey(id));
                writes.add("delete "+id);
                if(deleteAll)table.clear();else if(!deleteNoOp)table.remove(id);
                return ok(true);
            }
            JSONObject json=new JSONObject(body);
            if(changeOtherOnMutation&&!table.isEmpty()){table.remove(table.keySet().iterator().next());changeOtherOnMutation=false;}
            if("POST".equals(method)){
                assertEquals(PANEL,url.getFile());int n=next++;String id="g-"+n;
                JSONObject created=fromBody(json,1,n);boolean state=created.getJSONArray("functions").getJSONObject(0).getBoolean("value");
                writes.add("create "+state);
                if(state&&rejectOn)return new JSONObject().put("success",false).put("code",1106);
                if(!state&&normalizeOff)created.put("alias_name","server-rewrote-alias");
                table.put(id,created);
                if(state&&loseOnReceipt)throw new IOException("no response after ON request");
                return ok(new JSONObject().put("group_id",id));
            }
            assertEquals("PUT",method);String path=url.getFile();
            if(path.endsWith("/status")){
                String prefix=PANEL+"/categories/"+CAT+"/groups/";assertTrue(path.startsWith(prefix));
                String id=path.substring(prefix.length(),path.length()-7);String value=json.getString("value");
                assertTrue(value.equals("0")||value.equals("1"));assertEquals(1,json.length());assertTrue(table.containsKey(id));
                writes.add("status "+id+" "+value);table.get(id).put("status",Integer.parseInt(value));return ok(true);
            }
            String prefix=PANEL+"/groups/";assertTrue(path.startsWith(prefix));String id=path.substring(prefix.length());
            assertTrue(table.containsKey(id));writes.add("edit "+id);int child=table.get(id).getInt("timer_id");
            if(!editNoOp)table.put(id,fromBody(json,table.get(id).getInt("status"),child+1000));return ok(true);
        }
        private JSONObject fromBody(JSONObject p,int status,int id)throws Exception{
            assertEquals(CAT,p.getString("category"));assertEquals("Asia/Jerusalem",p.getString("timezone_id"));assertFalse(p.has("timer_id"));
            JSONObject task=p.getJSONArray("instruct").getJSONObject(0),func=task.getJSONArray("functions").getJSONObject(0);
            assertEquals("switch",func.getString("code"));return row(p.getString("alias_name"),task.optString("date","00000000"),p.getString("loops"),task.getString("time"),func.getBoolean("value"),status,id,false);
        }
        TuyaClient.Session session()throws Exception{
            return new TuyaClient(this,(r,ok)->{}).open(TuyaClientTest.keys(TuyaClient.CONTROL_DEVICE));
        }
    }
    @Test public void pairCreatesTwoSingletonGroupsAndEditAndDisableAreGroupScoped()throws Exception {
        Mock m=new Mock();TuyaClient.Session s=m.session();Clock clock=Clock.systemUTC();
        ScheduleBook a=TimerEditor.apply(s,TimerEditor.Change.SAVE,null,plan("16:00","17:00"),clock,4);
        assertEquals(Arrays.asList("create false","create true"),m.writes);assertEquals(2,a.rules.size());
        ScheduleBook.Rule on=TimerEditor.find(a,"g-401");assertEquals("401",on.timerId);m.writes.clear();
        ScheduleBook edited=TimerEditor.apply(s,TimerEditor.Change.SAVE,on,plan("16:00","19:00"),clock,4);
        assertEquals(Arrays.asList("status g-401 0","edit g-400","status g-401 1"),m.writes);
        assertEquals(time("16:00"),TimerEditor.find(edited,"g-401").clock);assertEquals("401",TimerEditor.find(edited,"g-401").timerId);
        assertEquals(time("19:00"),TimerEditor.find(edited,"g-400").clock);assertEquals("1400",TimerEditor.find(edited,"g-400").timerId);
        m.writes.clear();ScheduleBook disabled=TimerEditor.apply(s,TimerEditor.Change.DISABLE,TimerEditor.find(edited,"g-401"),null,clock,4);
        assertEquals(Collections.singletonList("status g-401 0"),m.writes);assertTrue(TimerEditor.find(disabled,"g-400").enabled);assertFalse(TimerEditor.find(disabled,"g-401").enabled);
        m.writes.clear();ScheduleBook result=TimerEditor.apply(s,TimerEditor.Change.DELETE,TimerEditor.find(disabled,"g-401"),null,clock,4);
        assertEquals(Collections.singletonList("delete g-401"),m.writes);assertNull(TimerEditor.find(result,"g-401"));assertTrue(TimerEditor.find(result,"g-400").enabled);
    }
    @Test public void editsStandaloneOffByGroupAndFreshSessionReadsTheNewTime()throws Exception{
        Mock m=new Mock();Clock clock=Clock.systemUTC();TuyaClient.Session s=m.session();
        ScheduleBook before=TimerEditor.apply(s,TimerEditor.Change.SAVE,null,plan(null,"14:00"),clock,4);
        ScheduleBook.Rule selected=TimerEditor.find(before,"g-400");assertTrue(selected.enabled);m.writes.clear();
        ScheduleBook saved=TimerEditor.apply(s,TimerEditor.Change.SAVE,selected,plan(null,"14:30"),clock,4);
        ScheduleBook.Rule reloaded=TimerEditor.find(m.session().schedules(),selected.id);
        assertEquals(Collections.singletonList("edit g-400"),m.writes);assertEquals(time("14:30"),reloaded.clock);
        assertTrue(reloaded.enabled);assertFalse(reloaded.appPush);assertEquals(selected.name,reloaded.name);
        assertEquals(reloaded.clock,TimerEditor.find(saved,selected.id).clock);
    }
    @Test public void pairWithPushOnEitherMemberOrUnknownFlagWritesNothing()throws Exception{
        for(String target:new String[]{"g-400","g-401","unknown"}){
            Mock m=new Mock();Clock clock=Clock.systemUTC();TuyaClient.Session s=m.session();
            TimerEditor.apply(s,TimerEditor.Change.SAVE,null,plan("14:00","15:00"),clock,4);m.writes.clear();
            if("unknown".equals(target))m.table.get("g-400").remove("is_app_push");else m.table.get(target).put("is_app_push",true);
            ScheduleBook.Rule selected=TimerEditor.find(s.schedules(),"g-401");
            try{TimerEditor.apply(s,TimerEditor.Change.SAVE,selected,plan("14:00","15:30"),clock,4);fail("Edit should be blocked");}
            catch(TimerEditor.Blocked e){assertTrue(e.getMessage(),e.getMessage().contains("Smart Life"));}
            assertTrue(m.writes.isEmpty());assertEquals("15:00",m.table.get("g-400").getString("time"));
            assertEquals(1,m.table.get("g-401").getInt("status"));
        }
    }
    @Test public void standaloneStartOrDisabledOffDoesNotGetRewrittenOrEnabled()throws Exception{
        Mock m=new Mock();Clock clock=Clock.systemUTC();TuyaClient.Session s=m.session();
        m.table.put("isolated-off",row(SHARED+"-OFF","00000000","1000000","15:00",false,0,90001,false));
        m.table.put("isolated-on",row("","00000000","1000000","13:00",true,1,90002,false));
        ScheduleBook book=s.schedules();
        for(String id:new String[]{"isolated-off","isolated-on"}){
            try{TimerEditor.apply(s,TimerEditor.Change.SAVE,TimerEditor.find(book,id),plan(null,"14:30"),clock,4);fail("Edit should be blocked");}
            catch(TimerEditor.Blocked e){assertTrue(e.getMessage(),e.getMessage().contains("Smart Life"));}
        }
        assertTrue(m.writes.isEmpty());assertEquals(0,m.table.get("isolated-off").getInt("status"));
        assertEquals("13:00",m.table.get("isolated-on").getString("time"));
    }
    @Test public void unconfirmedOffEditIsNotReportedAsSavedOrRetried()throws Exception{
        Mock m=new Mock();Clock clock=Clock.systemUTC();TuyaClient.Session s=m.session();
        ScheduleBook a=TimerEditor.apply(s,TimerEditor.Change.SAVE,null,plan(null,"14:00"),clock,4);m.writes.clear();m.editNoOp=true;
        try{TimerEditor.apply(s,TimerEditor.Change.SAVE,TimerEditor.find(a,"g-400"),plan(null,"14:30"),clock,4);fail("Readback must verify actual time");}
        catch(IOException expected){assertEquals("Timer not confirmed",expected.getMessage());}
        assertEquals(Collections.singletonList("edit g-400"),m.writes);
        assertEquals(time("14:00"),TimerEditor.find(m.session().schedules(),"g-400").clock);
    }
    @Test public void secondNonOverlappingPairCanSaveWithCompleteLegacyList()throws Exception{
        Mock m=new Mock();Clock clock=Clock.fixed(Instant.parse("2027-01-01T06:00:00Z"),ZoneOffset.UTC);
        TimerEditor.Plan first=new TimerEditor.Plan(SHARED,"0110000",null,time("07:05"),time("07:50"),true);
        TimerEditor.Plan second=new TimerEditor.Plan("BY-123456789ac","0110000",null,time("11:10"),time("13:40"),true);
        TimerEditor.apply(m.session(),TimerEditor.Change.SAVE,null,first,clock,4);m.writes.clear();
        ScheduleBook book=TimerEditor.apply(m.session(),TimerEditor.Change.SAVE,null,second,clock,4);
        assertEquals(Arrays.asList("create false","create true"),m.writes);assertEquals(4,book.rules.size());
    }
    @Test public void secondPairBlockedWithoutWritesAndShowsSpecificLegacyReason()throws Exception{
        ScheduleBook.LegacyCheck[] causes={ScheduleBook.LegacyCheck.ACTIVE_START,ScheduleBook.LegacyCheck.ACTIVE_START,
            ScheduleBook.LegacyCheck.UNREADABLE,ScheduleBook.LegacyCheck.UNCERTAIN_START,ScheduleBook.LegacyCheck.PARTIAL};
        for(int mode=0;mode<causes.length;mode++){
            Mock m=new Mock();Clock clock=Clock.fixed(Instant.parse("2027-01-01T06:00:00Z"),ZoneOffset.UTC);
            TimerEditor.Plan first=new TimerEditor.Plan(SHARED,"0110000",null,time("07:05"),time("07:50"),true);
            TimerEditor.Plan second=new TimerEditor.Plan("BY-123456789ac","0110000",null,time("11:10"),time("13:40"),true);
            TimerEditor.apply(m.session(),TimerEditor.Change.SAVE,null,first,clock,4);m.writes.clear();
            m.mirrorExistingOn=mode==0;m.legacyStart=mode==1;m.legacyFails=mode==2;m.legacyUnknown=mode==3;m.legacyPartial=mode==4;
            ScheduleBook book=m.session().schedules(); assertTrue(book.legacyMayStart());assertEquals(causes[mode],book.legacyCheck());
            ScheduleBook.Rule existingOn=TimerEditor.find(book,"g-401");
            assertEquals(causes[mode].offBlocker(),TimerEditor.editBlocker(book,existingOn,TimerEditor.pairFor(book,existingOn)));
            if(mode==0){ScheduleBook.Rule classic=TimerEditor.find(book,"g-401"), legacy=book.legacy.rules.get(0);
                assertEquals(classic.timerId,legacy.id);assertEquals(classic.name,legacy.name);assertEquals(classic.clock,legacy.clock);}
            try{TimerEditor.apply(m.session(),TimerEditor.Change.SAVE,null,second,clock,4);fail("Guard must prevent all writes");}
            catch(TimerEditor.Blocked expected){assertEquals(causes[mode].addBlocker(),expected.getMessage());}
            assertTrue(m.writes.isEmpty());assertEquals(2,m.table.size());
        }
    }
    @Test public void legacyStartsOrUnreadableLegacyBlockOnButNotNewOffOnly()throws Exception {
        for(int mode=0;mode<2;mode++){
            Mock m=new Mock();m.legacyFails=mode==0;m.legacyStart=mode==1;TuyaClient.Session s=m.session();
            try{TimerEditor.apply(s,TimerEditor.Change.SAVE,null,plan("16:00","19:00"),Clock.systemUTC(),4);fail();}catch(TimerEditor.Blocked expected){}
            assertTrue(m.writes.isEmpty());
            TimerEditor.apply(s,TimerEditor.Change.SAVE,null,plan(null,"19:00"),Clock.systemUTC(),4);
            assertEquals(Collections.singletonList("create false"),m.writes);
        }
    }
    @Test public void unexpectedChangeToAnotherGroupStopsBeforeOn()throws Exception {
        Mock m=new Mock();m.table.put("untouched",row("sample","00000000","1000000","03:00",false,1,1,true));m.changeOtherOnMutation=true;
        try{TimerEditor.apply(m.session(),TimerEditor.Change.SAVE,null,plan("16:00","19:00"),Clock.systemUTC(),4);fail();}
        catch(TimerEditor.Blocked expected){assertTrue(expected.getMessage().contains("קבוצה שלא נבחרה"));}
        assertEquals(Collections.singletonList("create false"),m.writes);
    }
    @Test public void onlyExactDeleteRouteCanPassTransportAllowlist(){
        String group=PANEL+"/categories/"+CAT+"/groups/g-1";
        assertTrue(TuyaClient.allowedDeleteRoute(group,"DELETE",""));
        for(String path:Arrays.asList(LEGACY,LEGACY+"/batch",PANEL,PANEL+"/groups/g-1",PANEL+"/categories/"+CAT,group+"/status",group+"?extra=1",group+"/../g-2",group.replace(CAT,"other"),group.replace(TuyaClient.CONTROL_DEVICE,"other12345")))
            assertFalse(path,TuyaClient.allowedDeleteRoute(path,"DELETE",""));
        assertFalse(TuyaClient.allowedDeleteRoute(group,"DELETE","{}"));assertFalse(TuyaClient.allowedDeleteRoute(group,"PUT",""));
    }
    @Test public void cascadeAndFakeSuccessAbortWithoutSecondDelete()throws Exception{
        for(int mode=0;mode<2;mode++){
            Mock m=new Mock();TuyaClient.Session s=m.session();Clock clock=Clock.systemUTC();
            ScheduleBook pair=TimerEditor.apply(s,TimerEditor.Change.SAVE,null,plan("16:00","17:00"),clock,4);
            m.deleteAll=mode==0;m.deleteNoOp=mode==1;m.writes.clear();
            try{TimerEditor.apply(s,TimerEditor.Change.DELETE,TimerEditor.find(pair,"g-401"),null,clock,4);fail();}
            catch(TimerEditor.Blocked e){assertTrue(e.getMessage().contains("לא אומתה"));}
            assertEquals(Collections.singletonList("delete g-401"),m.writes);
        }
    }
    @Test public void offOnlyDeleteNeedsOffReportAndVerifiedLegacyWithoutStarts()throws Exception{
        Mock m=new Mock();TuyaClient.Session s=m.session();Clock clock=Clock.systemUTC();
        ScheduleBook a=TimerEditor.apply(s,TimerEditor.Change.SAVE,null,plan(null,"17:00"),clock,4);
        ScheduleBook.Rule off=TimerEditor.find(a,"g-400");m.writes.clear();m.relayOn=true;
        try{TimerEditor.apply(s,TimerEditor.Change.DELETE,off,null,clock,4);fail();}
        catch(TimerEditor.Blocked e){assertTrue(e.getMessage().contains("המתג כבוי"));}
        m.relayOn=false;m.legacyStart=true;
        try{TimerEditor.apply(s,TimerEditor.Change.DELETE,off,null,clock,4);fail();}
        catch(TimerEditor.Blocked e){assertEquals(ScheduleBook.LegacyCheck.ACTIVE_START.offBlocker(),e.getMessage());}
        assertTrue(m.writes.isEmpty());m.legacyStart=false;
        assertTrue(TimerEditor.apply(s,TimerEditor.Change.DELETE,off,null,clock,4).rules.isEmpty());
        assertEquals(Collections.singletonList("delete g-400"),m.writes);
    }

    @Test public void offReadbackMismatchOrLegacyReadDropTellUserNoOnWasSent()throws Exception{
        for(int mode=0;mode<2;mode++){
            Mock m=new Mock();m.normalizeOff=mode==0;m.legacyFailsAfterOff=mode==1;
            TuyaClient.Session s=m.session();TimerEditor.Plan plan=plan("16:00","17:00");
            try{TimerEditor.apply(s,TimerEditor.Change.SAVE,null,plan,Clock.systemUTC(),4);fail();}
            catch(TimerEditor.PairFailure e){assertTrue(e.getMessage().contains("בקשת הדלקה לא נשלחה"));if(mode==1)assertTrue(e.getMessage().contains(ScheduleBook.LegacyCheck.UNREADABLE.reason));}
            assertEquals(Collections.singletonList("create false"),m.writes);assertEquals(1,s.schedules().rules.size());
        }
    }
    @Test public void onRejectionOrLostReceiptReportedWithoutRetry()throws Exception{
        for(int mode=0;mode<2;mode++){
            Mock m=new Mock();m.rejectOn=mode==0;m.loseOnReceipt=mode==1;
            TuyaClient.Session s=m.session();TimerEditor.Plan plan=plan("16:00","17:00");
            try{TimerEditor.apply(s,TimerEditor.Change.SAVE,null,plan,Clock.systemUTC(),4);fail();}
            catch(TimerEditor.PairFailure e){assertTrue(e.getMessage().contains("יצירת ההדלקה לא אושרה"));if(mode==0)assertTrue(e.getMessage().contains("1106"));}
            assertEquals(Arrays.asList("create false","create true"),m.writes);
            String report=TimerEditor.observedPair(plan,s.schedules());
            assertTrue(report.contains(mode==0?"הדלקה תואם לא נמצא":"הדלקה תואם נמצא פעיל"));
            assertTrue(report.contains("כיבוי תואם נמצא פעיל"));
        }
    }
    @Test public void startCrossingFiveMinuteMarginAfterOffIsNotSent()throws Exception{
        Mock m=new Mock();TuyaClient.Session s=m.session();TimerEditor.Plan plan=plan("16:00","17:00");
        Instant initial=FUTURE.atTime(15,55).atZone(ScheduleBook.ISRAEL).toInstant();
        Clock clock=new Clock(){int checks;
            public ZoneId getZone(){return ZoneOffset.UTC;}
            public Clock withZone(ZoneId z){return this;}
            public Instant instant(){return initial.plusSeconds(checks++);}
        };
        try{TimerEditor.apply(s,TimerEditor.Change.SAVE,null,plan,clock,4);fail();}
        catch(TimerEditor.PairFailure e){assertTrue(e.getMessage().contains("בקשת הדלקה לא נשלחה"));assertTrue(e.getMessage().contains("5 דקות"));}
        assertEquals(Collections.singletonList("create false"),m.writes);
    }

    @Test public void matchingLegacyProjectionOfNewOffDoesNotPreventPairedStart()throws Exception{
        Mock m=new Mock();m.mirrorOff=true;TuyaClient.Session s=m.session();
        ScheduleBook book=TimerEditor.apply(s,TimerEditor.Change.SAVE,null,plan("16:00","22:00"),Clock.systemUTC(),4);
        assertEquals(Arrays.asList("create false","create true"),m.writes);
        assertEquals(2,book.rules.size());assertTrue(book.legacy.rules.isEmpty());
        assertEquals("400",TimerEditor.find(book,"g-400").timerId);
    }
    @Test public void differentIdOrLegacyOnAtSameTimeAndNameStillBlock()throws Exception{
        for(int mode=0;mode<2;mode++){
            Mock m=new Mock();m.separateOff=mode==0;m.mirrorOff=mode==1;m.legacySameIdOn=mode==1;TuyaClient.Session s=m.session();
            try{TimerEditor.apply(s,TimerEditor.Change.SAVE,null,plan("16:00","22:00"),Clock.systemUTC(),4);fail();}
            catch(TimerEditor.PairFailure e){assertTrue(e.getMessage().contains("בקשת הדלקה לא נשלחה"));}
            assertEquals(Collections.singletonList("create false"),m.writes);assertEquals(1,s.schedules().legacy.rules.size());
        }
    }

    @Test public void exactReportedOrphanCanBeCompletedBySendingOnlyOn()throws Exception{
        Mock m=new Mock();m.mirrorOff=true;
        m.table.put("0000000000000102",row("BY-123456789ac-OFF","00000000","1000000","10:00",false,1,910000102,false));
        TuyaClient.Session session=m.session();ScheduleBook book=session.schedules();assertTrue(book.legacy.rules.isEmpty());
        ScheduleBook.Rule orphan=book.rules.get(0);assertTrue(TimerEditor.canCompletePair(book,orphan));
        TimerEditor.Plan plan=new TimerEditor.Plan("BY-123456789ac","1000000",null,time("09:00"),time("10:00"),true);
        ScheduleBook updated=TimerEditor.apply(session,TimerEditor.Change.COMPLETE_PAIR,orphan,plan,Clock.systemUTC(),4);
        assertEquals(Collections.singletonList("create true"),m.writes);
        assertEquals(2,updated.rules.size());assertEquals(orphan.timerId,TimerEditor.find(updated,orphan.id).timerId);
        assertTrue(TimerEditor.same(orphan,TimerEditor.find(updated,orphan.id)));
        assertFalse(TimerEditor.canCompletePair(updated,orphan));
        m.writes.clear();try{TimerEditor.apply(session,TimerEditor.Change.COMPLETE_PAIR,orphan,plan,Clock.systemUTC(),4);fail();}catch(TimerEditor.Blocked expected){}
        assertTrue(m.writes.isEmpty());
    }
    @Test public void recoveryBlocksChangedOffAndMismatchedSchedule()throws Exception{
        Mock m=new Mock();m.mirrorOff=true;m.table.put("g-off",row("BY-123456789ac-OFF","00000000","1000000","10:00",false,1,910000102,false));
        TuyaClient.Session session=m.session();ScheduleBook.Rule old=session.schedules().rules.get(0);
        TimerEditor.Plan mismatched=new TimerEditor.Plan("BY-123456789ac","1000000",null,time("09:00"),time("09:30"),true);
        try{TimerEditor.apply(session,TimerEditor.Change.COMPLETE_PAIR,old,mismatched,Clock.systemUTC(),4);fail();}catch(TimerEditor.Blocked expected){}
        m.table.get("g-off").put("time","09:30");
        try{TimerEditor.apply(session,TimerEditor.Change.COMPLETE_PAIR,old,mismatched,Clock.systemUTC(),4);fail();}catch(TimerEditor.Blocked expected){}
        assertTrue(m.writes.isEmpty());
    }

}
