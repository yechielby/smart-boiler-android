package il.boiler.demo;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(manifest=Config.NONE,sdk=34)
public class TuyaClientTest {
    static byte[] secret(){return "FakeSecret1".getBytes(StandardCharsets.US_ASCII);}
    static TuyaClient.Keys keys(String device){return new TuyaClient.Keys("FakeClient1",secret(),device);}
    static JSONObject token()throws Exception{return new JSONObject().put("success",true).put("result",new JSONObject().put("access_token","FakeToken8"));}
    static JSONObject payload(Object relay,long relayAt,long countdownAt,long secs)throws Exception{
        return new JSONObject().put("success",true).put("t",1760000100000L).put("result",new JSONObject().put("properties",new JSONArray()
            .put(new JSONObject().put("code","switch_1").put("time",relayAt).put("value",relay))
            .put(new JSONObject().put("code","countdown_1").put("time",countdownAt).put("value",secs))
            .put(new JSONObject().put("code","relay_status").put("value","memory"))));
    }
    @Test public void ownDeterministicSigningVectors()throws Exception{
        assertEquals("81A75196ADA25A4CF391DF1A0AA0779D58162FEB5C55996368F9B6EFE9109B49",TuyaClient.sign(secret(),"FakeClient1",null,"1760000000000","fakeNonce","/v1.0/token?grant_type=1"));
        assertEquals("604D0A3549301A2A765B0E117848B0433B25BE53E0944E46BB8B161B10589395",TuyaClient.sign(secret(),"FakeClient1","FakeToken8","1760000000000","fakeNonce","/v2.0/cloud/thing/FakeDevice1/shadow/properties"));
    }
    @Test public void onlyFixedHostAndTwoReadingRoutesWithMock()throws Exception{
        List<String> paths=new ArrayList<>();List<String> nonces=new ArrayList<>();
        TuyaClient c=new TuyaClient((url,headers)->{
            assertEquals("https",url.getProtocol());assertEquals("openapi.tuyaeu.com",url.getHost());assertEquals(-1,url.getPort());
            assertFalse(headers.containsValue("FakeSecret1"));assertEquals("FakeClient1",headers.get("client_id"));assertEquals("HMAC-SHA256",headers.get("sign_method"));
            nonces.add(headers.get("nonce"));paths.add(url.getFile());
            if(paths.size()==1){assertFalse(headers.containsKey("access_token"));return token();}
            assertEquals("FakeToken8",headers.get("access_token"));return payload(false,1760000099000L,1760000098000L,600);
        });
        TuyaClient.Snapshot s=c.read(keys("FakeDevice1"));assertEquals(Boolean.FALSE,s.relay);assertEquals(0,s.timerMillis);
        assertEquals(Arrays.asList("/v1.0/token?grant_type=1","/v2.0/cloud/thing/FakeDevice1/shadow/properties"),paths);
        assertEquals(2,new HashSet<>(nonces).size());
    }
    @Test public void writesUseOnlyDocumentedPostIssueRouteAndExactBody()throws Exception{
        List<String> calls=new ArrayList<>(),audited=new ArrayList<>();
        TuyaClient c=new TuyaClient((url,headers,method,body)->{
            assertEquals("https",url.getProtocol());assertEquals(TuyaClient.HOST,url.getHost());assertNull(url.getRef());
            assertEquals(TuyaClient.sign(secret(),"FakeClient1",headers.get("access_token"),headers.get("t"),headers.get("nonce"),url.getFile(),method,body),headers.get("sign"));
            calls.add(method+" "+url.getFile());
            if(calls.size()==1){assertEquals("",body);return token();}
            JSONObject outer=new JSONObject(body);assertEquals(1,outer.length());JSONObject inner=new JSONObject(outer.getString("properties"));assertEquals(1,inner.length());
            if(calls.size()==2)assertEquals(Boolean.TRUE,inner.get("switch_1"));
            if(calls.size()==3)assertEquals(1800,inner.getInt("countdown_1"));
            if(calls.size()==4)assertEquals(Boolean.FALSE,inner.get("switch_1"));
            if(calls.size()==5)assertEquals(0,inner.getInt("countdown_1"));
            return new JSONObject().put("success",true);
        },(r,ok)->{assertTrue(ok);audited.add(r);});
        TuyaClient.Session session=c.open(keys(TuyaClient.CONTROL_DEVICE));
        session.relay(true);session.timer(1800);session.relay(false);session.timer(0);
        assertEquals("GET /v1.0/token?grant_type=1",calls.get(0));
        assertEquals(Collections.nCopies(4,"POST /v2.0/cloud/thing/"+TuyaClient.CONTROL_DEVICE+"/shadow/properties/issue"),calls.subList(1,5));
        assertEquals(Arrays.asList("GET token","POST issue · switch_1","POST issue · countdown_1","POST issue · switch_1","POST issue · countdown_1"),audited);
    }
    @Test public void badCountdownOrUnboundDeviceNeverGetsWrite()throws Exception{
        TuyaClient c=new TuyaClient((url,headers,method,body)->{assertEquals("GET",method);return token();},(r,ok)->{});
        TuyaClient.Session other=c.open(keys("UnrelatedDevice"));
        try{other.relay(true);fail();}catch(java.io.IOException expected){}
        TuyaClient.Session bound=c.open(keys(TuyaClient.CONTROL_DEVICE));
        for(long n:new long[]{-1,86401})try{bound.timer(n);fail();}catch(java.io.IOException expected){}
    }
    @Test public void startCarriesOnAndCountdownInOneMessage()throws Exception{
        List<String> bodies=new ArrayList<>();
        TuyaClient c=new TuyaClient((url,headers,method,body)->{if(method.equals("GET"))return token();bodies.add(body);return new JSONObject().put("success",true);},(r,ok)->{});
        TuyaClient.Session session=c.open(keys(TuyaClient.CONTROL_DEVICE));session.start(5400);
        assertEquals(1,bodies.size());assertEquals("{\"switch_1\":true,\"countdown_1\":5400}",new JSONObject(bodies.get(0)).getString("properties"));
        for(long n:new long[]{0,59,86460})try{session.start(n);fail();}catch(java.io.IOException expected){}
        assertEquals(1,bodies.size());
    }
    @Test public void operationLogUsesFixedRouteAndKnownTypes()throws Exception{
        List<String> seen=new ArrayList<>();
        TuyaClient c=new TuyaClient((url,headers,method,body)->{
            assertEquals("GET",method);seen.add(url.getFile());if(url.getPath().equals("/v1.0/token"))return token();
            return new JSONObject().put("success",true).put("result",new JSONObject().put("device_id",TuyaClient.CONTROL_DEVICE).put("logs",new JSONArray()).put("has_next",false));
        },(r,ok)->{});
        TuyaClient.Session session=c.open(keys(TuyaClient.CONTROL_DEVICE));assertFalse(session.operationLog(100,200,7).truncated);
        assertEquals("/v2.0/cloud/thing/"+TuyaClient.CONTROL_DEVICE+"/logs?end_time=200&query_type=1&size=20&start_time=100&type=7",seen.get(1));
        try{session.operationLog(100,200,5);fail();}catch(java.io.IOException expected){}
        assertEquals(2,seen.size());
    }
    @Test public void onlyExactDeleteRouteCanPassTransportAllowlist(){
        String timers="/v1.0/devices/"+TuyaClient.CONTROL_DEVICE+"/timers",group=timers+"/categories/"+Schedule.CATEGORY+"/groups/g-1";
        assertTrue(TuyaClient.allowedDeleteRoute(group,"DELETE",""));assertFalse(TuyaClient.allowedDeleteRoute(group,"DELETE","{}"));assertFalse(TuyaClient.allowedDeleteRoute(group,"PUT",""));
        for(String path:Arrays.asList(timers,timers+"/groups/g-1",timers+"/categories/"+Schedule.CATEGORY,group+"/status",group+"/../x",group.replace(TuyaClient.CONTROL_DEVICE,"OtherDevice1")))
            assertFalse(path,TuyaClient.allowedDeleteRoute(path,"DELETE",""));
    }
    @Test public void badIdNeverReachesTransport() throws Exception{
        TuyaClient c=new TuyaClient((url,headers)->{fail("Network should not be called");return null;});
        try{c.read(keys("FakeDevice1/other?x=q"));fail();}catch(java.io.IOException expected){}
    }
    @Test public void tokenErrorStopsAndOnlyNumericCodeIsExposed()throws Exception{
        List<String> paths=new ArrayList<>();
        TuyaClient c=new TuyaClient((url,headers)->{paths.add(url.getPath());return new JSONObject().put("success",false).put("code",1001).put("msg","sensitive response");});
        try{c.read(keys("FakeDevice1"));fail();}catch(TuyaClient.TuyaError e){assertEquals(1001,e.code);assertFalse(e.toString().contains("sensitive"));}
        assertEquals(Collections.singletonList("/v1.0/token"),paths);
    }
    @Test public void relayAndProjectionIndependent()throws Exception{
        long t=1760000090000L;
        TuyaClient.Snapshot on=TuyaClient.parse(payload(true,t,t,60));assertEquals(Boolean.TRUE,on.relay);assertEquals(t,on.relayTime);assertEquals(50000,on.timerMillis);assertEquals("memory",on.recovery);
        assertEquals(0,TuyaClient.parse(payload(true,t,t-1000,60)).timerMillis);
        assertEquals(0,TuyaClient.parse(payload(true,t,t,2)).timerMillis);
        assertEquals(Boolean.TRUE,TuyaClient.parse(payload(true,t,t,2)).relay);
        assertNull(TuyaClient.parse(payload("false",t,t,2)).relay);
    }
}
