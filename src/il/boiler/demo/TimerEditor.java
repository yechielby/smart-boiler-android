package il.boiler.demo;

import java.io.IOException;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.json.*;

/** A conservative transaction over independent Tuya timers, never an execution guarantee. */
final class TimerEditor {
    static final String RISK="Tuya שולחת כל פקודה בנפרד. אם ההדלקה תצליח והכיבוי לא יגיע, הדוד עלול להישאר דולק. אין כאן כיבוי גיבוי עצמאי. במקרה תקלה כבו במתג הפיזי; אפשר לנסות גם דרך Smart Life אם המתג מחובר.";
    static final Duration LEAD=Duration.ofMinutes(5);
    static final String LEAD_TEXT="למועד הקרוב נותרו פחות מ־5 דקות. בחרו שעה מאוחרת יותר; Tuya עלולה לדלג על פקודה שנשמרה ברגע האחרון.";
    static class Blocked extends IOException {Blocked(String message){super(message);}}
    static final class PairFailure extends Blocked {
        PairFailure(String stage,Exception cause){super(stage+failureDetail(cause));initCause(cause);}
    }
    private static String failureDetail(Exception cause){
        if(cause instanceof Blocked)return "\n"+cause.getMessage();
        if(cause instanceof TuyaClient.TuyaError)return "\nTuya לא אישרה את הבקשה (קוד "+((TuyaClient.TuyaError)cause).code+").";
        return "";
    }
    static String observedPair(Plan plan,ScheduleBook book){
        if(book==null||book.partial)return "לא התקבלה רשימה מלאה. ייתכן שהדלקה נשמרה. בדקו ב־Smart Life לפני ניסיון נוסף.";
        return "קריאה חוזרת: כיבוי "+observedPart(plan.off,book)+"; הדלקה "+observedPart(plan.on,book)+". בדקו גם ב־Smart Life לפני ניסיון נוסף.";
    }
    private static String observedPart(Spec spec,ScheduleBook book){
        int matches=0;Boolean on=null;
        for(ScheduleBook.Rule row:book.rules)if(spec.matches(row)){matches++;on=row.enabled;}
        return matches==0?"תואם לא נמצא":matches>1?"תואם מופיע יותר מפעם אחת":Boolean.TRUE.equals(on)?"תואם נמצא פעיל":Boolean.FALSE.equals(on)?"תואם נמצא מושבת":"תואם נמצא, מצבו לא ידוע";
    }
    interface Server {
        ScheduleBook schedules() throws Exception;
        String create(Spec spec) throws Exception;
        void modify(String id,Spec spec) throws Exception;
        void enable(String id,boolean on) throws Exception;
        void delete(String id) throws Exception;
    }
    enum Change { SAVE, COMPLETE_PAIR, ENABLE, DISABLE, DELETE }
    static final class Spec {
        final String alias, mask;
        final LocalDate date;
        final LocalTime clock;
        final boolean on;
        Spec(String alias,String mask,LocalDate date,LocalTime clock,boolean on){
            if(alias==null||alias.trim().isEmpty()||alias.length()>75||clock==null||
                (date==null&&(mask==null||!mask.matches("[01]{7}")||"0000000".equals(mask)))||
                (date!=null&&mask!=null)||clock.getSecond()!=0||clock.getNano()!=0)throw new IllegalArgumentException("Invalid timer fields");
            this.alias=alias;this.mask=mask;this.date=date;this.clock=clock;this.on=on;
        }
        ScheduleBook.Rule rule(){return new ScheduleBook.Rule("",alias,mask,ScheduleBook.ISRAEL,clock,date,on,true);}
        JSONObject json(String id)throws JSONException {
            JSONObject body=new JSONObject().put("alias_name",alias).put("timezone_id","Asia/Jerusalem")
                .put("time",ScheduleBook.time(clock)).put("loops",date==null?mask:"0000000")
                .put("functions",new JSONArray().put(new JSONObject().put("code","switch_1").put("value",on)));
            if(date!=null)body.put("date",DateTimeFormatter.BASIC_ISO_DATE.format(date));
            if(id!=null)body.put("timer_id",id);
            return body;
        }
        boolean matches(ScheduleBook.Rule row){return row!=null&&row.ready()&&alias.equals(row.name)&&
            ScheduleBook.ISRAEL.equals(row.zone)&&clock.equals(row.clock)&&Objects.equals(date,row.oneDay)&&
            Objects.equals(mask,row.mask)&&Boolean.valueOf(on).equals(row.on);}
        JSONObject panelJson(Instant now)throws JSONException,IOException{
            ScheduleBook.Rule rule=rule();Instant occurrence=rule.next(now);
            if(occurrence==null)throw new IOException("Invalid planned time");
            ZoneOffset offset=occurrence.atZone(ScheduleBook.ISRAEL).getOffset();
            JSONObject task=new JSONObject().put("time",ScheduleBook.time(clock))
                .put("functions",new JSONArray().put(new JSONObject().put("code","switch").put("value",on)));
            if(date!=null)task.put("date",DateTimeFormatter.BASIC_ISO_DATE.format(date));
            return new JSONObject().put("category",ScheduleBook.PANEL_CATEGORY).put("loops",date==null?mask:"0000000")
                .put("timezone_id","Asia/Jerusalem").put("time_zone",offset.getId()).put("alias_name",alias)
                .put("instruct",new JSONArray().put(task));
        }
        static Spec from(ScheduleBook.Rule r){return new Spec(r.name,r.mask,r.oneDay,r.clock,r.on);}
    }
    static final class Plan {
        final Spec on,off;
        Plan(String prefix,String mask,LocalDate date,LocalTime start,LocalTime end,boolean paired){
            off=new Spec(prefix+"-OFF",mask,date,end,false);
            on=paired?new Spec(prefix+"-ON",mask,date,start,true):null;
        }
    }
    static final class Rows {
        final ScheduleBook.Rule on,off;
        Rows(ScheduleBook.Rule on,ScheduleBook.Rule off){this.on=on;this.off=off;}
    }
    static boolean validId(String id){return id!=null&&id.matches("[A-Za-z0-9_-]{1,48}");}
    static String newPrefix(){return "BY-"+UUID.randomUUID().toString().substring(0,12).replace("-","");}
    static String prefix(ScheduleBook.Rule row){
        return row!=null&&row.name.matches("BY-[0-9a-f]{11}-(ON|OFF)")?row.name.substring(0,14):null;
    }
    static Rows pairFor(ScheduleBook book,ScheduleBook.Rule row){
        String p=prefix(row);if(p==null)return null;
        ScheduleBook.Rule on=null,off=null;
        for(ScheduleBook.Rule x:book.rules){
            if(!p.equals(prefix(x)))continue;
            if(!x.editable||!x.ready()||!validId(x.id)||!ScheduleBook.ISRAEL.equals(x.zone)||x.enabled==null)return null;
            if(x.name.endsWith("-ON")&&Boolean.TRUE.equals(x.on)&&on==null)on=x;
            else if(x.name.endsWith("-OFF")&&Boolean.FALSE.equals(x.on)&&off==null)off=x;
            else return null;
        }
        return on!=null&&off!=null?new Rows(on,off):null;
    }
    static String editBlocker(ScheduleBook book,ScheduleBook.Rule row,Rows pair){
        if(book.partial)return "רשימת התזמונים של Smart Life חלקית. אפשר לרענן את הרשימה.";
        if(!book.panelWritable)return "רשימת התזמונים של Smart Life אינה זמינה לשינוי כאן.";
        if(!row.ready()||!row.editable||row.enabled==null||!validId(row.id))
            return "לא התקבלו מספיק פרטים כדי לערוך את השורה כאן. בדקו אותה ב־Smart Life.";
        if(row.appPush||pair!=null&&(pair.on.appPush||pair.off.appPush)){
            String member=pair==null?"של התזמון":pair.on.appPush&&pair.off.appPush?"של ההדלקה והכיבוי":pair.on.appPush?"של ההדלקה":"של הכיבוי";
            return "לא ניתן לוודא שהעריכה תשמור על ההתראות "+member+". ערכו ב־Smart Life.";
        }
        if(!ScheduleBook.ISRAEL.equals(row.zone))return "התזמון באזור זמן אחר. ערכו ב־Smart Life.";
        if(pair!=null&&Boolean.FALSE.equals(row.on))return "לעריכת הזוג, פתחו את שורת ההדלקה.";
        if(pair==null&&Boolean.TRUE.equals(row.on))return "ההדלקה אינה חלק מזוג מזוהה. ערכו ב־Smart Life.";
        if(pair!=null&&!Boolean.TRUE.equals(pair.off.enabled)||pair==null&&!Boolean.TRUE.equals(row.enabled))
            return "הכיבוי מושבת. ערכו ב־Smart Life כדי לא להפעיל אותו בטעות.";
        if(pair==null&&(prefix(row)==null||!row.name.endsWith("-OFF")))return "ערכו ב־Smart Life כדי לשמור על פרטי השורה.";
        try{protectOff(book,excluded(pair==null?null:pair.on,pair==null?row:pair.off));}
        catch(Blocked e){return e.getMessage();}
        return "";
    }
    static boolean same(ScheduleBook.Rule a,ScheduleBook.Rule b){
        return a!=null&&b!=null&&a.id.equals(b.id)&&a.name.equals(b.name)&&Objects.equals(a.clock,b.clock)&&
            Objects.equals(a.zone,b.zone)&&Objects.equals(a.mask,b.mask)&&Objects.equals(a.oneDay,b.oneDay)&&
            Objects.equals(a.enabled,b.enabled)&&Objects.equals(a.on,b.on)&&a.editable==b.editable&&a.appPush==b.appPush;
    }
    static ScheduleBook.Rule find(ScheduleBook book,String id){
        ScheduleBook.Rule found=null;
        for(ScheduleBook.Rule x:book.rules)if(x.id.equals(id)){if(found!=null)return null;found=x;}
        return found;
    }
    private static boolean absent(ScheduleBook book,String id){
        return !book.partial&&book.rules.stream().noneMatch(row->row.id.equals(id));
    }
    private static ScheduleBook.Rule current(ScheduleBook book,ScheduleBook.Rule expected)throws Blocked {
        ScheduleBook.Rule row=find(book,expected.id);
        if(!same(row,expected)||!row.timerId.equals(expected.timerId))throw new Blocked("התזמון השתנה ב־Tuya. בדקו את הרשימה לפני פעולה נוספת.");
        return row;
    }
    private static void confirmed(ScheduleBook book,String id,Spec spec,boolean enable)throws IOException {
        ScheduleBook.Rule row=find(book,id);
        if(book.partial||!spec.matches(row)||!row.editable||!Boolean.valueOf(enable).equals(row.enabled))throw new IOException("Timer not confirmed");
    }
    private static void confirmedState(ScheduleBook book,ScheduleBook.Rule expected,boolean enable)throws IOException {
        ScheduleBook.Rule row=find(book,expected.id);
        ScheduleBook.Rule changed=new ScheduleBook.Rule(expected.id,expected.name,expected.mask,expected.zone,expected.clock,expected.oneDay,expected.on,enable,expected.editable,expected.appPush,expected.timerId);
        if(book.partial||!same(changed,row))throw new IOException("Timer state not confirmed");
    }
    static List<String> validate(Plan plan,ScheduleBook book,Set<String> skip,Instant now,int minutes){
        LinkedHashSet<String> problems=new LinkedHashSet<>();
        int min=Math.max(4,minutes);
        ScheduleBook.Rule off=plan.off.rule(),on=plan.on==null?null:plan.on.rule();
        checkTime(off,now,problems);
        if(on!=null){
            checkTime(on,now,problems);
            if(!off.clock.isAfter(on.clock))problems.add("הכיבוי חייב להיות אחרי ההדלקה באותו יום.");
            else if(Duration.between(on.clock,off.clock).compareTo(Duration.ofMinutes(min))<0)
                problems.add("נדרשות לפחות "+min+" דקות בין הדלקה לכיבוי.");
            for(java.time.zone.ZoneOffsetTransition t=on.zone.getRules().nextTransition(now);
                t!=null&&t.getInstant().isBefore(now.plus(Duration.ofDays(400)));t=on.zone.getRules().nextTransition(t.getInstant())){
                LocalDate day=t.getDateTimeAfter().toLocalDate();
                if(!on.fires(day))continue;
                Instant a=on.occurrence(day),b=off.occurrence(day);
                if(a==null||b==null||Duration.between(a,b).compareTo(Duration.ofMinutes(min))<0)
                    problems.add("במעבר שעון עלול להיווצר מופע בלי כיבוי תקין או בלי מרווח מספיק. בחרו שעות אחרות.");
            }
        }
        if(!book.panelWritable)problems.add("קטגוריית התזמונים ב־Smart Life אינה פעילה או לא אומתה. אי אפשר לשמור כאן.");
        if(on!=null&&book.legacyMayStart())problems.add(book.legacyCheck().addBlocker());
        if(on!=null&&book.partial)problems.add("הרשימה מ־Tuya חלקית. אי אפשר לבדוק התנגשויות לפני שמירת הדלקה.");
        if(on!=null&&book.legacy!=null)for(ScheduleBook.Rule other:book.legacy.rules){
            if(Boolean.TRUE.equals(other.enabled)&&other.ready()&&conflict(on,off,other,now,min))
                problems.add("התזמון קרוב לכיבוי מרשימת התזמונים הישנה. בדקו את הכיבוי הישן לפני שמירה.");
        }
        if(on!=null)for(ScheduleBook.Rule other:book.rules){
            if(skip.contains(other.id)||Boolean.FALSE.equals(other.enabled))continue;
            if(!other.ready()||other.enabled==null||!ScheduleBook.ISRAEL.equals(other.zone)){
                problems.add("יש תזמון פעיל או לא ברור שלא ניתן להשוות בבטחה. בדקו את רשימת Tuya.");continue;
            }
            Rows existing=Boolean.TRUE.equals(other.on)?pairFor(book,other):null;
            if(conflict(on,off,other,now,min)||existing!=null&&Boolean.TRUE.equals(existing.off.enabled)&&
                windowsOverlap(on,off,existing,now,min))problems.add("התזמון חופף לפקודה קיימת או קרוב ממנה בפחות מ־"+min+" דקות. בחרו חלון אחר.");
        }
        return new ArrayList<>(problems);
    }
    private static void checkTime(ScheduleBook.Rule r,Instant now,Set<String> problems){
        Instant at=r.next(now);
        if(at==null)problems.add("לא נמצא מועד עתידי תקין בשעון ישראל. בדקו את התאריך והשעה.");
        else if(at.isBefore(now.plus(LEAD)))problems.add(LEAD_TEXT);
        LocalDate today=now.atZone(r.zone).toLocalDate();
        for(int i=0;i<8;i++)if(r.fires(today.plusDays(i))&&r.occurrence(today.plusDays(i))==null)
            problems.add("אחת השעות אינה קיימת או מופיעה פעמיים במעבר שעון.");
    }
    /** Compare one full recurring week, or center on the one-off date even if it is months away. */
    private static boolean conflict(ScheduleBook.Rule from,ScheduleBook.Rule until,ScheduleBook.Rule other,Instant now,int min){
        LocalDate first=from.oneDay!=null?from.oneDay:other.oneDay!=null?other.oneDay.minusDays(1):now.atZone(from.zone).toLocalDate().minusDays(1);
        Duration gap=Duration.ofMinutes(min);
        for(int i=0;i<10;i++){
            LocalDate day=first.plusDays(i);Instant a=from.occurrence(day),b=until.occurrence(day);
            if(a==null||b==null||b.isBefore(now))continue;
            for(int delta=-1;delta<=1;delta++){
                Instant x=other.occurrence(day.plusDays(delta));
                if(x!=null&&x.isAfter(a.minus(gap))&&x.isBefore(b.plus(gap)))return true;
            }
        }
        return false;
    }
    private static boolean windowsOverlap(ScheduleBook.Rule from,ScheduleBook.Rule until,Rows other,Instant now,int min){
        LocalDate first=from.oneDay!=null?from.oneDay:other.on.oneDay!=null?other.on.oneDay:now.atZone(from.zone).toLocalDate().minusDays(1);
        Duration gap=Duration.ofMinutes(min);
        for(int i=0;i<10;i++){
            LocalDate day=first.plusDays(i);
            Instant a=from.occurrence(day),b=until.occurrence(day),c=other.on.occurrence(day),d=other.off.occurrence(day);
            if(a!=null&&b!=null&&c!=null&&d!=null&&!b.isBefore(now)&&!d.isBefore(now)&&
                b.plus(gap).isAfter(c)&&d.plus(gap).isAfter(a))return true;
        }
        return false;
    }
    static String offWarning(Plan plan,ScheduleBook book,Set<String> skip,Instant now,int minutes){
        if(plan.on!=null||book==null)return "";
        if(book.partial)return "רשימת Tuya חלקית; לא כל ההתנגשויות נבדקו.";
        ScheduleBook.Rule off=plan.off.rule();
        for(ScheduleBook.Rule other:book.rules){
            if(skip.contains(other.id)||Boolean.FALSE.equals(other.enabled))continue;
            if(!other.ready()||other.enabled==null||!ScheduleBook.ISRAEL.equals(other.zone))return "יש תזמון אחר שלא ניתן להשוות. בדקו את הרשימה לפני שמירה.";
            if(conflict(off,off,other,now,Math.max(4,minutes)))return "הכיבוי קרוב לפקודה קיימת. הפעולות עלולות להתנגש.";
        }
        return "";
    }
    private static void requirePlan(Plan plan,ScheduleBook book,Set<String> exclude,Instant now,int min)throws Blocked {
        List<String> errors=validate(plan,book,exclude,now,min);
        if(!errors.isEmpty())throw new Blocked(String.join("\n",errors));
    }
    private static Set<String> excluded(ScheduleBook.Rule on,ScheduleBook.Rule off){
        Set<String> ids=new HashSet<>();if(on!=null)ids.add(on.id);if(off!=null)ids.add(off.id);return ids;
    }
    private static boolean possibleRun(Rows rows,Instant now){
        boolean matched=Objects.equals(rows.on.mask,rows.off.mask)&&Objects.equals(rows.on.oneDay,rows.off.oneDay)&&rows.off.clock.isAfter(rows.on.clock);
        LocalDate today=now.atZone(ScheduleBook.ISRAEL).toLocalDate();
        for(int i=-1;i<=1;i++){
            LocalDate d=today.plusDays(i);
            Instant start=rows.on.occurrence(d),end=rows.off.occurrence(d);
            if(rows.on.fires(d)&&start==null)return true;
            if(start!=null){
                if(!matched||end==null)end=start.plus(Duration.ofHours(24));
                if(!now.isBefore(start.minus(LEAD))&&now.isBefore(end.plus(Duration.ofMinutes(4))))return true;
            }
        }
        return false;
    }
    /** Protect unknown/external ON schedules when moving, disabling or deleting an OFF. */
    private static void protectOff(ScheduleBook book,Set<String> own)throws Blocked {
        if(book.partial)throw new Blocked("רשימת Tuya חלקית. אי אפשר לשנות כיבוי שעלול להיות נחוץ.");
        if(book.legacyMayStart())throw new Blocked(book.legacyCheck().offBlocker());
        for(ScheduleBook.Rule row:book.rules){
            if(own.contains(row.id)||Boolean.FALSE.equals(row.enabled)||Boolean.FALSE.equals(row.on))continue;
            Rows other=pairFor(book,row);
            // A different app-managed pair with a confirmed matching OFF has its own stop.
            if(other!=null&&Boolean.TRUE.equals(other.off.enabled)&&Objects.equals(other.on.mask,other.off.mask)&&
                Objects.equals(other.on.oneDay,other.off.oneDay)&&other.off.clock.isAfter(other.on.clock))continue;
            throw new Blocked("ייתכן שהכיבוי הזה נחוץ לתזמון הדלקה אחר. תחילה בדקו את ההדלקות ברשימת Tuya.");
        }
    }
    private static boolean ambiguousOff(ScheduleBook book,ScheduleBook.Rule off,Rows pair){
        String p=prefix(off);
        return p!=null&&pair==null&&book.rules.stream().anyMatch(r->p.equals(prefix(r))&&!r.id.equals(off.id));
    }
    private static ScheduleBook.Rule uniqueSpec(ScheduleBook book,Spec spec)throws Blocked{
        ScheduleBook.Rule match=null;
        if(!book.partial)for(ScheduleBook.Rule row:book.rules)if(spec.matches(row)){
            if(match!=null)throw new Blocked("Tuya החזירה שני תזמונים עם אותם פרטים. בדקו את שורות ההדלקה והשאירו כיבוי פעיל.");
            match=row;
        }
        if(match==null||!match.editable||match.enabled==null||!validId(match.id))throw new Blocked("Tuya לא אישרה את השעה החדשה. בדקו ברשימה אם ההדלקה הקודמת עדיין קיימת והשאירו כיבוי פעיל.");
        return match;
    }
    private static void uniqueManagedPair(ScheduleBook book,String onId,String offId,Spec request)throws Blocked {
        String key=request.alias.substring(0,request.alias.length()-3);
        for(ScheduleBook.Rule row:book.rules){
            if(key.equals(prefix(row))&&!row.id.equals(onId)&&!row.id.equals(offId))
                throw new Blocked("נשארה שורה נוספת של אותו זוג ב־Tuya. בדקו אם ההדלקה הישנה עדיין פעילה; אל תמחקו את הכיבוי לפני בדיקה.");
        }
    }
    static boolean canCompletePair(ScheduleBook book,ScheduleBook.Rule row){
        String key=prefix(row);
        if(book==null||book.partial||!book.panelWritable||book.legacyMayStart()||key==null||!row.name.equals(key+"-OFF")||
            !row.ready()||!row.editable||row.appPush||!validId(row.id)||!ScheduleBook.ISRAEL.equals(row.zone)||
            !Boolean.FALSE.equals(row.on)||!Boolean.TRUE.equals(row.enabled))return false;
        return book.rules.stream().noneMatch(other->!other.id.equals(row.id)&&key.equals(prefix(other)));
    }
    private static ScheduleBook createPair(Server server,Plan plan,Clock clock,int min)throws Exception{
        String offId;
        try{offId=server.create(plan.off);}
        catch(Exception e){throw new PairFailure("לא התקבל אישור ליצירת הכיבוי. בקשת הדלקה לא נשלחה.",e);}
        ScheduleBook book;
        try{
            book=server.schedules();ScheduleBook.Rule off=find(book,offId);
            if(off!=null&&plan.off.matches(off)&&Boolean.FALSE.equals(off.enabled)){
                server.enable(offId,true);book=server.schedules();
            }
            confirmed(book,offId,plan.off,true);
        }catch(Exception e){throw new PairFailure("לא נמצא כיבוי פעיל שתואם את היום והשעה שנבחרו. בקשת הדלקה לא נשלחה.",e);}
        return addStart(server,book,offId,plan,clock,min);
    }
    private static ScheduleBook addStart(Server server,ScheduleBook book,String offId,Plan plan,Clock clock,int min)throws Exception{
        Set<String> skip=new HashSet<>();skip.add(offId);
        try{requirePlan(plan,book,skip,clock.instant(),min);}
        catch(Exception e){throw new PairFailure("הכיבוי אומת, אבל בדיקת הבטיחות לפני ההדלקה לא עברה. בקשת הדלקה לא נשלחה.",e);}
        String onId;
        try{onId=server.create(plan.on);}
        catch(Exception e){throw new PairFailure("הכיבוי אומת, אבל יצירת ההדלקה לא אושרה. אל תיצרו תזמון נוסף לפני בדיקת הרשימה.",e);}
        try{
            book=server.schedules();confirmed(book,offId,plan.off,true);uniqueManagedPair(book,onId,offId,plan.on);
            ScheduleBook.Rule on=find(book,onId);
            if(on!=null&&plan.on.matches(on)&&Boolean.FALSE.equals(on.enabled)){
                skip.add(onId);requirePlan(plan,book,skip,clock.instant(),min);
                server.enable(onId,true);book=server.schedules();
            }
            confirmed(book,onId,plan.on,true);confirmed(book,offId,plan.off,true);uniqueManagedPair(book,onId,offId,plan.on);
            return book;
        }catch(Exception e){throw new PairFailure("Tuya קיבלה את בקשת ההדלקה, אבל הזוג הפעיל לא אומת ברשימה. אל תיצרו תזמון נוסף לפני בדיקה.",e);}
    }
    static ScheduleBook apply(Server server,Change change,ScheduleBook.Rule selected,Plan plan,Clock clock,int min)throws Exception {
        ScheduleBook book=server.schedules();
        ScheduleBook.Rule row=selected==null?null:current(book,selected);
        Rows previous=row==null?null:pairFor(book,row);
        if(change==Change.COMPLETE_PAIR){
            if(!canCompletePair(book,row)||plan==null||plan.on==null||!plan.off.matches(row))
                throw new Blocked("לא נמצא כיבוי עצמאי פעיל ותואם, או שכבר קיימת שורת הדלקה. רעננו ובדקו את הרשימה. הכיבוי לא שונה.");
            confirmed(book,row.id,plan.off,true);
            return addStart(server,book,row.id,plan,clock,min);
        }
        if(previous!=null&&Boolean.FALSE.equals(row.on))throw new Blocked("נהלו את שני הזמנים דרך שורת ההדלקה.");
        ScheduleBook.Rule off=previous==null?(row!=null&&Boolean.FALSE.equals(row.on)?row:null):previous.off;
        ScheduleBook.Rule on=previous==null?(row!=null&&Boolean.TRUE.equals(row.on)?row:null):previous.on;
        Set<String> skip=excluded(on,off);
        if(row!=null&&(!row.editable||!validId(row.id)||row.enabled==null||!row.ready()))throw new Blocked("אין מספיק מידע מ־Tuya לשינוי השורה.");
        if(off!=null&&ambiguousOff(book,off,previous))throw new Blocked("זוהתה שורה קשורה שלא ניתן לאמת. בדקו את הזוג ב־Tuya לפני שינוי הכיבוי.");
        if(change==Change.SAVE||change==Change.ENABLE){
            if(change==Change.SAVE&&row!=null){String editBlock=editBlocker(book,row,previous);if(!editBlock.isEmpty())throw new Blocked(editBlock);}
            if(row!=null&&!ScheduleBook.ISRAEL.equals(row.zone))throw new Blocked("האפליקציה מנהלת רק תזמונים בשעון ישראל.");
            if(row!=null&&Boolean.TRUE.equals(row.on)&&previous==null)throw new Blocked("אין זוג הדלקה וכיבוי מזוהה. צרו זוג חדש במקום להפעיל שורה זו.");
            if(change==Change.ENABLE){
                if(row==null)throw new IOException("Missing selected timer");
                if(previous!=null){
                    if(!Objects.equals(on.mask,off.mask)||!Objects.equals(on.oneDay,off.oneDay))throw new Blocked("ימי ההדלקה והכיבוי אינם תואמים. ערכו את הזוג לפני הפעלה.");
                    plan=new Plan(prefix(on),on.mask,on.oneDay,on.clock,off.clock,true);
                }else{
                    plan=new Plan(newPrefix(),off.mask,off.oneDay,null,off.clock,false);
                    requirePlan(plan,book,skip,clock.instant(),min);
                    server.enable(off.id,true);book=server.schedules();confirmedState(book,off,true);return book;
                }
            }
            if(plan==null||(row!=null&&(plan.on!=null)!=(previous!=null)))throw new IOException("Invalid plan");
            requirePlan(plan,book,skip,clock.instant(),min);
            if(change==Change.SAVE&&row==null&&plan.on!=null)return createPair(server,plan,clock,min);
            if(change==Change.SAVE&&off!=null){
                if((off.oneDay!=null)!=(plan.off.date!=null))throw new Blocked("לשינוי בין תזמון שבועי לחד־פעמי, צרו תזמון חדש והשביתו את הישן.");
                protectOff(book,skip);
                if(previous!=null&&possibleRun(previous,clock.instant()))throw new Blocked("ייתכן שהדוד בחלון חימום או סמוך אליו. אל תשנו את הכיבוי עכשיו; המתינו לאחר הכיבוי ובדקו את המתג.");
            }
            boolean offEdited=off!=null&&change==Change.SAVE&&!plan.off.matches(off);
            boolean onEdited=on!=null&&change==Change.SAVE&&!plan.on.matches(on);
            if(change==Change.SAVE&&row!=null&&!onEdited&&!offEdited)return book;
            if(change==Change.SAVE&&on!=null&&Boolean.TRUE.equals(on.enabled)){
                server.enable(on.id,false);book=server.schedules();confirmedState(book,on,false);
            }
            String offId=off==null?server.create(plan.off):off.id;
            Spec wantedOff=plan.off;
            if(offEdited)server.modify(off.id,plan.off);
            book=server.schedules();
            ScheduleBook.Rule offRead=find(book,offId);
            if(offRead!=null&&wantedOff.matches(offRead)&&Boolean.FALSE.equals(offRead.enabled)){
                server.enable(offId,true);book=server.schedules();
            }
            confirmed(book,offId,wantedOff,true);
            if(plan.on==null)return book;
            skip.add(offId);
            requirePlan(plan,book,skip,clock.instant(),min);
            String onId=on==null?server.create(plan.on):on.id;
            boolean activate=change==Change.ENABLE||on==null||Boolean.TRUE.equals(on.enabled);
            if(onEdited){
                // Stop and verify the exact old row before editing. No fresh create as a blind fallback.
                confirmedState(book,on,false);
                server.modify(on.id,plan.on);
            }
            book=server.schedules();
            confirmed(book,offId,wantedOff,true);
            if(onEdited){
                ScheduleBook.Rule replacement=uniqueSpec(book,plan.on);
                onId=replacement.id;
                if(!onId.equals(on.id)&&!absent(book,on.id)){
                    ScheduleBook.Rule previousRead=find(book,on.id);
                    if(!Spec.from(on).matches(previousRead)||previousRead.enabled==null||onId.equals(offId))
                        throw new Blocked("לא ניתן לזהות בוודאות את ההדלקה הישנה. בדקו את שתי השורות ב־Tuya והשאירו כיבוי פעיל.");
                    try{
                        if(Boolean.TRUE.equals(previousRead.enabled)){
                            server.enable(on.id,false);book=server.schedules();confirmedState(book,on,false);
                        }
                        if(!activate&&Boolean.TRUE.equals(replacement.enabled)){
                            server.enable(onId,false);book=server.schedules();confirmed(book,onId,plan.on,false);
                        }
                        confirmed(book,offId,wantedOff,true);
                    }catch(Exception e){throw new Blocked("Tuya החזירה מזהה חדש ולא ניתן היה לאמת שההדלקה הישנה מושבתת. בדקו את שתי ההדלקות והשאירו את הכיבוי.");}
                    throw new Blocked("Tuya החזירה מזהה חדש וההדלקה הישנה עדיין ברשימה. לא בוצעה מחיקה אוטומטית. בדקו את שתי ההדלקות והשאירו את הכיבוי.");
                }
            }
            uniqueManagedPair(book,onId,offId,plan.on);
            ScheduleBook.Rule onRead=find(book,onId);
            if(onRead!=null&&plan.on.matches(onRead)&&Boolean.valueOf(!activate).equals(onRead.enabled)){
                skip.add(onId);requirePlan(plan,book,skip,clock.instant(),min);
                server.enable(onId,activate);book=server.schedules();
            }
            confirmed(book,onId,plan.on,activate);confirmed(book,offId,wantedOff,true);uniqueManagedPair(book,onId,offId,plan.on);
            if(onEdited&&!onId.equals(on.id)&&!absent(book,on.id))
                throw new Blocked("ההדלקה הישנה עדיין מופיעה ב־Tuya. בדקו אותה והשאירו את הכיבוי.");
            return book;
        }
        if(row==null)throw new IOException("Missing selected timer");
        if(change==Change.DISABLE&&on!=null){
            // Stop future starts, but leave the OFF even if a start just ran.
            server.enable(on.id,false);book=server.schedules();confirmedState(book,on,false);return book;
        }
        if(change==Change.DISABLE){
            protectOff(book,skip);
            server.enable(off.id,false);book=server.schedules();confirmedState(book,off,false);return book;
        }
        // A single explicit deletion never uses the related OFF group as a second target.
        if(Boolean.FALSE.equals(row.on))protectOff(book,skip);
        server.delete(row.id);book=server.schedules();
        if(!absent(book,row.id))throw new IOException("Removal not confirmed");
        if(previous!=null)current(book,previous.off);
        return book;
    }
}
