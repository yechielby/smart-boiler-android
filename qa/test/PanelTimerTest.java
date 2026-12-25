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
    @Test public void onlyExactDeleteRouteCanPassTransportAllowlist(){
        String group=PANEL+"/categories/"+CAT+"/groups/g-1";
        assertTrue(TuyaClient.allowedDeleteRoute(group,"DELETE",""));
        for(String path:Arrays.asList(LEGACY,LEGACY+"/batch",PANEL,PANEL+"/groups/g-1",PANEL+"/categories/"+CAT,group+"/status",group+"?extra=1",group+"/../g-2",group.replace(CAT,"other"),group.replace(TuyaClient.CONTROL_DEVICE,"other12345")))
            assertFalse(path,TuyaClient.allowedDeleteRoute(path,"DELETE",""));
        assertFalse(TuyaClient.allowedDeleteRoute(group,"DELETE","{}"));assertFalse(TuyaClient.allowedDeleteRoute(group,"PUT",""));
    }
    static final class Memory implements VerifiedScheduleWriter.History {
        String record;
        Memory(){} Memory(String existing){record=existing;}
        public String read(){return record;}
        public void write(String snapshot){record=snapshot;}
    }
    static final class Mock implements TuyaClient.Exchange {
        final List<String> writes=new ArrayList<>(), calls=new ArrayList<>();
        final Map<String,JSONObject> table=new LinkedHashMap<>();
        Memory history=new Memory(); Map<String,JSONObject> staleRows=new HashMap<>();
        JSONObject visible(Map.Entry<String,JSONObject> e){return staleRows.getOrDefault(e.getKey(),e.getValue());}
        String fault="";
        int faultAt=0, failAt=-1;
        boolean lost, relayOn; Set<String> hiddenAliases=new HashSet<>();
        int next=400;
        long lastTime, preWriteCached;
        String fault(){return writes.size()==faultAt?fault:"";}
        JSONObject timed(Object result, boolean projection)throws Exception{
            String fault=fault();
            if(projection&&"advanceButPreWrite".equals(fault))return ok(result).put("t",preWriteCached+2);
            if(projection&&"stale".equals(fault))return ok(result).put("t",System.currentTimeMillis()-120_000);
            long t=lastTime=Math.max(lastTime+1,System.currentTimeMillis()+1);
            if(projection&&writes.isEmpty()&&"advanceButPreWrite".equals(this.fault)){
                preWriteCached=t;Thread.sleep(25);
            }
            JSONObject out=ok(result).put("t",t);
            if(projection&&"paginated".equals(fault))out.put("has_more",true);
            return out;
        }
        public JSONObject request(java.net.URL url,Map<String,String> h,String method,String body)throws Exception{
            assertEquals(TuyaClient.HOST,url.getHost());
            assertEquals(TuyaClient.sign(TuyaClientTest.secret(),"FakeClient1",h.get("access_token"),h.get("t"),h.get("nonce"),url.getFile(),method,body),h.get("sign"));
            String path=url.getPath();
            if(path.endsWith("/token"))return TuyaClientTest.token();
            if(path.endsWith("/shadow/properties")){
                assertEquals("GET",method);calls.add("relay");long now=System.currentTimeMillis();
                return TuyaClientTest.payload(relayOn,now-1000,now-1000,0).put("t",now);
            }
            if(path.equals(LEGACY)){
                assertEquals("GET",method);calls.add("v2");String fault=fault();
                if("unavailable".equals(fault))throw new IOException("Synthetic v2 unavailable");
                JSONArray rows=new JSONArray();
                for(Map.Entry<String,JSONObject> e:table.entrySet()){
                    JSONObject child=visible(e);
                    if(hiddenAliases.contains(child.getString("alias_name")))continue;
                    JSONObject proj=projected(child);boolean on=proj.getJSONArray("functions").getJSONObject(0).getBoolean("value");
                    if(on){
                        switch(fault){
                            case "id": proj.put("timer_id","99999001");break;
                            case "duplicateId": proj.put("timer_id",table.get("g-400").getString("timer_id"));break;
                            case "alias": proj.put("alias_name","synthetic-other");break;
                            case "time": proj.put("time","05:27");break;
                            case "firstTime": if("g-401".equals(e.getKey()))proj.put("time","05:27");break;
                            case "missingAlias": if("g-401".equals(e.getKey()))proj.remove("alias_name");break;
                            case "days": proj.put("loops","0001100");break;
                            case "timezone": proj.put("timezone_id","UTC");break;
                            case "date": proj.put("date","20310103");break;
                            case "omittedStatus": proj.remove("enable");break;
                            case "actionCode": proj.getJSONArray("functions").getJSONObject(0).put("code","another_switch");break;
                            case "actionValue": proj.getJSONArray("functions").getJSONObject(0).put("value",false);break;
                            case "category": proj.put("category","other");break;
                            case "stillActive": proj.put("enable",true);break;
                            case "stillPaused": proj.put("enable",false);break;
                            case "missing": continue;
                        }
                    }
                    rows.put(proj);
                }
                if("partial".equals(fault))rows.put(JSONObject.NULL);
                if("extra".equals(fault))rows.put(projected(row("independent","00000000","0000010","11:30",true,1,990,false)));
                if("extraSameTime".equals(fault))rows.put(projected(row("independent","00000000","0110000","08:10",true,1,990,false)));
                return timed(rows,true);
            }
            if("GET".equals(method)){
                assertEquals(PANEL,path);calls.add("classic");JSONArray groups=new JSONArray();
                for(Map.Entry<String,JSONObject> e:table.entrySet())if(!hiddenAliases.contains(e.getValue().getString("alias_name")))groups.put(group(e.getKey(),visible(e)));
                if("duplicateGroup".equals(fault()))groups.put(group("g-400",table.get("g-400")));
                return timed(new JSONArray().put(category(CAT,1,groups)),false);
            }
            if("DELETE".equals(method)){
                assertTrue(TuyaClient.allowedDeleteRoute(url.getFile(),method,body));assertTrue(body.isEmpty());
                String id=path.substring(path.lastIndexOf('/')+1);assertTrue(table.containsKey(id));
                write("delete "+id);if("cascade".equals(fault()))table.clear();else if(!"noop".equals(fault()))table.remove(id);
                return ack(true);
            }
            JSONObject json=new JSONObject(body);
            if("POST".equals(method)){
                assertEquals(PANEL,path);int n=next++;String id="g-"+n;
                JSONObject created=fromBody(json,1,n);boolean on=created.getJSONArray("functions").getJSONObject(0).getBoolean("value");
                write("create "+on);
                if("offInactive".equals(fault())&&!on)created.put("status",0);
                table.put(id,created);return ack(new JSONObject().put("group_id",id));
            }
            assertEquals("PUT",method);
            if(path.endsWith("/status")){
                String prefix=PANEL+"/categories/"+CAT+"/groups/";assertTrue(path.startsWith(prefix));
                String id=path.substring(prefix.length(),path.length()-7);String value=json.getString("value");
                assertTrue(value.matches("[01]"));assertEquals(1,json.length());assertTrue(table.containsKey(id));
                write("status "+id+" "+value);table.get(id).put("status",Integer.parseInt(value));return ack(true);
            }
            String prefix=PANEL+"/groups/";assertTrue(path.startsWith(prefix));String id=path.substring(prefix.length());
            assertTrue(table.containsKey(id));write("edit "+id);JSONObject old=table.get(id);
            int child=old.getInt("timer_id"),status=old.getInt("status");
            if("replaceChild".equals(fault()))child+=1000;
            if("autoEnable".equals(fault()))status=1;
            if(!"noop".equals(fault()))table.put(id,fromBody(json,status,child));
            return ack(true);
        }
        private void write(String value)throws IOException{
            assertNotNull("Every outgoing mutation requires an already persisted intention",ScheduleEvidence.read(history).pending);
            calls.add(value);writes.add(value);
            if("changeUnrelated".equals(fault()))try{table.get("g-402").put("time","17:30");}catch(JSONException e){throw new IOException(e);}
            if(writes.size()==failAt&&!lost)throw new IOException("Synthetic rejection");
        }
        private JSONObject ack(Object value)throws Exception{
            if(writes.size()==failAt&&lost)throw new IOException("Synthetic lost acknowledgement");
            return ok(value);
        }
        TuyaClient.Session session()throws Exception{
            return new TuyaClient(this,(r,ok)->{}).open(TuyaClientTest.keys(TuyaClient.CONTROL_DEVICE));
        }
        ScheduleBook open()throws Exception{
            return session().reviewSchedules(history,Clock.systemUTC());
        }
        ScheduleBook apply(ScheduleBook opening,TimerEditor.Change change,String group,TimerEditor.Plan plan)throws Exception{
            return apply(opening,change,group,plan,CLOCK);
        }
        ScheduleBook apply(ScheduleBook opening,TimerEditor.Change change,String group,TimerEditor.Plan plan,Clock clock)throws Exception{
            return session().updateSchedules(change,opening,group==null?null:TimerEditor.find(opening,group),plan,history,clock,4);
        }
        void resetTrace(){writes.clear();calls.clear();}
    }
    private static JSONObject fromBody(JSONObject p,int status,int id)throws Exception{
        assertEquals(CAT,p.getString("category"));assertEquals("Asia/Jerusalem",p.getString("timezone_id"));assertFalse(p.has("timer_id"));
        JSONObject task=p.getJSONArray("instruct").getJSONObject(0),func=task.getJSONArray("functions").getJSONObject(0);
        assertEquals("switch",func.getString("code"));return row(p.getString("alias_name"),task.optString("date","00000000"),p.getString("loops"),task.getString("time"),func.getBoolean("value"),status,id,false);
    }
    private static JSONObject projected(JSONObject child)throws Exception{
        return new JSONObject().put("category",CAT).put("alias_name",child.getString("alias_name")).put("date",child.getString("date"))
            .put("loops",child.getString("loops")).put("timezone_id",child.getString("timezone_id")).put("time",child.getString("time"))
            .put("timer_id",child.getString("timer_id")).put("enable",child.getInt("status")==1).put("functions",new JSONArray().put(new JSONObject().put("code","switch_1")
                .put("value",child.getJSONArray("functions").getJSONObject(0).getBoolean("value"))));
    }
    static ScheduleBook fixtureBook(ScheduleBook.Rule... rules)throws Exception{
        Mock m=new Mock();int id=200;
        for(ScheduleBook.Rule r:rules)m.table.put(r.id,row(r.name,r.oneDay==null?"00000000":r.oneDay.format(java.time.format.DateTimeFormatter.BASIC_ISO_DATE),r.mask==null?"0000000":r.mask,
            ScheduleBook.time(r.clock),r.on,r.enabled?1:0,id++,r.appPush));
        return m.open();
    }
    private static final Clock CLOCK=Clock.fixed(Instant.parse("2026-12-27T00:00:00Z"),ZoneOffset.UTC);
    private static final String MON_TUES="0110000", FRIDAY="0000010";
    private static final String OTHER="BY-987654321ab";
    private static TimerEditor.Plan week(String prefix,String days,String on,String off){return new TimerEditor.Plan(prefix,days,null,on==null?null:time(on),time(off),on!=null);}
    private static TimerEditor.Plan edit(){return week(SHARED,MON_TUES,"08:20","09:20");}
    private static Mock seeded(boolean enabled)throws Exception{
        Mock m=new Mock();m.table.put("g-400",row(SHARED+"-OFF","00000000",MON_TUES,"09:05",false,1,m.next++,false));
        m.table.put("g-401",row(SHARED+"-ON","00000000",MON_TUES,"08:10",true,enabled?1:0,m.next++,false));return m;
    }
    static ScheduleBook syntheticMirroredBook(boolean mismatch)throws Exception{
        Mock m=seeded(true);if(mismatch)m.fault="category";return m.open();
    }
    static ScheduleBook twoPairDisplayFixture(String discrepancy)throws Exception{
        Mock m=seeded(true);
        m.table.put("g-402",row(OTHER+"-OFF","00000000",FRIDAY,"11:45",false,1,m.next++,false));
        m.table.put("g-403",row(OTHER+"-ON","00000000",FRIDAY,"10:25",true,1,m.next++,false));
        if(discrepancy.startsWith("externalAppEdit")){
            m.table.get("g-401").put("time","08:11").put("alias_name","").put("is_app_push",true);
            if(discrepancy.endsWith("MissingPush"))m.table.get("g-401").remove("is_app_push");
            if(discrepancy.endsWith("MalformedPush"))m.table.get("g-401").put("is_app_push","true");
            m.fault="missingAlias";
        }else m.fault=discrepancy;
        return m.open();
    }
    @Test public void verifiedSecondPairWriteDoesNotMisclassifyBothStartsAsExtra()throws Exception{
        Mock m=seeded(true);ScheduleBook before=m.open();m.resetTrace();
        ScheduleBook four=m.apply(before,TimerEditor.Change.SAVE,null,week(OTHER,FRIDAY,"10:25","11:45"));
        assertEquals(List.of("create false","create true"),m.writes);
        assertEquals(4,four.rules.size());assertTrue(TimerEditor.exactWriteView(four));
        assertFalse("v0.31's two-row-only presentation predicate explains the warning",TimerEditor.exactMirrorShown(four));
        ScheduleDisplayCheck check=ScheduleDisplayCheck.inspect(four);assertEquals("",check.title);assertTrue(check.rows.isEmpty());
    }
    @Test public void changingTimeAloneKeepsPairButLostAliasSplitsAndOldInventoryBlocks()throws Exception{
        Mock m=seeded(true);ScheduleBook old=m.open();m.resetTrace();
        m.table.get("g-401").put("time","08:11");ScheduleBook moved=m.open();
        assertTrue(TimerEditor.ordered(TimerEditor.pairFor(moved,TimerEditor.find(moved,"g-401"))));
        assertTrue(VerifiedScheduleWriter.offered(m.history,moved));
        m.table.get("g-401").put("alias_name","different-on");ScheduleBook renamed=m.open();
        assertTrue(TimerEditor.exactWriteView(renamed));
        assertNull(TimerEditor.pairFor(renamed,TimerEditor.find(renamed,"g-401")));
        assertFalse(VerifiedScheduleWriter.offered(m.history,renamed));assertTrue(m.writes.isEmpty());
        assertFalse(ScheduleEvidence.known(old).equals(ScheduleEvidence.known(renamed)));
    }
    @Test public void displayWarningsDoNotSuppressUnverifiedMatchesAtSameTimeOrWithStaleEnvelope()throws Exception{
        ScheduleBook sameHour=twoPairDisplayFixture("extraSameTime");
        assertEquals(ScheduleDisplayCheck.UNMATCHED,ScheduleDisplayCheck.inspect(sameHour).title);
        assertTrue(ScheduleDisplayCheck.inspect(sameHour).rows.isEmpty());
        ScheduleBook stale=twoPairDisplayFixture("stale");
        assertTrue(TimerEditor.exactWriteView(stale));assertFalse(TimerEditor.comparableAtReceipt(stale));
        assertEquals(ScheduleDisplayCheck.INCOMPLETE,ScheduleDisplayCheck.inspect(stale).title);
    }
    @Test public void missingBackgroundAliasBlocksEveryWriteWithoutUnpairingOtherwiseIntactClassicRows()throws Exception{
        Mock m=seeded(true);
        m.table.put("g-402",row(OTHER+"-OFF","00000000",FRIDAY,"11:45",false,1,m.next++,false));
        m.table.put("g-403",row(OTHER+"-ON","00000000",FRIDAY,"10:25",true,1,m.next++,false));
        m.open();m.resetTrace();m.table.get("g-401").put("time","08:11");m.fault="missingAlias";
        ScheduleBook current=m.open();
        ScheduleBook.Rule visible=TimerEditor.find(current,"g-401"),readback=TimerEditor.find(current.legacyProjection,visible.timerId);
        assertEquals("08:11",ScheduleBook.time(visible.clock));assertEquals(visible.clock,readback.clock);
        assertTrue(readback.name.isEmpty());assertTrue(TimerEditor.ordered(TimerEditor.pairFor(current,visible)));
        assertFalse(TimerEditor.exactWriteView(current));assertFalse(VerifiedScheduleWriter.offered(m.history,current));
        blocked(m,current,TimerEditor.Change.DISABLE,"g-403",null);assertTrue(m.writes.isEmpty());
        assertEquals(ScheduleDisplayCheck.UNIDENTIFIED,ScheduleDisplayCheck.inspect(current).title);
        // Classic reports the start alias empty and app-push true; v2 omits the start alias.
        // Neither the old inventory nor a nearby time can establish a current pair.
        m.table.get("g-401").put("alias_name","").put("is_app_push",true);ScheduleBook both=m.open();
        assertTrue(TimerEditor.find(both,"g-401").appPush);
        assertNull(TimerEditor.pairFor(both,TimerEditor.find(both,"g-401")));
        assertNotNull(TimerEditor.pairFor(both,TimerEditor.find(both,"g-403")));
        assertFalse(VerifiedScheduleWriter.offered(m.history,both));assertTrue(m.writes.isEmpty());
    }
    @Test public void notificationDisplayDistinguishesRealBooleanFromMissingOrMalformed()throws Exception{
        for(String suffix:List.of("","MissingPush","MalformedPush")){
            ScheduleBook book=twoPairDisplayFixture("externalAppEdit"+suffix);
            ScheduleBook.Rule row=TimerEditor.find(book,"g-401");
            assertEquals(suffix,suffix.isEmpty()?Boolean.TRUE:null,row.appPushReported);
            assertTrue(row.appPush);assertFalse(TimerEditor.exactWriteView(book));
            String msg=ScheduleDisplayCheck.unpairedPushMessage(row);
            assertEquals(suffix,suffix.isEmpty(),msg.contains("התראת האפליקציה פעילה"));
            assertEquals(suffix,!suffix.isEmpty(),msg.contains("לא התקבל מ־Tuya דיווח תקין"));
            assertTrue(msg.contains("האפליקציה לא שינתה את ההגדרה"));
        }
    }
    private static Exception blocked(Mock m,ScheduleBook b,TimerEditor.Change c,String group,TimerEditor.Plan p)throws Exception{
        try{m.apply(b,c,group,p);fail("Expected write sequence to stop");return null;}catch(IOException e){return e;}
    }
    private static List<String> sequence(String... writes){
        ArrayList<String> expected=new ArrayList<>(Arrays.asList("classic","v2"));
        for(String write:writes)expected.addAll(Arrays.asList(write,"classic","v2"));return expected;
    }
    private static final List<String> FULL=Arrays.asList("status g-401 0","edit g-400","edit g-401","status g-401 1");
    @Test public void clearPairEditUsesBothFeedsBeforeEveryWriteAndAfterFinalRestore()throws Exception{
        Mock m=seeded(true);ScheduleBook opening=m.open();m.resetTrace();
        ScheduleBook done=m.apply(opening,TimerEditor.Change.SAVE,"g-401",edit());
        assertEquals(FULL,m.writes);assertEquals(sequence(FULL.toArray(new String[0])),m.calls);
        assertEquals("400",TimerEditor.find(done,"g-400").timerId);assertEquals("401",TimerEditor.find(done,"g-401").timerId);
        assertTrue(TimerEditor.exactMirrorShown(done));assertTrue(TimerEditor.find(done,"g-401").enabled);
    }
    @Test public void oneBoundaryAndNoOpDoNotTouchOtherMember()throws Exception{
        Mock m=seeded(true);ScheduleBook opening=m.open();m.resetTrace();
        ScheduleBook done=m.apply(opening,TimerEditor.Change.SAVE,"g-401",week(SHARED,MON_TUES,"08:10","09:20"));
        assertEquals(Arrays.asList("status g-401 0","edit g-400","status g-401 1"),m.writes);
        m.resetTrace();m.apply(done,TimerEditor.Change.SAVE,"g-401",week(SHARED,MON_TUES,"08:10","09:20"));assertTrue(m.writes.isEmpty());
    }
    @Test public void movingWeekdaysStillVerifiesEachIndividualStep()throws Exception{
        Mock m=seeded(true);ScheduleBook b=m.open();m.resetTrace();
        ScheduleBook done=m.apply(b,TimerEditor.Change.SAVE,"g-401",week(SHARED,FRIDAY,"08:10","09:05"));
        assertEquals(FULL,m.writes);assertEquals(FRIDAY,TimerEditor.find(done,"g-400").mask);assertEquals(FRIDAY,TimerEditor.find(done,"g-401").mask);
    }
    @Test public void pausedRecoveryAcrossSessionsDoesNotReactivateOn()throws Exception{
        Mock m=seeded(true);ScheduleBook b=m.open();m.resetTrace();
        m.fault="stillActive";m.faultAt=1;blocked(m,b,TimerEditor.Change.SAVE,"g-401",edit());
        assertEquals(Collections.singletonList("status g-401 0"),m.writes);
        m.history=new Memory(m.history.record);m.fault="";m.resetTrace();b=m.open();m.resetTrace();
        ScheduleBook updated=m.apply(b,TimerEditor.Change.SAVE,"g-401",edit());
        assertEquals(Arrays.asList("edit g-400","edit g-401"),m.writes);assertFalse(TimerEditor.find(updated,"g-401").enabled);
    }
    @Test public void creationFridayAndSecondPairRequireAndPreserveExactCohort()throws Exception{
        Mock m=seeded(true);ScheduleBook b=m.open();m.resetTrace();
        ScheduleBook done=m.apply(b,TimerEditor.Change.SAVE,null,week(OTHER,FRIDAY,"15:10","15:50"));
        assertEquals(4,done.rules.size());assertEquals(sequence("create false","create true"),m.calls);
        assertTrue(TimerEditor.find(done,"g-403").enabled);
    }
    @Test public void offOnlyCanBeCreatedEditedDisabledEnabledAndDeleted()throws Exception{
        Mock m=new Mock();ScheduleBook b=m.open();m.resetTrace();
        b=m.apply(b,TimerEditor.Change.SAVE,null,plan(null,"13:00"));assertEquals(sequence("create false"),m.calls);
        m.resetTrace();b=m.apply(b,TimerEditor.Change.SAVE,"g-400",plan(null,"13:30"));assertEquals(sequence("edit g-400"),m.calls);
        m.resetTrace();b=m.apply(b,TimerEditor.Change.DISABLE,"g-400",null);assertEquals(sequence("status g-400 0"),m.calls);
        m.resetTrace();b=m.apply(b,TimerEditor.Change.ENABLE,"g-400",null);assertEquals(sequence("status g-400 1"),m.calls);
        m.resetTrace();b=m.apply(b,TimerEditor.Change.DELETE,"g-400",null);assertTrue(b.rules.isEmpty());
        List<String> expected=new ArrayList<>(List.of("relay"));expected.addAll(sequence("delete g-400"));assertEquals(expected,m.calls);
    }
    @Test public void stopOnlyAndOnDeletionRetainActiveOffEvenDuringHeatingWindow()throws Exception{
        Mock m=seeded(true);ScheduleBook b=m.open();m.resetTrace();Clock during=Clock.fixed(Instant.parse("2026-12-28T06:30:00Z"),ZoneOffset.UTC);
        ScheduleBook paused=m.apply(b,TimerEditor.Change.DISABLE,"g-401",null,during);assertEquals(sequence("status g-401 0"),m.calls);
        assertTrue(TimerEditor.find(paused,"g-400").enabled);m.resetTrace();
        ScheduleBook deleted=m.apply(paused,TimerEditor.Change.DELETE,"g-401",null,during);assertEquals(sequence("delete g-401"),m.calls);
        assertNull(TimerEditor.find(deleted,"g-401"));assertTrue(TimerEditor.find(deleted,"g-400").enabled);
    }
    @Test public void enablingPausedPairOnlyUsesItsVerifiedActiveOff()throws Exception{
        Mock m=seeded(false);ScheduleBook opening=m.open();m.resetTrace();
        ScheduleBook enabled=m.apply(opening,TimerEditor.Change.ENABLE,"g-401",null);
        assertTrue(TimerEditor.find(enabled,"g-401").enabled);assertEquals(sequence("status g-401 1"),m.calls);
    }
    @Test public void onEditMovesNeitherRowDuringExistingHeatingWindow()throws Exception{
        Mock m=seeded(true);ScheduleBook b=m.open();m.resetTrace();Clock during=Clock.fixed(Instant.parse("2026-12-28T06:30:00Z"),ZoneOffset.UTC);
        try{m.apply(b,TimerEditor.Change.SAVE,"g-401",edit(),during);fail();}catch(TimerEditor.Blocked e){assertTrue(e.getMessage().contains("חלון חימום"));}
        assertTrue(m.writes.isEmpty());
    }
    @Test public void missingOrChangedProjectionAndRawShapeFaultsAlwaysPreventWrites()throws Exception{
        for(String fault:List.of("id","duplicateId","alias","time","days","timezone","date","omittedStatus","actionCode","actionValue",
            "category","missing","extra","duplicateGroup","unavailable","partial","paginated","stale")){
            Mock m=seeded(true);ScheduleBook b=m.open();m.resetTrace();m.fault=fault;
            blocked(m,b,TimerEditor.Change.SAVE,"g-401",edit());assertTrue(fault,m.writes.isEmpty());
        }
    }
    @Test public void disappearanceOrTombstoneCannotBecomeAStandaloneOffOrNewFridayEntryAfterFreshSession()throws Exception{
        for(boolean tombstone:List.of(true,false)){
            Mock m=seeded(true);ScheduleBook previously=m.open();m.resetTrace();
            if(tombstone)m.table.get("g-401").put("status",2);else m.table.remove("g-401");
            blocked(m,previously,TimerEditor.Change.SAVE,"g-401",edit());
            m.history=new Memory(m.history.record);
            ScheduleBook onlyOff=m.open();assertNull(TimerEditor.find(onlyOff,"g-401"));
            for(TimerEditor.Change c:List.of(TimerEditor.Change.SAVE,TimerEditor.Change.DELETE,TimerEditor.Change.DISABLE,TimerEditor.Change.COMPLETE_PAIR))
                blocked(m,onlyOff,c,"g-400",c==TimerEditor.Change.SAVE?week(SHARED,MON_TUES,null,"09:45"):edit());
            blocked(m,onlyOff,TimerEditor.Change.SAVE,null,week(OTHER,FRIDAY,"15:10","15:50"));
            blocked(m,onlyOff,TimerEditor.Change.SAVE,null,week(OTHER,FRIDAY,null,"15:50"));
            assertEquals("09:05",m.table.get("g-400").getString("time"));assertTrue(m.writes.isEmpty());
        }
    }
    @Test public void classicOnlyAlternateEntryAndIncompleteEmptyOpeningCannotWrite()throws Exception{
        Mock m=seeded(true);ScheduleBook b=m.open();m.resetTrace();m.fault="missing";
        ScheduleBook singleFeed=m.open();assertNotNull(TimerEditor.pairFor(singleFeed,TimerEditor.find(singleFeed,"g-401")));
        blocked(m,singleFeed,TimerEditor.Change.SAVE,"g-401",edit());blocked(m,b,TimerEditor.Change.DISABLE,"g-401",null);
        Mock empty=new Mock();empty.fault="unavailable";ScheduleBook emptyMissing=empty.open();
        blocked(empty,emptyMissing,TimerEditor.Change.SAVE,null,plan(null,"11:30"));assertTrue(empty.writes.isEmpty());assertTrue(m.writes.isEmpty());
    }
    @Test public void oldOnStillActiveInV2AfterPauseNeverMovesOff()throws Exception{
        Mock m=seeded(true);ScheduleBook b=m.open();m.resetTrace();m.fault="stillActive";m.faultAt=1;
        blocked(m,b,TimerEditor.Change.SAVE,"g-401",edit());
        assertEquals(List.of("status g-401 0"),m.writes);assertEquals("09:05",m.table.get("g-400").getString("time"));
    }
    @Test public void advancingButPreWriteReplyNeverConfirmsPause()throws Exception{
        Mock m=seeded(true);ScheduleBook b=m.open();m.resetTrace();m.fault="advanceButPreWrite";m.faultAt=1;
        blocked(m,b,TimerEditor.Change.SAVE,"g-401",edit());assertEquals(List.of("status g-401 0"),m.writes);
    }
    @Test public void everyRejectedOrLostWriteStopsImmediatelyIncludingFinalAck()throws Exception{
        for(int stage=1;stage<=4;stage++)for(boolean lost:List.of(true,false)){
            Mock m=seeded(true);ScheduleBook b=m.open();m.resetTrace();m.failAt=stage;m.lost=lost;
            Exception failure=blocked(m,b,TimerEditor.Change.SAVE,"g-401",edit());
            assertEquals(FULL.subList(0,stage),m.writes);assertEquals(FULL.get(stage-1),m.calls.get(m.calls.size()-1));
            if(stage==4&&lost){assertEquals(1,m.table.get("g-401").getInt("status"));String text=TimerEditor.mutationFailure(failure,true);
                for(String word:List.of("פעילה או מושבתת","בשעה הישנה","לשעה החדשה","לא אומת","שתי השורות","כיבוי חירום","מתג הפיזי"))assertTrue(word,text.contains(word));}
        }
    }
    @Test public void anyBadReadbackStopsBeforeTheFollowingWrite()throws Exception{
        for(int stage=1;stage<=4;stage++)for(String fault:List.of("partial","missing","stale","unavailable")){
            Mock m=seeded(true);ScheduleBook b=m.open();m.resetTrace();m.fault=fault;m.faultAt=stage;
            blocked(m,b,TimerEditor.Change.SAVE,"g-401",edit());assertEquals(FULL.subList(0,stage),m.writes);
        }
    }
    @Test public void replacementChildOrAutoEnabledOnHaltsWithoutRollback()throws Exception{
        for(String fault:List.of("replaceChild","autoEnable")){
            Mock m=seeded(true);ScheduleBook b=m.open();m.resetTrace();m.fault=fault;m.faultAt=fault.equals("autoEnable")?3:2;
            blocked(m,b,TimerEditor.Change.SAVE,"g-401",edit());assertEquals(FULL.subList(0,m.faultAt),m.writes);
        }
    }
    @Test public void inactiveOffOrBadProjectionAfterCreationSendsNoOn()throws Exception{
        for(String fault:List.of("offInactive","unavailable","partial")){
            Mock m=new Mock();ScheduleBook b=m.open();m.resetTrace();m.fault=fault;m.faultAt=1;
            blocked(m,b,TimerEditor.Change.SAVE,null,plan("08:10","09:05"));assertEquals(List.of("create false"),m.writes);
        }
    }
    @Test public void lostCreationAckIsNotRetriedAndCutoffRemains()throws Exception{
        for(int stage:List.of(1,2)){
            Mock m=new Mock();ScheduleBook b=m.open();m.resetTrace();m.failAt=stage;m.lost=true;
            blocked(m,b,TimerEditor.Change.SAVE,null,plan("08:10","09:05"));
            assertEquals(Arrays.asList("create false","create true").subList(0,stage),m.writes);
            assertEquals(1,m.table.get("g-400").getInt("status"));assertEquals(stage,m.table.size());
        }
    }
    @Test public void orphanCompletionDoesNotTouchExistingOffAndCanBeCalledOnlyOnExactFeed()throws Exception{
        Mock m=new Mock();ScheduleBook b=m.open();b=m.apply(b,TimerEditor.Change.SAVE,null,plan(null,"09:05"));m.resetTrace();
        assertTrue(TimerEditor.canCompletePair(b,TimerEditor.find(b,"g-400")));
        ScheduleBook done=m.apply(b,TimerEditor.Change.COMPLETE_PAIR,"g-400",plan("08:10","09:05"));
        assertEquals(sequence("create true"),m.calls);assertTrue(TimerEditor.find(done,"g-400").enabled);
    }
    @Test public void noOffDisableDeleteOrEditWhenPairedOrPossiblyNeeded()throws Exception{
        Mock m=seeded(true);ScheduleBook b=m.open();m.resetTrace();
        for(TimerEditor.Change c:List.of(TimerEditor.Change.DELETE,TimerEditor.Change.DISABLE,TimerEditor.Change.SAVE))blocked(m,b,c,"g-400",edit());
        assertTrue(m.writes.isEmpty());
        Mock another=new Mock();b=another.open();b=another.apply(b,TimerEditor.Change.SAVE,null,plan(null,"09:05"));another.resetTrace();another.relayOn=true;
        blocked(another,b,TimerEditor.Change.DELETE,"g-400",null);assertEquals(List.of("relay"),another.calls);assertTrue(another.writes.isEmpty());
    }
    @Test public void deletingAGroupChecksCascadeOrPretendAcknowledgementWithoutSecondDelete()throws Exception{
        for(String fault:List.of("cascade","noop")){
            Mock m=seeded(true);ScheduleBook b=m.open();m.resetTrace();m.fault=fault;m.faultAt=1;
            blocked(m,b,TimerEditor.Change.DELETE,"g-401",null);assertEquals(List.of("delete g-401"),m.writes);
        }
    }
    @Test public void bothContainmentAndBothPartialOverlapDirectionsBlockWithActualCutoff()throws Exception{
        for(String[] k:new String[][]{{"08:00","09:00","09:00"},{"09:00","11:00","10:00"},{"06:00","08:00","08:00"},{"06:00","11:00","10:00"}}){
            Mock m=seeded(true);m.table.get("g-400").put("time","10:00");m.table.get("g-401").put("time","07:00");
            ScheduleBook b=m.open();m.resetTrace();
            Exception failure=blocked(m,b,TimerEditor.Change.SAVE,null,week(OTHER,MON_TUES,k[0],k[1]));
            String msg=failure.getMessage();for(String text:List.of("חופף","תזמון קיים ביום שני","07:00","10:00",k[2],"בחרו שעות אחרות"))assertTrue(msg,msg.contains(text));
            assertTrue(m.writes.isEmpty());
        }
    }
    @Test public void adjacencyIsAllowedWithWarningExactFourIsClearAndInternalThreeStillBlocked()throws Exception{
        for(String start:List.of("10:00","10:03","10:04")){
            Mock m=seeded(true);m.table.get("g-400").put("time","10:00");m.table.get("g-401").put("time","07:00");
            ScheduleBook b=m.open();m.resetTrace();
            TimerEditor.Plan requested=week(OTHER,MON_TUES,start,"11:00");
            String warning=TimerEditor.planWarning(requested,b,Set.of(),CLOCK.instant(),4);
            assertEquals(start,start.equals("10:04"),warning.isEmpty());
            if(start.equals("10:00"))assertTrue(warning,warning.contains("לאותה שעה"));
            Exception internal=blocked(m,b,TimerEditor.Change.SAVE,null,week(OTHER,MON_TUES,"11:00","11:03"));
            assertTrue(internal.getMessage().contains("4 דקות"));assertTrue(m.writes.isEmpty());
            m.apply(b,TimerEditor.Change.SAVE,null,requested);assertEquals(sequence("create false","create true"),m.calls.subList(2,m.calls.size()));
        }
    }
    @Test public void identicalHoursDifferentDaysAllowedButEditingToOverlapBlocksBeforePause()throws Exception{
        Mock m=seeded(true);ScheduleBook b=m.open();
        b=m.apply(b,TimerEditor.Change.SAVE,null,week(OTHER,FRIDAY,"08:10","09:05"));m.resetTrace();
        Exception failure=blocked(m,b,TimerEditor.Change.SAVE,"g-403",week(OTHER,MON_TUES,"08:20","09:25"));
        assertTrue(failure.getMessage().contains("חופף"));assertTrue(failure.getMessage().contains("09:05"));assertTrue(m.writes.isEmpty());
    }
    @Test public void unknownStartSeenInOnlyV2SurvivesProcessRestartAndBlocksEmptyCohort()throws Exception{
        Mock m=new Mock();m.fault="extra";ScheduleBook onlyV2=m.open();assertTrue(onlyV2.rules.isEmpty());
        assertFalse(TimerEditor.exactWriteView(onlyV2));
        java.io.File disk=java.nio.file.Files.createTempDirectory("synthetic-schedules").toFile();
        VerifiedScheduleWriter.rememberRead(new ScheduleHistory(disk),onlyV2);
        m.history=new Memory(new ScheduleHistory(disk).read());m.fault="";
        ScheduleBook empty=m.open();assertTrue(TimerEditor.exactWriteView(empty));assertFalse(VerifiedScheduleWriter.offered(m.history,empty));
        blocked(m,empty,TimerEditor.Change.SAVE,null,week(OTHER,FRIDAY,"15:10","15:50"));assertTrue(m.writes.isEmpty());
    }
    @Test public void unrelatedChangeEvenInBothFeedsStopsBeforeFirstOrNextWrite()throws Exception{
        Mock m=seeded(true);
        m.table.put("g-402",row(OTHER+"-OFF","00000000",FRIDAY,"17:00",false,1,m.next++,false));
        ScheduleBook b=m.open();m.resetTrace();m.table.get("g-402").put("time","17:10");
        blocked(m,b,TimerEditor.Change.SAVE,"g-401",edit());assertTrue(m.writes.isEmpty());
        b=m.open();m.resetTrace();m.fault="changeUnrelated";m.faultAt=1;
        blocked(m,b,TimerEditor.Change.SAVE,"g-401",edit());assertEquals(List.of("status g-401 0"),m.writes);
    }
    @Test public void leadTimeIsRecheckedAfterCreatingOffBeforeSendingOn()throws Exception{
        Mock m=new Mock();ScheduleBook b=m.open();m.resetTrace();
        TimerEditor.Plan p=new TimerEditor.Plan(SHARED,null,LocalDate.of(2026,12,27),time("08:10"),time("09:05"),true);
        Clock crossing=new Clock(){
            final ZoneId zone=ZoneOffset.UTC;
            public ZoneId getZone(){return zone;}
            public Clock withZone(ZoneId z){return Clock.fixed(instant(),z);}
            public Instant instant(){return Instant.parse(m.writes.isEmpty()?"2026-12-27T06:04:00Z":"2026-12-27T06:06:00Z");}
        };
        try{m.apply(b,TimerEditor.Change.SAVE,null,p,crossing);fail();}catch(TimerEditor.Blocked e){assertTrue(e.getMessage().contains("5 דקות"));}
        assertEquals(sequence("create false"),m.calls);
    }
    @Test public void verifiedPausedPairWithMismatchedDaysCanBeRepairedButNotEnabled()throws Exception{
        Mock m=seeded(false);m.table.get("g-400").put("loops",FRIDAY).put("time","09:35");
        ScheduleBook b=m.open();m.resetTrace();
        TimerEditor.Plan wanted=week(SHARED,FRIDAY,"08:25","09:35");
        assertEquals(MON_TUES,m.table.get("g-401").getString("loops"));assertEquals(0,m.table.get("g-401").getInt("status"));
        blocked(m,b,TimerEditor.Change.ENABLE,"g-401",null);assertTrue(m.writes.isEmpty());
        m.resetTrace();ScheduleBook repaired=m.apply(b,TimerEditor.Change.SAVE,"g-401",wanted);
        assertEquals(sequence("edit g-401"),m.calls);assertFalse(TimerEditor.find(repaired,"g-401").enabled);
        assertEquals(FRIDAY,TimerEditor.find(repaired,"g-401").mask);
    }
    @Test public void rejectedThirdWriteOfPartialPairEditRemainsHeld()throws Exception{
        Mock m=seeded(true);ScheduleBook b=m.open();m.resetTrace();
        TimerEditor.Plan wanted=week(SHARED,FRIDAY,"08:25","09:35");
        m.failAt=3;blocked(m,b,TimerEditor.Change.SAVE,"g-401",wanted);
        assertEquals(FULL.subList(0,3),m.writes);assertEquals(FRIDAY,m.table.get("g-400").getString("loops"));
        assertEquals(MON_TUES,m.table.get("g-401").getString("loops"));assertEquals(0,m.table.get("g-401").getInt("status"));
        m.history=new Memory(m.history.record);m.failAt=-1;m.resetTrace();b=m.open();m.resetTrace();
        blocked(m,b,TimerEditor.Change.ENABLE,"g-401",null);blocked(m,b,TimerEditor.Change.SAVE,"g-401",wanted);
        assertFalse(VerifiedScheduleWriter.offered(m.history,b));assertTrue(m.writes.isEmpty());
    }
    @Test public void auditLostOffAckAndHiddenAcceptedRowCannotDuplicateOnRetry()throws Exception {
        Mock m=new Mock(); ScheduleBook opening=m.open(); m.resetTrace();
        m.failAt=1; m.lost=true;
        blocked(m,opening,TimerEditor.Change.SAVE,null,week(SHARED,FRIDAY,null,"09:05"));
        assertEquals(List.of("create false"),m.writes);
        assertEquals(1,m.table.size());
        m.hiddenAliases.add(SHARED+"-OFF");
        m.history=new Memory(m.history.record); m.failAt=-1; m.resetTrace();
        ScheduleBook afterRestart=m.open(); assertTrue(afterRestart.rules.isEmpty());
        try{m.apply(afterRestart,TimerEditor.Change.SAVE,null,week(OTHER,FRIDAY,null,"09:05"));}catch(TimerEditor.Blocked expected){}
        assertTrue(m.writes.toString(),m.writes.isEmpty());
    }
    @Test public void auditNaturalOneOffExpiryDoesNotPermanentlyLockOtherWrites()throws Exception {
        Mock m=seeded(true);ScheduleBook opening=m.open();
        LocalDate expired=LocalDate.now(ScheduleBook.ISRAEL).minusDays(2);
        Clock beforeExpiry=Clock.fixed(expired.atStartOfDay(ScheduleBook.ISRAEL).toInstant(),ZoneOffset.UTC);
        TimerEditor.Plan once=new TimerEditor.Plan(OTHER,null,expired,null,time("08:10"),false);
        m.apply(opening,TimerEditor.Change.SAVE,null,once,beforeExpiry);
        assertEquals(1,ScheduleEvidence.read(m.history).oneOff.size());
        m.table.remove("g-402");m.history=new Memory(m.history.record);m.resetTrace();
        ScheduleBook refreshed=m.open();assertTrue(VerifiedScheduleWriter.offered(m.history,refreshed));assertTrue(m.writes.isEmpty());
        assertNotNull(m.apply(refreshed,TimerEditor.Change.SAVE,"g-401",edit()));
    }
    @Test public void futureOneOffOrKnownWeeklyOmissionCannotBeTreatedAsExpiry()throws Exception {
        for(boolean week:List.of(true,false)){
            Mock m=seeded(true);ScheduleBook opening=m.open();
            TimerEditor.Plan p=week?week(OTHER,FRIDAY,null,"15:35"):new TimerEditor.Plan(OTHER,null,LocalDate.now(ScheduleBook.ISRAEL).plusDays(3),null,time("15:35"),false);
            m.apply(opening,TimerEditor.Change.SAVE,null,p);m.table.remove("g-402");m.history=new Memory(m.history.record);m.resetTrace();
            ScheduleBook visible=m.open();assertFalse(VerifiedScheduleWriter.offered(m.history,visible));
            blocked(m,visible,TimerEditor.Change.SAVE,"g-401",edit());assertTrue(m.writes.isEmpty());
        }
    }
    @Test public void expiredDatesNeverOverrideAnUnresolvedAttempt()throws Exception {
        Mock m=new Mock();ScheduleBook b=m.open();
        LocalDate expired=LocalDate.now(ScheduleBook.ISRAEL).minusDays(2);
        Clock beforeExpiry=Clock.fixed(expired.atStartOfDay(ScheduleBook.ISRAEL).toInstant(),ZoneOffset.UTC);
        TimerEditor.Plan once=new TimerEditor.Plan(OTHER,null,expired,null,time("08:10"),false);
        m.failAt=1;m.lost=true;
        try{m.apply(b,TimerEditor.Change.SAVE,null,once,beforeExpiry);fail();}catch(IOException expected){}
        m.table.clear();m.history=new Memory(m.history.record);m.resetTrace();
        ScheduleBook visible=m.open();assertFalse(VerifiedScheduleWriter.offered(m.history,visible));
        assertNotNull(ScheduleEvidence.read(m.history).pending);blocked(m,visible,TimerEditor.Change.SAVE,null,week(SHARED,FRIDAY,null,"09:05"));
        assertTrue(m.writes.isEmpty());
    }
    @Test public void auditIdentifiedActiveStartCanBeStoppedEvenIfItsPairedCutoffDoesNotMatch()throws Exception {
        Mock m=seeded(true); m.table.get("g-400").put("loops",FRIDAY); ScheduleBook b=m.open(); m.resetTrace();
        m.apply(b,TimerEditor.Change.DISABLE,"g-401",null);
        assertEquals(List.of("status g-401 0"),m.writes);
        assertEquals(1,m.table.get("g-400").getInt("status"));
    }
    @Test public void auditCloseAdjacentDaysGetWarningWithoutHardOverlap()throws Exception {
        Mock m=seeded(true); m.table.get("g-400").put("loops","0100000").put("time","23:58"); m.table.get("g-401").put("loops","0100000").put("time","23:30");
        ScheduleBook b=m.open(); TimerEditor.Plan t=week(OTHER,"0010000","00:01","00:40");
        assertTrue(TimerEditor.validate(t,TimerEditor.validationView(b),Set.of(),CLOCK.instant(),4).isEmpty());
        assertFalse(TimerEditor.planWarning(t,b,Set.of(),CLOCK.instant(),4).isEmpty());
    }
    @Test public void auditLostOnAckAndHiddenAcceptedStartCannotDuplicateOrphanCompletion()throws Exception {
        Mock m=new Mock();
        ScheduleBook cutoff=m.apply(m.open(),TimerEditor.Change.SAVE,null,week(SHARED,FRIDAY,null,"09:05"));
        TimerEditor.Plan paired=week(SHARED,FRIDAY,"08:10","09:05");
        m.resetTrace(); m.failAt=1; m.lost=true;
        blocked(m,cutoff,TimerEditor.Change.COMPLETE_PAIR,"g-400",paired);
        assertEquals(List.of("create true"),m.writes); assertEquals(2,m.table.size());
        m.hiddenAliases.add(SHARED+"-ON");
        m.history=new Memory(m.history.record); m.failAt=-1; m.resetTrace();
        ScheduleBook opening=m.open(); assertTrue(TimerEditor.canCompletePair(opening,TimerEditor.find(opening,"g-400")));
        try{m.apply(opening,TimerEditor.Change.COMPLETE_PAIR,"g-400",paired);}catch(TimerEditor.Blocked expected){}
        assertTrue(m.writes.toString(),m.writes.isEmpty());
    }
    @Test public void exactPositiveConfirmationResolvesLostCreateWithoutContinuingOldPlan()throws Exception {
        Mock m=new Mock();ScheduleBook b=m.open();m.failAt=1;m.lost=true;
        blocked(m,b,TimerEditor.Change.SAVE,null,week(SHARED,FRIDAY,"08:10","09:05"));
        assertEquals(List.of("create false"),m.writes);assertNotNull(ScheduleEvidence.read(m.history).pending);
        m.history=new Memory(m.history.record);m.resetTrace();m.table.get("g-400").put("time","09:15");
        ScheduleBook wrong=m.open();assertFalse(VerifiedScheduleWriter.offered(m.history,wrong));assertTrue(m.writes.isEmpty());
        m.table.get("g-400").put("time","09:05");ScheduleBook confirmed=m.open();
        assertTrue(VerifiedScheduleWriter.offered(m.history,confirmed));assertNull(ScheduleEvidence.read(m.history).pending);
        assertTrue(m.writes.isEmpty());assertTrue(TimerEditor.canCompletePair(confirmed,TimerEditor.find(confirmed,"g-400")));
    }
    @Test public void invalidPauseReadbackStopsAndPreservesCutoffWhenItsDaysDiffer()throws Exception {
        Mock m=seeded(true);m.table.get("g-400").put("loops",FRIDAY);ScheduleBook b=m.open();m.resetTrace();
        m.fault="stillActive";m.faultAt=1;blocked(m,b,TimerEditor.Change.DISABLE,"g-401",null);
        assertEquals(List.of("status g-401 0"),m.writes);assertEquals(1,m.table.get("g-400").getInt("status"));
        assertEquals(FRIDAY,m.table.get("g-400").getString("loops"));assertNotNull(ScheduleEvidence.read(m.history).pending);
    }
    @Test public void lostDeleteCannotBeClearedByDisappearanceWithoutAcknowledgement()throws Exception {
        Mock m=seeded(true);ScheduleBook b=m.open();m.resetTrace();m.failAt=1;m.lost=true;
        blocked(m,b,TimerEditor.Change.DELETE,"g-401",null);assertNull(m.table.get("g-401"));m.history=new Memory(m.history.record);m.resetTrace();
        ScheduleBook after=m.open();assertNotNull(ScheduleEvidence.read(m.history).pending);
        assertFalse(VerifiedScheduleWriter.offered(m.history,after));blocked(m,after,TimerEditor.Change.SAVE,null,week(OTHER,FRIDAY,null,"09:05"));
        assertTrue(m.writes.isEmpty());
    }
    @Test public void journalFailureBeforeDispatchPreventsAnyWrite()throws Exception {
        Mock m=new Mock();ScheduleBook b=m.open();m.resetTrace();String earlier=m.history.record;
        VerifiedScheduleWriter.History fullDisk=new VerifiedScheduleWriter.History(){
            public String read(){return earlier;}
            public void write(String s)throws IOException{throw new IOException("Synthetic disk full");}
        };
        try{m.session().updateSchedules(TimerEditor.Change.SAVE,b,null,week(OTHER,FRIDAY,null,"09:05"),fullDisk,CLOCK,4);fail();}
        catch(IOException expected){assertTrue(expected.getMessage().contains("disk full"));}
        assertTrue(m.writes.isEmpty());
    }
    @Test public void acknowledgedStatusIsNotReconciledFromItsOriginalState()throws Exception {
        Mock m=seeded(true);ScheduleBook b=m.open();m.resetTrace();m.fault="stillActive";m.faultAt=1;
        blocked(m,b,TimerEditor.Change.DISABLE,"g-401",null);m.fault="";
        m.table.get("g-401").put("status",1);m.history=new Memory(m.history.record);m.resetTrace();
        ScheduleBook old=m.open();assertFalse(VerifiedScheduleWriter.offered(m.history,old));
        assertTrue(ScheduleEvidence.read(m.history).pending.ack);
        m.table.get("g-401").put("status",0);ScheduleBook expected=m.open();
        assertTrue(VerifiedScheduleWriter.offered(m.history,expected));assertTrue(m.writes.isEmpty());
    }
    @Test public void auditLostOffMoveCannotBeDismissedFromOldRowsAndAllowUnsafeEnable()throws Exception {
        Mock m=seeded(true); ScheduleBook b=m.open(); m.resetTrace();
        JSONObject oldOff=new JSONObject(m.table.get("g-400").toString());
        m.failAt=2; m.lost=true;
        blocked(m,b,TimerEditor.Change.SAVE,"g-401",week(SHARED,FRIDAY,"08:20","09:20"));
        assertEquals(List.of("status g-401 0","edit g-400"),m.writes);
        assertEquals(FRIDAY,m.table.get("g-400").getString("loops"));
        assertNotNull(ScheduleEvidence.read(m.history).pending);
        m.staleRows.put("g-400",oldOff);m.history=new Memory(m.history.record);m.failAt=-1;m.resetTrace();
        ScheduleBook review=m.open(); assertEquals(MON_TUES,TimerEditor.find(review,"g-400").mask);
        try{m.apply(review,TimerEditor.Change.ENABLE,"g-401",null);}catch(TimerEditor.Blocked expected){}
        assertTrue(m.writes.toString(),m.writes.isEmpty());
    }
    @Test public void auditKnownNotSentOneOffDoesNotPermanentlyLockAllWrites()throws Exception {
        Mock m=new Mock();ScheduleBook opening=m.open();m.resetTrace();
        LocalDate date=LocalDate.of(2026,12,27);
        Clock jumps=new Clock(){
            public ZoneId getZone(){return ZoneOffset.UTC;}
            public Clock withZone(ZoneId z){return this;}
            public Instant instant(){return m.history.record.contains("\"pending\":null")?date.atStartOfDay(ScheduleBook.ISRAEL).toInstant():date.plusDays(1).atStartOfDay(ScheduleBook.ISRAEL).toInstant();}
        };
        TimerEditor.Plan draft=new TimerEditor.Plan(OTHER,null,date,null,time("09:05"),false);
        try{m.apply(opening,TimerEditor.Change.SAVE,null,draft,jumps);fail();}catch(IOException expected){assertEquals("Invalid planned time",expected.getMessage());}
        assertTrue(m.writes.isEmpty());
        ScheduleBook review=m.open();assertTrue("no mutation was sent",VerifiedScheduleWriter.offered(m.history,review));
    }
    @Test public void interruptedAfterJournalSyncCannotUseOldRowsAsCancellation()throws Exception{
        Mock m=seeded(true);ScheduleBook before=m.open();ScheduleBook.Rule active=TimerEditor.find(before,"g-401");
        List<ScheduleBook.Rule> expected=new ArrayList<>(before.rules);expected.remove(active);
        expected.add(new ScheduleBook.Rule(active.id,active.name,active.mask,active.zone,active.clock,active.oneDay,
            active.on,false,active.editable,active.appPush,active.timerId));
        ScheduleEvidence saved=ScheduleEvidence.read(m.history);
        saved.pending=new ScheduleEvidence.Pending(before,expected,null,active,false,System.currentTimeMillis()-1000);
        saved.save(m.history);m.history=new Memory(m.history.record);m.resetTrace();
        for(int read=0;read<3;read++)assertFalse(VerifiedScheduleWriter.offered(m.history,m.open()));
        assertNotNull(ScheduleEvidence.read(m.history).pending);
        assertTrue(m.writes.isEmpty());
    }
    @Test public void missingAcknowledgementAfterProviderRejectionDoesNotClearFromOldInventory()throws Exception{
        Mock m=seeded(true);ScheduleBook b=m.open();m.resetTrace();m.failAt=1;
        blocked(m,b,TimerEditor.Change.DISABLE,"g-401",null);
        assertEquals(List.of("status g-401 0"),m.writes);
        assertEquals(1,m.table.get("g-401").getInt("status"));
        m.history=new Memory(m.history.record);m.resetTrace();
        assertFalse(VerifiedScheduleWriter.offered(m.history,m.open()));
        assertTrue(m.writes.isEmpty());
    }
    @Test public void lostStatusRequiresPositiveIntendedRowsEvenAfterRestart()throws Exception{
        Mock m=seeded(true);ScheduleBook opening=m.open();m.resetTrace();m.failAt=1;m.lost=true;
        JSONObject previous=new JSONObject(m.table.get("g-401").toString());
        blocked(m,opening,TimerEditor.Change.DISABLE,"g-401",null);
        m.history=new Memory(m.history.record);m.staleRows.put("g-401",previous);m.resetTrace();
        assertFalse(VerifiedScheduleWriter.offered(m.history,m.open()));
        m.staleRows.clear();assertTrue(VerifiedScheduleWriter.offered(m.history,m.open()));
        assertNull(ScheduleEvidence.read(m.history).pending);assertTrue(m.writes.isEmpty());
    }
    @Test public void supportSummaryForChangedOffOmitsAliasAndMachineIdentifiers()throws Exception{
        Mock m=seeded(true);ScheduleBook b=m.open();m.resetTrace();m.failAt=2;m.lost=true;
        blocked(m,b,TimerEditor.Change.SAVE,"g-401",week(SHARED,FRIDAY,"08:20","09:20"));
        String text=ScheduleEvidence.read(m.history).pending.supportSummary();
        assertTrue(text,text.contains("לפני הבקשה: כיבוי")&&text.contains("מצב מבוקש: כיבוי")&&text.contains("09:20")&&text.contains("ו׳"));
        assertFalse(text,text.contains(SHARED)||text.contains("g-400"));
    }

    @Test public void invalidPayloadAtPreparationNeverArmsJournal()throws Exception{
        Mock m=new Mock();ScheduleBook opening=m.open();m.resetTrace();
        java.util.concurrent.atomic.AtomicInteger ticks=new java.util.concurrent.atomic.AtomicInteger();
        LocalDate d=LocalDate.of(2026,12,27);Instant midnight=d.atStartOfDay(ScheduleBook.ISRAEL).toInstant();
        Clock jumps=new Clock(){
            public ZoneId getZone(){return ZoneOffset.UTC;}
            public Clock withZone(ZoneId z){return this;}
            public Instant instant(){return ticks.incrementAndGet()<=2?midnight:midnight.plusSeconds(86400);}
        };
        TimerEditor.Plan draft=new TimerEditor.Plan(OTHER,null,d,null,time("09:05"),false);
        try{m.apply(opening,TimerEditor.Change.SAVE,null,draft,jumps);fail();}
        catch(IOException expected){assertEquals("Invalid planned time",expected.getMessage());}
        assertTrue(m.writes.isEmpty());assertNull(ScheduleEvidence.read(m.history).pending);
        assertTrue(VerifiedScheduleWriter.offered(m.history,m.open()));
    }

}
