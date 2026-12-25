package il.boiler.demo;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.Proxy;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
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
    final class Session implements BoilerControl.Device {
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
        private ScheduleBook writeProof;
        private long proofStarted;
        private boolean scheduleTransactionStarted;
        private long classicRequested,projectionRequested;
        ScheduleBook schedules() throws Exception {
            schedulingGuard();
            classicRequested=System.currentTimeMillis();
            ScheduleBook classic=ScheduleBook.parsePanel(request(timerPath(),keys,token,"GET","","GET Smart Life timing groups"));
            ScheduleBook projection;
            projectionRequested=System.currentTimeMillis();
            try{projection=readLegacy();}catch(Exception e){projection=null;}
            return classic.withLegacy(projection);
        }
        ScheduleBook reviewSchedules(VerifiedScheduleWriter.History history,java.time.Clock clock)throws Exception{
            ScheduleBook book=schedules();
            boolean fresh=TimerEditor.writeEvidence(book,classicRequested,0,null)&&book.legacyProjection.replyTime>=projectionRequested;
            VerifiedScheduleWriter.rememberRead(history,book,fresh,clock.instant());
            return book;
        }
        ScheduleBook readLegacy() throws Exception {
            schedulingGuard();
            return ScheduleBook.parse(request("/v2.0/cloud/timer/device/"+keys.device,keys,token,"GET","","GET legacy device timers"));
        }
        ScheduleBook updateSchedules(TimerEditor.Change change,ScheduleBook opening,ScheduleBook.Rule selected,
                                     TimerEditor.Plan plan,VerifiedScheduleWriter.History history,java.time.Clock clock,int min)throws Exception{
            schedulingGuard();
            if(scheduleTransactionStarted)throw new TimerEditor.Blocked(TimerEditor.MIRROR_UNVERIFIED);
            scheduleTransactionStarted=true;
            VerifiedScheduleWriter.Access access=new VerifiedScheduleWriter.Access(){
                @Override public ScheduleBook fresh(long after,ScheduleBook previous)throws Exception{
                    writeProof=null;proofStarted=System.nanoTime();
                    long classicStart=System.currentTimeMillis();
                    ScheduleBook classic=ScheduleBook.parsePanel(request(timerPath(),keys,token,"GET","","GET Smart Life timing groups"));
                    long projectionStart=System.currentTimeMillis();
                    ScheduleBook fresh;
                    try{fresh=classic.withLegacy(readLegacy());}
                    catch(Exception e){VerifiedScheduleWriter.rememberRead(history,classic);throw e;}
                    if(!TimerEditor.writeEvidence(fresh,classicStart,after,previous)||fresh.legacyProjection.replyTime<projectionStart){
                        VerifiedScheduleWriter.rememberRead(history,fresh);
                        throw new TimerEditor.Blocked(TimerEditor.MIRROR_UNVERIFIED);
                    }
                    return writeProof=fresh;
                }
                @Override public String create(ScheduleBook proof,TimerEditor.Spec spec,String body)throws Exception{
                    consumeProof(proof,null);
                    JSONObject result=request(timerPath(),keys,token,"POST",body,spec.on?"POST Smart Life ON group":"POST Smart Life OFF group").optJSONObject("result");
                    String id=result==null||!(result.opt("group_id") instanceof String)?"":result.optString("group_id");
                    if(!TimerEditor.validId(id))throw new IOException("Invalid timing group receipt");
                    return id;
                }
                @Override public void modify(ScheduleBook proof,ScheduleBook.Rule row,TimerEditor.Spec spec,String body)throws Exception{
                    consumeProof(proof,row);
                    requireTimerAck(request(timerPath()+"/groups/"+row.id,keys,token,"PUT",body,"PUT Smart Life timing group"));
                }
                @Override public void status(ScheduleBook proof,ScheduleBook.Rule row,String body)throws Exception{
                    consumeProof(proof,row);
                    requireTimerAck(request(panelGroupPath(row.id)+"/status",keys,token,"PUT",body,"PUT Smart Life group status"));
                }
                @Override public void delete(ScheduleBook proof,ScheduleBook.Rule row)throws Exception{
                    consumeProof(proof,row);
                    requireTimerAck(request(panelGroupPath(row.id),keys,token,"DELETE","","DELETE one Smart Life group"));
                }
                @Override public void requireRelayOff()throws Exception{
                    Snapshot state=read();long now=System.currentTimeMillis();
                    if(!state.hasRelay()||!Boolean.FALSE.equals(state.relay)||!state.hasTimer()||state.timerSeconds!=0||Math.abs(now-state.serviceTime)>120_000L)
                        throw new TimerEditor.Blocked("לא התקבל דיווח עדכני שהמתג כבוי ושאין ספירה פעילה. הכיבוי המתוזמן לא יימחק. בדקו את המתג הפיזי.");
                }
            };
            try{return new VerifiedScheduleWriter(access,history,clock,min).apply(change,opening,selected,plan);}
            finally{writeProof=null;}
        }
        private void consumeProof(ScheduleBook proof,ScheduleBook.Rule row)throws Exception{
            schedulingGuard();
            if(proof==null||proof!=writeProof||System.nanoTime()-proofStarted>3_000_000_000L||
                row!=null&&(!TimerEditor.validId(row.id)||!TimerEditor.sameChild(row,TimerEditor.find(proof,row.id))))
                throw new VerifiedScheduleWriter.NotSent();
            writeProof=null;timerWriteAttempted=true;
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
