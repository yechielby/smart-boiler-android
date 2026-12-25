package il.boiler.demo;

import java.io.IOException;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.*;
import org.json.*;

/** A read-only snapshot of Tuya timers. A candidate OFF is never described as an interlock. */
final class ScheduleBook {
    static final ZoneId ISRAEL=ZoneId.of("Asia/Jerusalem");
    static final long LOG_WINDOW_MS=24*60*60*1000L;
    static final String WORKING_DAYS="ראשון שני שלישי רביעי חמישי שישי שבת";
    private static final DateTimeFormatter TIME=DateTimeFormatter.ofPattern("HH:mm",Locale.US);
    private static final DateTimeFormatter DAY=DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm",Locale.US).withZone(ISRAEL);
    private static final DateTimeFormatter RAW_DATE=DateTimeFormatter.ofPattern("uuuuMMdd",Locale.US).withResolverStyle(ResolverStyle.STRICT);
    static String israel(Instant when){return DAY.format(when);}
    static String time(LocalTime time){return TIME.format(time);}
    static String days(String mask){
        if(mask==null)return "";
        StringBuilder out=new StringBuilder();String[] names=WORKING_DAYS.split(" ");
        for(int i=0;i<7;i++)if(mask.charAt(i)=='1'){if(out.length()>0)out.append(", ");out.append(names[i]);}
        return out.toString();
    }
    private static String safe(String s,int max){
        String clean=s.replaceAll("[\\p{Cc}\\p{Cf}]","").trim();return clean.length()<=max?clean:clean.substring(0,max);
    }
    private static Boolean bool(Object value){
        if(Boolean.TRUE.equals(value)||"true".equals(value))return true;
        if(Boolean.FALSE.equals(value)||"false".equals(value))return false;
        return null;
    }
    static final class Rule {
        final String id,name,mask;
        final ZoneId zone;
        final LocalTime clock;
        final LocalDate oneDay;
        final Boolean on,enabled;
        final boolean editable,appPush; // For writes: existing fail-closed interpretation.
        final Boolean appPushReported; // For display only: true/false only when explicitly reported as a boolean.
        final String timerId;
        Rule(String id,String name,String mask,ZoneId zone,LocalTime clock,LocalDate oneDay,Boolean on,Boolean enabled){
            this(id,name,mask,zone,clock,oneDay,on,enabled,true,false,"");
        }
        Rule(String id,String name,String mask,ZoneId zone,LocalTime clock,LocalDate oneDay,Boolean on,Boolean enabled,boolean editable,boolean appPush,String timerId){
            this(id,name,mask,zone,clock,oneDay,on,enabled,editable,appPush,timerId,null);
        }
        Rule(String id,String name,String mask,ZoneId zone,LocalTime clock,LocalDate oneDay,Boolean on,Boolean enabled,boolean editable,boolean appPush,String timerId,Boolean appPushReported){
            this.id=id;this.name=name;this.mask=mask;this.zone=zone;this.clock=clock;this.oneDay=oneDay;this.on=on;this.enabled=enabled;
            this.editable=editable;this.appPush=appPush;this.timerId=timerId;this.appPushReported=appPushReported;
        }
        boolean ready(){return zone!=null&&clock!=null&&(mask!=null||oneDay!=null)&&on!=null;}
        boolean fires(LocalDate day){return oneDay!=null?oneDay.equals(day):mask!=null&&mask.charAt(day.getDayOfWeek().getValue()%7)=='1';}
        /** A DST gap or duplicate wall time is uncertain until the implementation is observed. */
        Instant occurrence(LocalDate day){
            if(!fires(day)||clock==null||zone==null)return null;
            LocalDateTime value=day.atTime(clock);List<ZoneOffset> offsets=zone.getRules().getValidOffsets(value);
            return offsets.size()==1?value.toInstant(offsets.get(0)):null;
        }
        Instant next(Instant now){
            if(!ready()||Boolean.FALSE.equals(enabled))return null;
            if(oneDay!=null){Instant once=occurrence(oneDay);return once!=null&&once.isAfter(now)?once:null;}
            LocalDate from=now.atZone(zone).toLocalDate();
            for(int i=0;i<9;i++){Instant hit=occurrence(from.plusDays(i));if(hit!=null&&hit.isAfter(now))return hit;}
            return null;
        }
    }
    static final class Occurrence {
        final Rule rule;final Instant at;
        Occurrence(Rule rule,Instant at){this.rule=rule;this.at=at;}
    }
    final List<Rule> rules;
    final boolean partial,panelWritable,legacyChecked;
    final ScheduleBook legacy, legacyProjection;
    final boolean exactProjectionShape, mutationShape;
    final long replyTime,replyReceivedAt;
    final Set<String> observedIds;
    ScheduleBook(List<Rule> rules,boolean partial){this(rules,partial,true,true,null);}
    ScheduleBook(List<Rule> rules,boolean partial,boolean panelWritable,boolean legacyChecked,ScheduleBook legacy){
        this(rules,partial,panelWritable,legacyChecked,legacy,null,false,false,0,0,Collections.emptySet());
    }
    private ScheduleBook(List<Rule> rules,boolean partial,boolean panelWritable,boolean legacyChecked,ScheduleBook legacy,
                         ScheduleBook legacyProjection,boolean exactProjectionShape,boolean mutationShape,long replyTime,long replyReceivedAt,Set<String> observedIds){
        this.rules=Collections.unmodifiableList(rules);this.partial=partial;this.panelWritable=panelWritable;this.legacyChecked=legacyChecked;this.legacy=legacy;
        this.legacyProjection=legacyProjection;this.exactProjectionShape=exactProjectionShape;this.mutationShape=mutationShape;this.replyTime=replyTime;this.replyReceivedAt=replyReceivedAt;this.observedIds=Collections.unmodifiableSet(new HashSet<>(observedIds));
    }
    ScheduleBook withLegacy(ScheduleBook result){
        ScheduleBook visible=result;
        if(result!=null&&!partial&&!result.partial){
            List<Rule> legacyOnly=new ArrayList<>();
            for(Rule old:result.rules){
                // Preserve the normal independent ON guard. Only an exact OFF is filtered here.
                if(!mirroredOff(old,result))legacyOnly.add(old);
            }
            visible=new ScheduleBook(legacyOnly,false);
        }
        Set<String> combined=new HashSet<>(observedIds);
        if(result!=null)combined.addAll(result.observedIds);
        return new ScheduleBook(rules,partial,panelWritable,result!=null,visible,result,exactProjectionShape,mutationShape,replyTime,replyReceivedAt,combined);
    }
    private boolean mirroredOff(Rule old,ScheduleBook result){
        if(!old.id.matches("[0-9]{1,32}")||!old.ready()||!Boolean.FALSE.equals(old.on)||old.enabled==null||
           result.rules.stream().filter(r->r.id.equals(old.id)).count()!=1)return false;
        Rule member=null;
        for(Rule current:rules)if(current.timerId.equals(old.id)){
            if(member!=null)return false;member=current;
        }
        return member!=null&&member.editable&&member.ready()&&Boolean.FALSE.equals(member.on)&&old.enabled.equals(member.enabled)&&
            old.name.equals(member.name)&&old.zone.equals(member.zone)&&old.clock.equals(member.clock)&&
            Objects.equals(old.oneDay,member.oneDay)&&Objects.equals(old.mask,member.mask);
    }
    enum LegacyCheck {
        CLEAR(""),
        UNREADABLE("לא הצלחנו להשלים את בדיקת התזמונים מול Tuya."),
        PARTIAL("Tuya החזירה רק חלק מנתוני התזמונים."),
        ACTIVE_START("Tuya מדווחת על הדלקה פעילה שטרם אומתה."),
        UNCERTAIN_START("Tuya דיווחה על נתון שלא ניתן לשלול שהוא הדלקה.");
        final String reason;
        LegacyCheck(String reason){this.reason=reason;}
        boolean readIssue(){return this==UNREADABLE||this==PARTIAL;}
        String addBlocker(){return reason+" לכן אי אפשר לשמור הדלקה חדשה כרגע."+(readIssue()?" אפשר לרענן את הרשימה ולבדוק שוב.":" פרטים במסך התזמונים.");}
        String offBlocker(){return reason+" לא ניתן לוודא שהכיבוי אינו נחוץ להדלקה אחרת."+(readIssue()?" אפשר לרענן את הרשימה.":" פרטים במסך התזמונים.");}
    }
    LegacyCheck legacyCheck(){
        if(!legacyChecked)return LegacyCheck.UNREADABLE;
        if(legacy==null)return LegacyCheck.CLEAR;
        if(legacy.partial)return LegacyCheck.PARTIAL;
        boolean uncertain=false;
        for(Rule row:legacy.rules){
            if(Boolean.FALSE.equals(row.enabled)||Boolean.FALSE.equals(row.on))continue;
            if(Boolean.TRUE.equals(row.on)&&Boolean.TRUE.equals(row.enabled))return LegacyCheck.ACTIVE_START;
            uncertain=true;
        }
        return uncertain?LegacyCheck.UNCERTAIN_START:LegacyCheck.CLEAR;
    }
    boolean legacyMayStart(){return legacyCheck()!=LegacyCheck.CLEAR;}

    static final String PANEL_CATEGORY="scheduleCategory";
    static ScheduleBook parsePanel(JSONObject response)throws IOException{
        JSONArray categories=response.optJSONArray("result");if(categories==null)throw new IOException("Invalid panel timer list");
        List<Rule> found=new ArrayList<>();Set<String> ids=new HashSet<>(), observed=new HashSet<>();boolean partial=categories.length()>50,panelWritable=true;
        int panelCount=0,rawCount=0;
        outer:for(int i=0;i<Math.min(categories.length(),50);i++){
            JSONObject category=categories.optJSONObject(i);
            JSONObject meta=category==null?null:category.optJSONObject("category");
            JSONArray groups=category==null?null:category.optJSONArray("groups");
            if(meta==null||groups==null){partial=true;continue;}
            String name=meta.optString("category","");int catStatus=state(meta);
            boolean panel=PANEL_CATEGORY.equals(name);
            if(panel&&++panelCount>1)partial=true;
            if(panel&&catStatus!=1)panelWritable=false;
            for(int j=0;j<groups.length();j++){
                JSONObject group=groups.optJSONObject(j);JSONArray timers=group==null?null:group.optJSONArray("timers");
                if(timers==null){partial=true;continue;}
                String groupId=group.optString("id","");
                if(panel&&(!TimerEditor.validId(groupId)||!ids.add(groupId)))partial=true;
                boolean singleton=panel&&timers.length()==1&&TimerEditor.validId(groupId)&&catStatus==1;
                for(int k=0;k<timers.length();k++){
                    if(++rawCount>100){partial=true;break outer;}
                    JSONObject row=timers.optJSONObject(k);if(row==null){partial=true;continue;}
                    String child=row.optString("timer_id","");boolean childOk=child.matches("[0-9]{1,32}");
                    if(childOk){
                        observed.add("I\t"+child);
                        if(panel&&TimerEditor.validId(groupId))observed.add("G\t"+groupId+"\t"+child);
                    }
                    int status=state(row);if(status==2)continue;
                    Boolean active=status==0||catStatus==0||catStatus==2?Boolean.FALSE:status==1&&catStatus==1?Boolean.TRUE:null;
                    boolean writable=singleton&&childOk&&active!=null;
                    String id=writable?groupId:"/"+name+"/"+groupId+"/"+(childOk?child:Integer.toString(k));
                    Rule r=readRule(row,id,"switch",active,writable,childOk?child:"");
                    if(writable&&!r.ready())r=new Rule(id,r.name,r.mask,r.zone,r.clock,r.oneDay,r.on,r.enabled,false,r.appPush,r.timerId,r.appPushReported);
                    found.add(r);
                }
            }
        }
        return new ScheduleBook(found,partial,panelWritable,true,null,null,strictPanelShape(categories),wholeResponse(response)&&strictMutationPanel(categories),replyTime(response),System.currentTimeMillis(),observed);
    }
    private static int state(JSONObject o){String x=o.optString("status","");return x.matches("[012]")?Integer.parseInt(x):-1;}
    private static Rule readRule(JSONObject row,String id,String code,Boolean enabled,boolean writable,String child){
        String mask=row.optString("loops","");if(!mask.matches("[01]{7}")||"0000000".equals(mask))mask=null;
        LocalDate once=null;String date=row.optString("date","");
        if(!date.isEmpty()&&!"00000000".equals(date)){
            try{once=LocalDate.parse(date,RAW_DATE);if(mask!=null){mask=null;once=null;}}catch(DateTimeException e){mask=null;}
        }
        ZoneId zone=null;try{String value=row.optString("timezone_id","");if(value.length()<60&&!value.isEmpty())zone=ZoneId.of(value);}catch(DateTimeException ignored){}
        LocalTime clock=null;String raw=row.optString("time","");
        if(raw.matches("(?:[01][0-9]|2[0-3]):[0-5][0-9]"))clock=LocalTime.parse(raw);
        Boolean on=null;JSONArray f=row.optJSONArray("functions");
        if(f!=null&&f.length()==1){JSONObject fn=f.optJSONObject(0);if(fn!=null&&code.equals(fn.optString("code")))on=bool(fn.opt("value"));}
        Object rawPush=row.opt("is_app_push");
        boolean appPush=!Boolean.FALSE.equals(bool(rawPush)); // Preserve the existing write-side interpretation.
        return new Rule(id,safe(row.optString("alias_name",""),75),mask,zone,clock,once,on,enabled,writable,appPush,child,
            rawPush instanceof Boolean?(Boolean)rawPush:null);
    }
    static ScheduleBook parse(JSONObject response)throws IOException{
        JSONArray rows=response.optJSONArray("result");if(rows==null)throw new IOException("Invalid timer list");
        List<Rule> found=new ArrayList<>();Set<String> observed=new HashSet<>();boolean partial=rows.length()>100;
        for(int i=0;i<Math.min(rows.length(),100);i++){
            JSONObject row=rows.optJSONObject(i);if(row==null){partial=true;continue;}
            String mask=row.optString("loops","");if(!mask.matches("[01]{7}")||"0000000".equals(mask))mask=null;
            LocalDate oneDay=null;String date=row.optString("date","");
            if(!date.isEmpty()&&!"00000000".equals(date)){
                try{oneDay=LocalDate.parse(date,RAW_DATE);if(mask!=null){partial=true;mask=null;oneDay=null;}}catch(DateTimeException e){partial=true;mask=null;}
            }
            ZoneId zone=null;try{String value=row.optString("timezone_id","");if(value.length()<60&&!value.isEmpty())zone=ZoneId.of(value);}catch(DateTimeException ignored){}
            LocalTime at=null;String raw=row.optString("time","");
            if(raw.matches("(?:[01][0-9]|2[0-3]):[0-5][0-9]"))at=LocalTime.parse(raw);
            Boolean on=null;JSONArray functions=row.optJSONArray("functions");
            if(functions!=null&&functions.length()==1){
                JSONObject f=functions.optJSONObject(0);
                if(f!=null&&"switch_1".equals(f.optString("code")))on=bool(f.opt("value"));
            }
            // The official sample omits enable; never guess it is true.
            Boolean enabled=bool(row.opt("enable"));
            String rawId=row.optString("timer_id",row.optString("time_id",""));
            if(rawId.matches("[0-9]{1,32}"))observed.add("I\t"+rawId);
            found.add(new Rule(safe(rawId,64),safe(row.optString("alias_name",""),75),mask,zone,at,oneDay,on,enabled));
        }
        boolean strict=rows.length()==2&&strictProjectionRow(rows.optJSONObject(0),true)&&strictProjectionRow(rows.optJSONObject(1),true);
        return new ScheduleBook(found,partial,true,true,null,null,strict,wholeResponse(response)&&strictMutationProjection(rows),replyTime(response),System.currentTimeMillis(),observed);
    }
    // Mirror edits accept only the exact API shapes observed for this bound device.
    private static boolean strictPanelShape(JSONArray categories){
        if(categories.length()!=1)return false;
        JSONObject entry=categories.optJSONObject(0),cat=entry==null?null:entry.optJSONObject("category");
        JSONArray groups=entry==null?null:entry.optJSONArray("groups");
        if(cat==null||!PANEL_CATEGORY.equals(cat.opt("category"))||!(cat.opt("status") instanceof Number)||state(cat)!=1||groups==null||groups.length()!=2)return false;
        for(int i=0;i<2;i++){
            JSONObject group=groups.optJSONObject(i);JSONArray timers=group==null?null:group.optJSONArray("timers");
            if(timers==null||timers.length()!=1||!strictProjectionRow(timers.optJSONObject(0),false))return false;
        }
        return true;
    }
    private static boolean strictProjectionRow(JSONObject item,boolean v2){
        if(item==null||!"00000000".equals(item.opt("date"))||!"Asia/Jerusalem".equals(item.opt("timezone_id"))||
            !(item.opt("time") instanceof String)||!(item.opt("alias_name") instanceof String)||!(item.opt("loops") instanceof String)||
            !item.optString("alias_name").matches("BY-[0-9a-f]{11}-(ON|OFF)"))return false;
        Object id=item.opt("timer_id");
        if(id==null||!(v2?id instanceof String:id instanceof Number)||!id.toString().matches("[0-9]{1,32}"))return false;
        if(v2){if(!PANEL_CATEGORY.equals(item.opt("category"))||!(item.opt("enable") instanceof Boolean))return false;}
        else if(!(item.opt("status") instanceof Number)||(state(item)!=0&&state(item)!=1)||!Boolean.FALSE.equals(item.opt("is_app_push")))return false;
        JSONArray funcs=item.optJSONArray("functions");JSONObject fn=funcs!=null&&funcs.length()==1?funcs.optJSONObject(0):null;
        return fn!=null&&(v2?"switch_1":"switch").equals(fn.opt("code"))&&fn.opt("value") instanceof Boolean;
    }
    // Mutation evidence is separate from the legacy display/dedupe rules above. Inspect RAW rows,
    // including tombstones and duplicates before parsing can hide or normalize them.
    private static boolean wholeResponse(JSONObject response){
        for(String key:new String[]{"has_more","hasMore","has_next","hasNext"})
            if(response.has(key)&&!Boolean.FALSE.equals(response.opt(key)))return false;
        for(String key:new String[]{"next_row_key","next_cursor","nextCursor","cursor"})
            if(!response.isNull(key)&&!"".equals(response.opt(key)))return false;
        return true;
    }
    private static boolean strictMutationPanel(JSONArray categories){
        if(categories.length()==0)return true;
        if(categories.length()!=1)return false;
        JSONObject entry=categories.optJSONObject(0),cat=entry==null?null:entry.optJSONObject("category");
        JSONArray groups=entry==null?null:entry.optJSONArray("groups");
        if(cat==null||!PANEL_CATEGORY.equals(cat.opt("category"))||!(cat.opt("status") instanceof Number)||state(cat)!=1||groups==null||groups.length()>100)return false;
        Set<String> groupIds=new HashSet<>(), timerIds=new HashSet<>(), aliases=new HashSet<>();
        for(int i=0;i<groups.length();i++){
            JSONObject group=groups.optJSONObject(i);
            JSONArray timers=group==null?null:group.optJSONArray("timers");
            if(timers==null||timers.length()!=1||!(group.opt("id") instanceof String)||
                !TimerEditor.validId(group.optString("id"))||!groupIds.add(group.optString("id")))return false;
            JSONObject row=timers.optJSONObject(0);
            if(!strictMutationRow(row,false)||!timerIds.add(row.optString("timer_id"))||!aliases.add(row.optString("alias_name")))return false;
        }
        return true;
    }
    private static boolean strictMutationProjection(JSONArray rows){
        if(rows.length()>100)return false;
        Set<String> ids=new HashSet<>(), aliases=new HashSet<>();
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.optJSONObject(i);
            if(!strictMutationRow(row,true)||!ids.add(row.optString("timer_id"))||!aliases.add(row.optString("alias_name")))return false;
        }
        return true;
    }
    private static boolean strictMutationRow(JSONObject row,boolean v2){
        if(row==null||!"Asia/Jerusalem".equals(row.opt("timezone_id"))||!(row.opt("alias_name") instanceof String)||
            !(row.opt("time") instanceof String)||!(row.opt("loops") instanceof String))return false;
        String alias=row.optString("alias_name"), mask=row.optString("loops"), time=row.optString("time");
        if(alias.isEmpty()||!safe(alias,75).equals(alias)||!time.matches("(?:[01][0-9]|2[0-3]):[0-5][0-9]")||!mask.matches("[01]{7}"))return false;
        Object date=row.opt("date");
        if("0000000".equals(mask)){
            if(!(date instanceof String))return false;
            try{LocalDate.parse((String)date,RAW_DATE);}catch(DateTimeException e){return false;}
        }else if(!"00000000".equals(date))return false;
        Object id=row.opt("timer_id");
        if(!(v2?id instanceof String:id instanceof Number)||!id.toString().matches("[0-9]{1,32}"))return false;
        if(v2){
            if(!PANEL_CATEGORY.equals(row.opt("category"))||!(row.opt("enable") instanceof Boolean))return false;
            if(row.has("status")&&state(row)!=(Boolean.TRUE.equals(row.opt("enable"))?1:0))return false;
        }else if(!(row.opt("status") instanceof Number)||(state(row)!=0&&state(row)!=1)||!Boolean.FALSE.equals(row.opt("is_app_push"))||
            row.has("category")&&!PANEL_CATEGORY.equals(row.opt("category")))return false;
        JSONArray functions=row.optJSONArray("functions");JSONObject f=functions!=null&&functions.length()==1?functions.optJSONObject(0):null;
        return f!=null&&(v2?"switch_1":"switch").equals(f.opt("code"))&&f.opt("value") instanceof Boolean&&
            (!alias.matches("BY-[0-9a-f]{11}-(ON|OFF)")||alias.endsWith("-ON")==Boolean.TRUE.equals(f.opt("value")));
    }
    private static long replyTime(JSONObject response){return response.opt("t") instanceof Number?response.optLong("t",0):0;}
    List<Occurrence> upcoming(Instant now){
        ArrayList<Occurrence> hits=new ArrayList<>();Instant end=now.plus(Duration.ofDays(8));
        for(Rule rule:rules)if(rule.ready()&&Boolean.TRUE.equals(rule.enabled)){
            LocalDate first=now.atZone(rule.zone).toLocalDate();
            for(int i=0;i<10;i++){
                Instant hit=rule.occurrence(first.plusDays(i));
                if(hit!=null&&hit.isAfter(now)&&!hit.isAfter(end))hits.add(new Occurrence(rule,hit));
            }
        }
        hits.sort(Comparator.comparing(a->a.at));return hits;
    }
    Instant candidateOff(Instant after){
        Instant earliest=null;
        for(Rule rule:rules)if(rule.ready()&&Boolean.TRUE.equals(rule.enabled)&&Boolean.FALSE.equals(rule.on)){
            Instant next=rule.next(after);
            if(next!=null&&Duration.between(after,next).compareTo(Duration.ofHours(24))<0&&(earliest==null||next.isBefore(earliest)))earliest=next;
        }
        return earliest;
    }
    /** Identify two independent starts whose first listed OFF is the same. This is not an execution claim. */
    List<Instant> sharedOffStarts(Instant now){
        List<Occurrence> upcoming=upcoming(now.minus(Duration.ofHours(24)));
        List<Occurrence> starts=new ArrayList<>();
        for(int i=0;i<upcoming.size();){
            Instant at=upcoming.get(i).at;int j=i;boolean hasOff=false;
            while(j<upcoming.size()&&at.equals(upcoming.get(j).at)){if(Boolean.FALSE.equals(upcoming.get(j).rule.on))hasOff=true;j++;}
            if(hasOff){
                final Instant cutoff=at.minus(Duration.ofHours(24));starts.removeIf(o->!o.at.isAfter(cutoff));
                if(!at.isBefore(now)&&starts.stream().map(o->o.rule.id).distinct().count()>1){
                    List<Instant> answer=new ArrayList<>();answer.add(starts.get(0).at);answer.add(starts.get(1).at);answer.add(at);return answer;
                }
                starts.clear();
            }
            for(;i<j;i++)if(Boolean.TRUE.equals(upcoming.get(i).rule.on))starts.add(upcoming.get(i));
        }
        return Collections.emptyList();
    }
    List<String> warnings(Instant now,int minMinutes){
        LinkedHashSet<String> warnings=new LinkedHashSet<>();
        if(partial)warnings.add("חלק מרשימת Tuya לא ניתן לפענוח; אין בדיקת תזמון מלאה.");
        for(Rule rule:rules){
            if(!rule.ready()||rule.enabled==null)warnings.add("לפקודה אחת לפחות חסר מידע על שעה, פעולה או מצב הפעלה. אי אפשר לבדוק את כל ההתנגשויות.");
            if(!rule.ready()||Boolean.FALSE.equals(rule.enabled))continue;
            if(!ISRAEL.equals(rule.zone))warnings.add("לפחות פקודה אחת נשמרה באזור זמן שאינו ישראל. התצוגה מומרת לשעון ישראל.");
            LocalDate first=now.atZone(rule.zone).toLocalDate();
            for(int i=0;i<9;i++)if(rule.fires(first.plusDays(i))&&rule.occurrence(first.plusDays(i))==null){
                warnings.add("יש שעה מקומית לא קיימת או כפולה במעבר שעון. ביצוע בזמן הזה לא אומת.");break;
            }
        }
        List<Occurrence> hits=upcoming(now);
        long min=Math.max(1,Math.min(15,minMinutes))*60L;
        for(int i=0;i<hits.size();i++){
            Occurrence cur=hits.get(i),prev=i>0?hits.get(i-1):null,next=i+1<hits.size()?hits.get(i+1):null;
            if(prev!=null&&Duration.between(prev.at,cur.at).getSeconds()<min)
                warnings.add("פקודות קרובות: פחות מ־"+minMinutes+" דקות ביניהן. לא אומת שהמתג אוכף את זמן ההמתנה גם בתזמון.");
            if(prev!=null&&prev.at.equals(cur.at))warnings.add("יש כמה פקודות באותה שעה. סדר הביצוע לא ידוע.");
            if(Boolean.TRUE.equals(cur.rule.on)){
                if(next!=null&&Boolean.TRUE.equals(next.rule.on))warnings.add("יש הדלקה נוספת לפני הכיבוי הבא. ייתכן שהתזמונים חופפים.");
                // Eight days cover weekly schedules, except future ON near the end of the preview.
                if(cur.at.isBefore(now.plus(Duration.ofDays(7)))){
                    boolean off=false;
                    for(int j=i+1;j<hits.size();j++){
                        Occurrence later=hits.get(j);
                        if(Duration.between(cur.at,later.at).compareTo(Duration.ofHours(24))>=0)break;
                        if(later.at.isAfter(cur.at)&&Boolean.FALSE.equals(later.rule.on)){off=true;break;}
                    }
                    if(!off)warnings.add("נמצאה הדלקה בלי כיבוי פעיל מזוהה ב־24 השעות שאחריה.");
                }
            }
        }
        return new ArrayList<>(warnings);
    }
    static final class Entry {
        final Instant at;
        final int kind;
        final Boolean on;
        Entry(Instant at,int kind,Boolean on){this.at=at;this.kind=kind;this.on=on;}
    }
    static final class Log {
        final List<Entry> entries;
        final boolean truncated;
        Log(List<Entry> entries,boolean truncated){this.entries=entries;this.truncated=truncated;}
        static Log parse(JSONObject envelope,String device,int type,long from,long until)throws IOException{
            JSONObject result=envelope.optJSONObject("result");
            JSONArray rows=result==null?null:result.optJSONArray("logs");
            if(rows==null||!device.equals(result.optString("device_id")))throw new IOException("Invalid operation log");
            List<Entry> events=new ArrayList<>();boolean truncated=rows.length()>20||!Boolean.FALSE.equals(bool(result.opt("has_next")));
            for(int i=0;i<Math.min(20,rows.length());i++){
                JSONObject row=rows.optJSONObject(i);if(row==null||row.optInt("event_id",0)!=type)continue;
                long at=row.optLong("event_time",0);if(at<from||at>until)continue;
                if(type==10){events.add(new Entry(Instant.ofEpochMilli(at),10,null));continue;}
                String code=row.optString("code","");
                if(!"switch".equals(code)&&!"switch_1".equals(code))continue;
                if(!"1".equals(row.optString("event_from"))||!"1".equals(row.optString("status")))continue;
                Boolean state=bool(row.opt("value"));
                if(state!=null)events.add(new Entry(Instant.ofEpochMilli(at),7,state));
            }
            events.sort(Comparator.comparing((Entry e)->e.at).reversed());return new Log(events,truncated);
        }
    }
}
