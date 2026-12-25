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
    final class Session implements BoilerControl.Device, ScheduleService.Api {
        private final Keys keys;
        private final String token;
        Session(Keys keys,String token){this.keys=keys;this.token=token;}
        @Override public Snapshot read() throws Exception {
            return parse(request(props(keys),keys,token,"GET","","GET properties"));
        }
        @Override public void relay(boolean on) throws Exception {issue("switch_1",on);}
        @Override public void timer(long seconds) throws Exception {
            if(seconds<0||seconds>86400)throw new IOException("Invalid countdown");
            issue("countdown_1",seconds);
        }
        @Override public void stayOffAfterOutage() throws Exception {issue("relay_status","off");}
        /** ON and its cutoff in one message, so one can't arrive without the other. */
        @Override public void start(long seconds) throws Exception {
            if(!BoilerControl.validStart(seconds))throw new IOException("Invalid countdown");
            issue("start",new JSONObject().put("switch_1",true).put("countdown_1",seconds));
        }
        @Override public Schedule.Listing list() throws Exception {
            schedulingGuard();
            return Schedule.parse(request(timerPath(),keys,token,"GET","","GET schedules"));
        }
        @Override public String countdownCode() throws Exception {
            schedulingGuard();
            JSONObject result=request("/v1.0/devices/"+keys.device+"/functions",keys,token,"GET","","GET switch functions").optJSONObject("result");
            JSONArray functions=result==null?null:result.optJSONArray("functions");
            if(functions==null)throw new IOException("Invalid function list");
            for(String code:new String[]{"countdown_1","countdown"})
                for(int i=0;i<functions.length();i++){
                    JSONObject f=functions.optJSONObject(i);
                    if(f!=null&&code.equals(f.optString("code")))return code;
                }
            return "";
        }
        @Override public String create(JSONObject body) throws Exception {
            schedulingGuard();
            JSONObject result=request(timerPath(),keys,token,"POST",body.toString(),"POST new schedule").optJSONObject("result");
            String id=result==null?"":result.optString("group_id");
            if(!Schedule.validId(id))throw new IOException("Invalid timing group receipt");
            return id;
        }
        @Override public void update(String id,JSONObject body) throws Exception {
            schedulingGuard();acknowledged(request(timerPath()+"/groups/"+checked(id),keys,token,"PUT",body.toString(),"PUT schedule"));
        }
        @Override public void enable(String id,boolean on) throws Exception {
            schedulingGuard();String body=new JSONObject().put("value",on?"1":"0").toString();
            acknowledged(request(groupPath(id)+"/status",keys,token,"PUT",body,"PUT schedule status"));
        }
        @Override public void delete(String id) throws Exception {
            schedulingGuard();acknowledged(request(groupPath(id),keys,token,"DELETE","","DELETE schedule"));
        }
        private String timerPath(){return "/v1.0/devices/"+keys.device+"/timers";}
        private String groupPath(String id) throws IOException {return timerPath()+"/categories/"+Schedule.CATEGORY+"/groups/"+checked(id);}
        private String checked(String id) throws IOException {
            if(!Schedule.validId(id))throw new IOException("Invalid timing group");
            return id;
        }
        private void acknowledged(JSONObject response) throws IOException {
            if(!Boolean.TRUE.equals(response.opt("result")))throw new IOException("Timer change was not acknowledged");
        }
        OperationLog operationLog(long start,long end,int type) throws Exception {
            schedulingGuard();
            if(start<=0||end<=start||end-start>OperationLog.WINDOW_MS||end>9999999999999L||(type!=OperationLog.REPORTS&&type!=OperationLog.TIMERS))throw new IOException("Invalid log query");
            String path="/v2.0/cloud/thing/"+keys.device+"/logs?end_time="+end+"&query_type=1&size=20&start_time="+start+"&type="+type;
            return OperationLog.parse(request(path,keys,token,"GET","","GET operation log · "+type),keys.device,type,start,end);
        }
        private void schedulingGuard() throws IOException {
            if(!CONTROL_DEVICE.equals(keys.device))throw new IOException("Scheduling view is restricted to the verified device");
        }
        private void issue(String code,Object value) throws Exception {issue(code,new JSONObject().put(code,value));}
        private void issue(String label,JSONObject set) throws Exception {
            if(!CONTROL_DEVICE.equals(keys.device))throw new IOException("Controls are restricted to the verified device");
            String body=new JSONObject().put("properties",set.toString()).toString();
            request(props(keys)+"/issue",keys,token,"POST",body,"POST issue · "+label);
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
                case "relay_status": // Two spellings of the same three settings.
                    if("off".equals(v)||"power_off".equals(v))recovery="off";
                    else if("on".equals(v)||"power_on".equals(v))recovery="on";
                    else if("memory".equals(v)||"last".equals(v))recovery="memory";
                    break;
                default:break;
            }
        }
        long timer=0;
        if(Boolean.TRUE.equals(relay)&&timerValue>0&&timerTime>=relayTime&&relayTime>0&&serviceTime>=timerTime)
            timer=Math.max(0,timerValue*1000-(serviceTime-timerTime));
        return new Snapshot(relay,relayTime,serviceTime,timer,timerTime,timerValue,recovery);
    }
    static boolean allowedDeleteRoute(String file,String method,String body){
        return "DELETE".equals(method)&&body.isEmpty()&&file.matches("/v1\\.0/devices/"+CONTROL_DEVICE+"/timers/categories/"+Schedule.CATEGORY+"/groups/[A-Za-z0-9_-]{1,48}");
    }
    private static JSONObject httpsExchange(URL url,Map<String,String> headers,String method,String body) throws Exception {
        if(!"https".equals(url.getProtocol())||!HOST.equals(url.getHost())||url.getPort()!=-1||url.getUserInfo()!=null||url.getRef()!=null)
            throw new IOException("Destination blocked");
        String file=url.getFile();
        boolean read="GET".equals(method)&&body.isEmpty()&&(TOKEN_PATH.equals(file)||file.matches("/v2\\.0/cloud/thing/[A-Za-z0-9]{6,128}/shadow/properties"));
        if(BuildDevice.BOUND&&"GET".equals(method)&&body.isEmpty()){
            read=read||file.equals("/v1.0/devices/"+CONTROL_DEVICE+"/functions")||file.equals("/v1.0/devices/"+CONTROL_DEVICE+"/timers")||
                file.matches("/v2\\.0/cloud/thing/"+CONTROL_DEVICE+"/logs\\?end_time=[0-9]{1,13}&query_type=1&size=20&start_time=[0-9]{1,13}&type=(7|10)");
        }
        boolean write="POST".equals(method)&&file.equals("/v2.0/cloud/thing/"+CONTROL_DEVICE+"/shadow/properties/issue")&&!body.isEmpty();
        String timers="/v1.0/devices/"+CONTROL_DEVICE+"/timers";
        String group="[A-Za-z0-9_-]{1,48}";
        String categorized=timers+"/categories/"+Schedule.CATEGORY+"/groups/"+group;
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
