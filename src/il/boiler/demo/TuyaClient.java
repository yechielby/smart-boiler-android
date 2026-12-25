package il.boiler.demo;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.Proxy;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONArray;
import org.json.JSONObject;

/** The only network code. Small, fixed route and property allowlists. */
final class TuyaClient {
    static final String HOST="openapi.tuyaeu.com";
    static final String CONTROL_DEVICE=BuildDevice.ID;
    static boolean allowsDeviceControl(String device){return BuildDevice.BOUND&&CONTROL_DEVICE.equals(device);}
    private static final String BASE="https://"+HOST;
    private static final String TOKEN_PATH="/v1.0/token?grant_type=1";
    private static final String BODY_HASH="e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855";
    static final class Keys {
        final String client, device;
        final byte[] secret;
        Keys(String client,byte[] secret,String device){this.client=client;this.secret=secret;this.device=device;}
        void clear(){Arrays.fill(secret,(byte)0);}
    }
    static boolean valid(String s){return s!=null&&s.matches("[A-Za-z0-9]{6,128}");}
    static boolean valid(Keys k){
        if(!valid(k.client)||!valid(k.device)||k.secret.length<6||k.secret.length>128)return false;
        for(byte v:k.secret)if(!((v>='a'&&v<='z')||(v>='A'&&v<='Z')||(v>='0'&&v<='9')))return false;
        return true;
    }
    static final class Snapshot {
        final Boolean relay;
        final long relayTime, serviceTime, timerMillis, timerTime, timerSeconds;
        final String recovery;
        Snapshot(Boolean relay,long relayTime,long serviceTime,long timerMillis,String recovery){
            this(relay,relayTime,serviceTime,timerMillis,relayTime,timerMillis/1000,recovery);
        }
        Snapshot(Boolean relay,long relayTime,long serviceTime,long timerMillis,long timerTime,long timerSeconds,String recovery){
            this.relay=relay;this.relayTime=relayTime;this.serviceTime=serviceTime;this.timerMillis=timerMillis;
            this.timerTime=timerTime;this.timerSeconds=timerSeconds;this.recovery=recovery;
        }
        boolean hasRelay(){return relay!=null&&relayTime>0&&serviceTime>=relayTime;}
        boolean hasTimer(){return timerSeconds>=0&&timerTime>0&&serviceTime>=timerTime;}
    }
    static final class TuyaError extends IOException {
        final int code;
        TuyaError(int code){super("Tuya response rejected");this.code=code;}
    }
    interface Transport { JSONObject get(URL url,Map<String,String> headers) throws Exception; }
    interface Exchange { JSONObject request(URL url,Map<String,String> headers,String method,String body) throws Exception; }
    interface Audit { void record(String route,boolean ok); }
    private final Exchange exchange;
    private final Audit audit;
    TuyaClient(){this((route,ok)->{});}
    TuyaClient(Audit audit){this(TuyaClient::httpsExchange,audit);}
    TuyaClient(Transport transport){this((u,h,m,b)->transport.get(u,h),(r,ok)->{});}
    TuyaClient(Exchange exchange,Audit audit){this.exchange=exchange;this.audit=audit;}
    Snapshot read(Keys keys) throws Exception { return open(keys).read(); }
    private static String props(Keys keys){return "/v2.0/cloud/thing/"+keys.device+"/shadow/properties";}
    Session open(Keys keys) throws Exception {
        if(!valid(keys))throw new IOException("Invalid field format");
        JSONObject tokenResult=request(TOKEN_PATH,keys,null,"GET","","GET token").optJSONObject("result");
        String token=tokenResult==null?"":tokenResult.optString("access_token","");
        if(token.isEmpty()||token.length()>512||!token.matches("[A-Za-z0-9._~-]+"))throw new IOException("Invalid token response");
        return new Session(keys,token);
    }
    final class Session implements BoilerControl.Device, TimerEditor.Server {
        private final Keys keys;
        private final String token;
        private boolean timerWriteAttempted;
        boolean timerWriteAttempted(){return timerWriteAttempted;}
        Session(Keys keys,String token){this.keys=keys;this.token=token;}
        @Override public Snapshot read() throws Exception {
            return parse(request(props(keys),keys,token,"GET","","GET properties"));
        }
        @Override public void relay(boolean on) throws Exception {issue("switch_1",on);}
        @Override public void timer(long seconds) throws Exception {
            if(seconds<0||seconds>86400)throw new IOException("Invalid countdown");
            issue("countdown_1",seconds);
        }
        private ScheduleBook panel;
        private JSONArray panelRaw;
        private String expectedAfterDelete;
        private String deletingGroup;
        private long panelReadAt;
        private long legacyReadAt;
        private ScheduleBook legacy,beforeTimerWrite;
        private String writtenGroup;
        private TimerEditor.Spec writtenSpec;
        private void armReadback(String group,TimerEditor.Spec possibleReplacement){
            beforeTimerWrite=panel;writtenGroup=group;writtenSpec=possibleReplacement;timerWriteAttempted=true;
        }
        private void checkUnrelated(ScheduleBook readback) throws TimerEditor.Blocked {
            ScheduleBook before=beforeTimerWrite;String group=writtenGroup;TimerEditor.Spec result=writtenSpec;
            beforeTimerWrite=null;writtenGroup=null;writtenSpec=null;
            if(before==null)return;
            String warning="Tuya החזירה שינוי גם בקבוצה שלא נבחרה, או שרשימת התזמונים חלקית. הפעולה נעצרה. בדקו את ההדלקות ואת הכיבויים ב־Smart Life.";
            if(readback.partial||before.panelWritable!=readback.panelWritable)throw new TimerEditor.Blocked(warning);
            for(ScheduleBook.Rule prior:before.rules){
                if(prior.id.equals(group))continue;
                ScheduleBook.Rule now=TimerEditor.find(readback,prior.id);
                if(!TimerEditor.same(prior,now)||!prior.timerId.equals(now.timerId))throw new TimerEditor.Blocked(warning);
            }
            int replacements=0;
            for(ScheduleBook.Rule row:readback.rules){
                if(row.id.equals(group)||TimerEditor.find(before,row.id)!=null)continue;
                if(result==null||!result.matches(row)||++replacements>1)throw new TimerEditor.Blocked(warning);
            }
        }
        @Override public ScheduleBook schedules() throws Exception {
            schedulingGuard();
            JSONObject response=request(timerPath(),keys,token,"GET","","GET Smart Life timing groups");
            ScheduleBook result=ScheduleBook.parsePanel(response);panel=result;panelRaw=response.getJSONArray("result");panelReadAt=System.nanoTime();
            if(expectedAfterDelete!=null){
                String expected=expectedAfterDelete;String id=deletingGroup;expectedAfterDelete=null;deletingGroup=null;
                if(result.partial||!expected.equals(deleteView(panelRaw,id,false)))
                    throw new TimerEditor.Blocked("מחיקת הקבוצה היחידה לא אומתה. בדקו ב־Smart Life שהקבוצה שנבחרה נעלמה, ושכל ההדלקות והכיבויים האחרים נשארו.");
            }
            checkUnrelated(result);
            try{legacy=readLegacy();}catch(Exception e){legacy=null;}
            legacyReadAt=System.nanoTime();
            return result.withLegacy(legacy);
        }
        ScheduleBook readLegacy() throws Exception {
            schedulingGuard();
            return ScheduleBook.parse(request("/v2.0/cloud/timer/device/"+keys.device,keys,token,"GET","","GET legacy device timers"));
        }
        private void guardLegacyOn() throws Exception {
            if(legacyReadAt==0||System.nanoTime()-legacyReadAt>3_000_000_000L){
                try{legacy=readLegacy();}catch(Exception e){legacy=null;}
                legacyReadAt=System.nanoTime();
            }
            ScheduleBook.LegacyCheck check=panel==null?ScheduleBook.LegacyCheck.UNREADABLE:panel.withLegacy(legacy).legacyCheck();
            if(check!=ScheduleBook.LegacyCheck.CLEAR)throw new TimerEditor.Blocked(check.addBlocker()+" לא נשלחה בקשת הדלקה חדשה.");
        }
        private void requirePanel() throws Exception {
            schedulingGuard();
            if(panel==null||panelReadAt==0||System.nanoTime()-panelReadAt>10_000_000_000L)schedules();
            if(panel.partial||!panel.panelWritable)throw new TimerEditor.Blocked("לא התקבלה רשימת Smart Life מלאה ופעילה, ולכן השינוי נעצר.");
        }
        private ScheduleBook.Rule requireGroup(String id) throws Exception {
            if(!TimerEditor.validId(id))throw new IOException("Invalid group ID");
            requirePanel();ScheduleBook.Rule row=TimerEditor.find(panel,id);
            if(row==null||!row.editable||!row.ready())throw new TimerEditor.Blocked("הקבוצה לא נמצאה או מכילה יותר מפקודה אחת. נהלו אותה ב־Smart Life.");
            return row;
        }
        @Override public String create(TimerEditor.Spec spec) throws Exception {
            requirePanel();if(spec.on)guardLegacyOn();
            String body=spec.panelJson(java.time.Instant.now()).toString();armReadback(null,spec);
            JSONObject result=request(timerPath(),keys,token,"POST",body,spec.on?"POST Smart Life ON group":"POST Smart Life OFF group").optJSONObject("result");
            String id=result==null?"":result.optString("group_id", "");
            if(!TimerEditor.validId(id))throw new IOException("Invalid timing group receipt");
            return id;
        }
        @Override public void modify(String id,TimerEditor.Spec spec) throws Exception {
            ScheduleBook.Rule row=requireGroup(id);
            if(row.appPush||!Boolean.valueOf(spec.on).equals(row.on))throw new TimerEditor.Blocked("השינוי הזה זמין רק ב־Smart Life.");
            if(spec.on)guardLegacyOn();
            String body=spec.panelJson(java.time.Instant.now()).toString();armReadback(id,spec);
            requireTimerAck(request(timerPath()+"/groups/"+id,keys,token,"PUT",body,"PUT Smart Life timing group"));
        }
        @Override public void enable(String id,boolean on) throws Exception {
            ScheduleBook.Rule row=requireGroup(id);
            if(on&&Boolean.TRUE.equals(row.on))guardLegacyOn();
            String body=new JSONObject().put("value",on?"1":"0").toString();armReadback(id,null);
            requireTimerAck(request(panelGroupPath(id)+"/status",keys,token,"PUT",body,"PUT Smart Life group status"));
        }
        @Override public void delete(String id) throws Exception {
            ScheduleBook.Rule row=requireGroup(id);
            if(Boolean.FALSE.equals(row.on)){
                Snapshot state=read();long now=System.currentTimeMillis();
                if(!state.hasRelay()||!Boolean.FALSE.equals(state.relay)||!state.hasTimer()||state.timerSeconds!=0||Math.abs(now-state.serviceTime)>120_000L)
                    throw new TimerEditor.Blocked("לא התקבל דיווח עדכני שהמתג כבוי ושאין ספירה פעילה. הכיבוי המתוזמן לא יימחק. בדקו את המתג הפיזי.");
            }
            expectedAfterDelete=deleteView(panelRaw,id,true);deletingGroup=id;
            // The stricter raw comparison also checks unrelated read-only and empty groups.
            timerWriteAttempted=true;
            requireTimerAck(request(panelGroupPath(id),keys,token,"DELETE","","DELETE one Smart Life group"));
        }
        private String deleteView(JSONArray list,String id,boolean before)throws Exception{
            List<String> categories=new ArrayList<>();int matched=0;
            for(int i=0;i<list.length();i++){
                JSONObject category=list.getJSONObject(i),meta=category.getJSONObject("category");
                JSONArray groups=category.getJSONArray("groups");List<String> records=new ArrayList<>();
                for(int j=0;j<groups.length();j++){
                    JSONObject group=groups.getJSONObject(j);
                    if(ScheduleBook.PANEL_CATEGORY.equals(meta.optString("category"))&&id.equals(group.optString("id"))){
                        matched++;
                        if(before){if(group.getJSONArray("timers").length()!=1)throw new IOException("Expected exactly one timing entry");continue;}
                    }
                    records.add(canonical(group));
                }
                // Some empty categories can disappear when their final group is removed.
                if(records.isEmpty()&&ScheduleBook.PANEL_CATEGORY.equals(meta.optString("category")))continue;
                Collections.sort(records);
                categories.add(canonical(meta)+new JSONArray(records).toString());
            }
            if(before&&matched!=1)throw new IOException("Expected exactly one timing group");
            Collections.sort(categories);return new JSONArray(categories).toString();
        }
        private String canonical(Object value)throws Exception{
            if(value instanceof JSONObject){
                JSONObject obj=(JSONObject)value;List<String> keys=new ArrayList<>();obj.keys().forEachRemaining(keys::add);Collections.sort(keys);
                List<String> fields=new ArrayList<>();for(String key:keys)fields.add(JSONObject.quote(key)+":"+canonical(obj.get(key)));
                return "{"+String.join(",",fields)+"}";
            }
            if(value instanceof JSONArray){JSONArray arr=(JSONArray)value;List<String> items=new ArrayList<>();for(int i=0;i<arr.length();i++)items.add(canonical(arr.get(i)));return "["+String.join(",",items)+"]";}
            return value instanceof String?JSONObject.quote((String)value):String.valueOf(value);
        }
        private String timerPath(){return "/v1.0/devices/"+keys.device+"/timers";}
        private String panelGroupPath(String id){return timerPath()+"/categories/"+ScheduleBook.PANEL_CATEGORY+"/groups/"+id;}
        private void requireTimerAck(JSONObject response) throws IOException {
            if(!Boolean.TRUE.equals(response.opt("result")))throw new IOException("Timer change was not acknowledged");
        }
        ScheduleBook.Log operationLog(long start,long end,int type) throws Exception {
            schedulingGuard();
            if(start<=0||end<=start||end-start>ScheduleBook.LOG_WINDOW_MS||end>9999999999999L||(type!=7&&type!=10))throw new IOException("Invalid log query");
            String path="/v2.0/cloud/thing/"+keys.device+"/logs?end_time="+end+"&query_type=1&size=20&start_time="+start+"&type="+type;
            return ScheduleBook.Log.parse(request(path,keys,token,"GET","","GET operation log · "+type),keys.device,type,start,end);
        }
        private void schedulingGuard() throws IOException {
            if(!CONTROL_DEVICE.equals(keys.device))throw new IOException("Scheduling view is restricted to the verified device");
        }
        private void issue(String code,Object value) throws Exception {
            if(!CONTROL_DEVICE.equals(keys.device))throw new IOException("Controls are restricted to the verified device");
            JSONObject set=new JSONObject().put(code,value);
            String body=new JSONObject().put("properties",set.toString()).toString();
            request(props(keys)+"/issue",keys,token,"POST",body,"POST issue · "+code);
        }
    }
    private JSONObject request(String path,Keys keys,String token,String method,String body,String route) throws Exception {
        String now=Long.toString(System.currentTimeMillis());
        String nonce=UUID.randomUUID().toString().replace("-","");
        Map<String,String> headers=new LinkedHashMap<>();
        headers.put("client_id",keys.client);headers.put("sign_method","HMAC-SHA256");headers.put("t",now);headers.put("nonce",nonce);
        headers.put("sign",sign(keys.secret,keys.client,token,now,nonce,path,method,body));
        if(token!=null)headers.put("access_token",token);
        boolean ok=false;
        try {
            JSONObject result=checked(exchange.request(new URL(BASE+path),headers,method,body));ok=true;return result;
        } finally {audit.record(route,ok);}
    }
    static String sign(byte[] secret,String client,String token,String t,String nonce,String path) throws Exception {
        return sign(secret,client,token,t,nonce,path,"GET","");
    }
    static String sign(byte[] secret,String client,String token,String t,String nonce,String path,String method,String body) throws Exception {
        Mac mac=Mac.getInstance("HmacSHA256");mac.init(new SecretKeySpec(secret,"HmacSHA256"));
        String hash=body.isEmpty()?BODY_HASH:hex(MessageDigest.getInstance("SHA-256").digest(body.getBytes(StandardCharsets.UTF_8))).toLowerCase(java.util.Locale.ROOT);
        String content=client+(token==null?"":token)+t+nonce+method+"\n"+hash+"\n\n"+path;
        return hex(mac.doFinal(content.getBytes(StandardCharsets.UTF_8)));
    }
    private static String hex(byte[] value){
        char[] alphabet="0123456789ABCDEF".toCharArray();char[] out=new char[value.length*2];
        for(int i=0;i<value.length;i++){out[2*i]=alphabet[(value[i]&255)>>>4];out[2*i+1]=alphabet[value[i]&15];}
        return new String(out);
    }
    private static JSONObject checked(JSONObject json) throws TuyaError {
        if(!Boolean.TRUE.equals(json.opt("success")))throw new TuyaError(json.optInt("code",0));
        return json;
    }
    static Snapshot parse(JSONObject json)throws IOException{
        JSONObject r=json.optJSONObject("result");JSONArray p=r==null?null:r.optJSONArray("properties");
        if(p==null)throw new IOException("Missing property response");
        Boolean relay=null;long relayTime=0,serviceTime=json.optLong("t",0),timerValue=-1,timerTime=0;String recovery="";
        for(int i=0;i<p.length();i++){
            JSONObject x=p.optJSONObject(i);if(x==null)continue;Object v=x.opt("value");long t=x.optLong("time",0);
            switch(x.optString("code","")){
                case "switch_1":if(v instanceof Boolean){relay=(Boolean)v;relayTime=t;}break;
                case "countdown_1":if(v instanceof Number){long n=((Number)v).longValue();if(n>=0&&n<=86400&&((Number)v).doubleValue()==n){timerValue=n;timerTime=t;}}break;
                case "relay_status":if("off".equals(v)||"on".equals(v)||"memory".equals(v))recovery=(String)v;break;
                default:break;
            }
        }
        long timer=0;
        if(Boolean.TRUE.equals(relay)&&timerValue>0&&timerTime>=relayTime&&relayTime>0&&serviceTime>=timerTime)
            timer=Math.max(0,timerValue*1000-(serviceTime-timerTime));
        return new Snapshot(relay,relayTime,serviceTime,timer,timerTime,timerValue,recovery);
    }
    static boolean allowedDeleteRoute(String file,String method,String body){
        return "DELETE".equals(method)&&body.isEmpty()&&file.matches("/v1\\.0/devices/"+CONTROL_DEVICE+"/timers/categories/"+ScheduleBook.PANEL_CATEGORY+"/groups/[A-Za-z0-9_-]{1,48}");
    }
    private static JSONObject httpsExchange(URL url,Map<String,String> headers,String method,String body) throws Exception {
        if(!"https".equals(url.getProtocol())||!HOST.equals(url.getHost())||url.getPort()!=-1||url.getUserInfo()!=null||url.getRef()!=null)
            throw new IOException("Destination blocked");
        String file=url.getFile();
        boolean read="GET".equals(method)&&body.isEmpty()&&(TOKEN_PATH.equals(file)||file.matches("/v2\\.0/cloud/thing/[A-Za-z0-9]{6,128}/shadow/properties"));
        if(BuildDevice.BOUND&&"GET".equals(method)&&body.isEmpty()){
            read=read||file.equals("/v2.0/cloud/timer/device/"+CONTROL_DEVICE)||file.equals("/v1.0/devices/"+CONTROL_DEVICE+"/timers")||
                file.matches("/v2\\.0/cloud/thing/"+CONTROL_DEVICE+"/logs\\?end_time=[0-9]{1,13}&query_type=1&size=20&start_time=[0-9]{1,13}&type=(7|10)");
        }
        boolean write="POST".equals(method)&&file.equals("/v2.0/cloud/thing/"+CONTROL_DEVICE+"/shadow/properties/issue")&&!body.isEmpty();
        String timers="/v1.0/devices/"+CONTROL_DEVICE+"/timers";
        String group="[A-Za-z0-9_-]{1,48}";
        String categorized=timers+"/categories/"+ScheduleBook.PANEL_CATEGORY+"/groups/"+group;
        write=write||!body.isEmpty()&&body.length()<=2048&&(
            "POST".equals(method)&&file.equals(timers)||
            "PUT".equals(method)&&(file.matches(timers+"/groups/"+group)||file.matches(categorized+"/status")));
        write=write||allowedDeleteRoute(file,method,body);
        if(!read&&(!BuildDevice.BOUND||!write))throw new IOException("Route blocked");
        HttpsURLConnection c=(HttpsURLConnection)url.openConnection(Proxy.NO_PROXY);
        try{
            c.setRequestMethod(method);c.setInstanceFollowRedirects(false);c.setUseCaches(false);
            c.setConnectTimeout(3500);c.setReadTimeout(3500);
            for(Map.Entry<String,String> h:headers.entrySet())c.setRequestProperty(h.getKey(),h.getValue());
            if(write&&!body.isEmpty()){
                byte[] bytes=body.getBytes(StandardCharsets.UTF_8);
                c.setDoOutput(true);c.setFixedLengthStreamingMode(bytes.length);
                c.setRequestProperty("Content-Type","application/json; charset=UTF-8");
                try(java.io.OutputStream out=c.getOutputStream()){out.write(bytes);}
            }
            int status=c.getResponseCode();if(status!=200)throw new IOException("HTTP request failed");
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] b=new byte[4096];int n;
                while((n=in.read(b))!=-1){if(out.size()+n>131072)throw new IOException("Response too large");out.write(b,0,n);}
                return new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8));
            }
        } finally {c.disconnect();}
    }
}
