package il.boiler.demo;

import java.io.IOException;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.json.*;

/** A conservative transaction over independent Tuya timers, never an execution guarantee. */
final class TimerEditor {
    static final String RISK="השרת שולח הדלקה וכיבוי בנפרד. אם הכיבוי לא יגיע, הדוד עלול להישאר דולק. אין כיבוי גיבוי עצמאי. במקרה של ספק כבו במתג הפיזי.";
    static final Duration LEAD=Duration.ofMinutes(5);
    static final String LEAD_TEXT="למועד הקרוב נותרו פחות מ־5 דקות. בחרו שעה מאוחרת יותר; Tuya עלולה לדלג על פקודה שנשמרה ברגע האחרון.";
    static class Blocked extends IOException {Blocked(String message){super(message);}}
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
    static final String MIRROR_UNVERIFIED="נתוני התזמונים לא ברורים או ששתי הרשימות אינן תואמות. רעננו ובדקו את רשימת התזמונים לפני ניסיון נוסף.";
    static final String FAILURE="ייתכן שההדלקה פעילה או מושבתת, ושהכיבוי נשאר בשעה הישנה, עבר לשעה החדשה או לא אומת. בדקו את שתי השורות ואת מצבן לפני ניסיון נוסף. אם יש ספק שהדוד דולק, השתמשו בכיבוי חירום באפליקציה או כבו במתג הפיזי.";
    static String mutationFailure(Exception e,boolean attempted){
        String reason=e instanceof Blocked?e.getMessage():e instanceof TuyaClient.TuyaError?
            "Tuya לא אישרה את הבקשה (קוד "+((TuyaClient.TuyaError)e).code+").":attempted?"לא התקבל אישור מלא מהשרת. לא נשלחה פקודת תזמון נוספת.":MIRROR_UNVERIFIED;
        return reason+"\n\n"+(attempted?FAILURE:"לא נשלחה בקשה לשנות תזמון.");
    }
    static String editBlocker(ScheduleBook book,ScheduleBook.Rule row,Rows pair){
        if(!exactWriteView(book))return MIRROR_UNVERIFIED;
        if(row==null||!sameChild(row,find(book,row.id))||row.appPush)return MIRROR_UNVERIFIED;
        if(pair!=null&&Boolean.FALSE.equals(row.on))return "לעריכת הזוג, פתחו את שורת ההדלקה.";
        if(Boolean.TRUE.equals(row.on)&&!editablePair(pair))return "לא נמצא כיבוי פעיל אחרי ההדלקה. בדקו את רשימת התזמונים.";
        if(Boolean.FALSE.equals(row.on)&&(!Boolean.TRUE.equals(row.enabled)||prefix(row)==null||!row.name.endsWith("-OFF")))return "לא ניתן לערוך את הכיבוי הזה כאן. בדקו את רשימת התזמונים.";
        return "";
    }
    static boolean sameChild(ScheduleBook.Rule a,ScheduleBook.Rule b){return same(a,b)&&a.timerId.equals(b.timerId);}
    private static boolean matchedProjection(ScheduleBook.Rule classic,ScheduleBook.Rule v2){
        return v2!=null&&v2.ready()&&classic.timerId.equals(v2.id)&&classic.name.equals(v2.name)&&classic.enabled.equals(v2.enabled)&&
            classic.on.equals(v2.on)&&classic.clock.equals(v2.clock)&&classic.zone.equals(v2.zone)&&
            Objects.equals(classic.mask,v2.mask)&&Objects.equals(classic.oneDay,v2.oneDay);
    }
    private static Rows mirroredPair(ScheduleBook book,ScheduleBook.Rule row){
        ScheduleBook other=book==null?null:book.legacyProjection;
        if(row==null||other==null||book.partial||other.partial||!book.panelWritable||!book.exactProjectionShape||!other.exactProjectionShape||
            book.rules.size()!=2||other.rules.size()!=2||!Boolean.TRUE.equals(row.on))return null;
        Rows pair=pairFor(book,row);
        if(pair==null||!sameChild(pair.on,row)||pair.on.appPush||pair.off.appPush||!Boolean.TRUE.equals(pair.off.enabled)||
            pair.on.mask==null||pair.off.mask==null||pair.on.oneDay!=null||pair.off.oneDay!=null||
            pair.on.timerId.equals(pair.off.timerId))return null;
        return matchedProjection(pair.on,find(other,pair.on.timerId))&&matchedProjection(pair.off,find(other,pair.off.timerId))?pair:null;
    }
    static Rows mirrorEditCandidate(ScheduleBook book,ScheduleBook.Rule row){
        Rows pair=book==null?null:pairFor(book,row);
        return row!=null&&Boolean.TRUE.equals(row.on)&&editablePair(pair)&&editBlocker(book,row,pair).isEmpty()?pair:null;
    }
    static boolean exactMirrorShown(ScheduleBook book){
        return comparableAtReceipt(book)&&book.rules.stream().anyMatch(row->mirroredPair(book,row)!=null);
    }
    static boolean exactWriteView(ScheduleBook book){
        if(book==null||book.partial||!book.panelWritable||!book.mutationShape||book.legacyProjection==null)return false;
        ScheduleBook other=book.legacyProjection;
        if(other.partial||!other.mutationShape||book.rules.size()!=other.rules.size())return false;
        for(ScheduleBook.Rule row:book.rules){
            if(!row.editable||!row.ready()||row.appPush||row.enabled==null||!
                matchedProjection(row,find(other,row.timerId)))return false;
        }
        return true;
    }
    static ScheduleBook validationView(ScheduleBook book){
        // Once both raw feeds are matched row-for-row, compare each timer only once.
        return new ScheduleBook(book.rules,book.partial,book.panelWritable,true,null);
    }
    static List<String> validateMirrorDraft(Plan plan,ScheduleBook book,ScheduleBook.Rule on,ScheduleBook.Rule off,Instant now,int min){
        Rows pair=mirrorEditCandidate(book,on);
        if(pair==null||!sameChild(pair.off,off))return Collections.singletonList(MIRROR_UNVERIFIED);
        return validate(plan,validationView(book),excluded(pair.on,pair.off),now,min);
    }
    private static boolean freshReply(long time,long received){return time>0&&time>=received-20_000L&&time<=received+3_000L;}
    private static boolean comparableAtReceipt(ScheduleBook book){
        if(book==null||book.legacyProjection==null)return false;
        ScheduleBook other=book.legacyProjection;
        return freshReply(book.replyTime,book.replyReceivedAt)&&freshReply(other.replyTime,other.replyReceivedAt)&&
            Math.abs(book.replyTime-other.replyTime)<=8_000L;
    }
    static boolean writeEvidence(ScheduleBook book,long notBefore,long after,ScheduleBook previous){
        if(!exactWriteView(book)||!comparableAtReceipt(book))return false;
        long now=System.currentTimeMillis(),a=book.replyTime,b=book.legacyProjection.replyTime;
        return freshReply(a,now)&&freshReply(b,now)&&a>=notBefore&&b>=notBefore&&a>after&&b>after&&
            (previous==null||a>previous.replyTime&&b>previous.legacyProjection.replyTime);
    }
    static Plan planFor(Rows pair){return new Plan(prefix(pair.on),pair.on.mask,pair.on.oneDay,pair.on.clock,pair.off.clock,true);}
    static boolean editablePair(Rows pair){
        // A paused, exactly identified pair can be repaired without activating it, even
        // when a prior edit left the two schedules on different days or in the wrong order.
        return pair!=null&&Boolean.TRUE.equals(pair.off.enabled)&&(ordered(pair)||
            Boolean.FALSE.equals(pair.on.enabled)&&(pair.on.oneDay==null)==(pair.off.oneDay==null));
    }
    static boolean ordered(Rows pair){
        return pair!=null&&Boolean.TRUE.equals(pair.off.enabled)&&Objects.equals(pair.on.mask,pair.off.mask)&&
            Objects.equals(pair.on.oneDay,pair.off.oneDay)&&pair.off.clock.isAfter(pair.on.clock);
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
        if(on!=null){
            Set<String> paired=new HashSet<>();
            for(Rows existing:otherPairs(book,skip)){
                paired.add(existing.on.id);paired.add(existing.off.id);
                String issue=windowIssue(on,off,existing,now,min,false);
                if(!issue.isEmpty())problems.add(issue);
            }
            for(ScheduleBook.Rule other:book.rules){
                if(skip.contains(other.id)||paired.contains(other.id)||Boolean.FALSE.equals(other.enabled))continue;
                if(!other.ready()||other.enabled==null||!ScheduleBook.ISRAEL.equals(other.zone)){
                    problems.add("יש תזמון פעיל או לא ברור שלא ניתן להשוות בבטחה. בדקו את רשימת Tuya.");continue;
                }
                if(conflict(on,off,other,now,min))problems.add("התזמון חופף לפקודה בודדת או קרוב אליה בפחות מ־"+min+" דקות. בדקו את רשימת התזמונים ובחרו שעות אחרות.");
            }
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
    private static List<Rows> otherPairs(ScheduleBook book,Set<String> skip){
        List<Rows> pairs=new ArrayList<>();
        for(ScheduleBook.Rule other:book.rules){
            if(!Boolean.TRUE.equals(other.on)||skip.contains(other.id))continue;
            Rows pair=pairFor(book,other);
            if(ordered(pair)&&!skip.contains(pair.off.id))pairs.add(pair);
        }
        return pairs;
    }
    private static String shownTime(LocalTime t){return "\u2066"+ScheduleBook.time(t)+"\u2069";}
    private static String windowIssue(ScheduleBook.Rule from,ScheduleBook.Rule until,Rows other,Instant now,int min,boolean warning){
        LocalDate first=from.oneDay!=null?from.oneDay:other.on.oneDay!=null?other.on.oneDay:now.atZone(from.zone).toLocalDate();
        Duration gap=Duration.ofMinutes(min);
        int days=from.oneDay!=null||other.on.oneDay!=null?1:8;
        for(int i=0;i<days;i++){
            LocalDate day=first.plusDays(i);
            Instant a=from.occurrence(day),b=until.occurrence(day),c=other.on.occurrence(day),d=other.off.occurrence(day);
            if(a==null||b==null||c==null||d==null||!b.isAfter(a)||!d.isAfter(c)||!b.isAfter(now)||!d.isAfter(now))continue;
            boolean overlap=a.isBefore(d)&&c.isBefore(b);
            String when=ScheduleBook.WORKING_DAYS.split(" ")[day.getDayOfWeek().getValue()%7];
            String pair="תזמון קיים ביום "+when+": "+shownTime(other.on.clock)+" עד "+shownTime(other.off.clock)+".";
            if(!warning&&overlap){
                String result=b.isBefore(d)?"הכיבוי החדש ב־"+shownTime(until.clock)+" עלול לקטוע את החימום של התזמון הקיים.":
                    d.isBefore(b)?"הכיבוי הקיים ב־"+shownTime(other.off.clock)+" עלול לקטוע את החימום של התזמון החדש.":
                    "שני חלונות החימום פועלים במקביל עד הכיבוי ב־"+shownTime(other.off.clock)+".";
                return "התזמון חופף. "+pair+" "+result+" בחרו שעות אחרות.";
            }
            if(warning&&!overlap){
                Duration separation=!a.isBefore(d)?Duration.between(d,a):Duration.between(b,c);
                if(separation.compareTo(gap)<0)return pair+" בין הכיבוי להדלקה יש פחות מ־"+min+" דקות. "+
                    (separation.isZero()?"שתי הפקודות נקבעו לאותה שעה, ואין ודאות באיזה סדר הן יבוצעו.":"כדאי להשאיר מרווח גדול יותר בין התזמונים.");
            }
        }
        return "";
    }
    private static String neighborDayWarning(ScheduleBook.Rule from,ScheduleBook.Rule until,Rows old,Instant now,int min){
        LocalDate first=from.oneDay!=null?from.oneDay:old.on.oneDay!=null?old.on.oneDay.minusDays(1):now.atZone(from.zone).toLocalDate().minusDays(1);
        int days=from.oneDay!=null?1:old.on.oneDay!=null?3:10;
        Duration gap=Duration.ofMinutes(min);
        for(int i=0;i<days;i++){
            LocalDate day=first.plusDays(i);
            Instant newOn=from.occurrence(day),newOff=until.occurrence(day);
            Instant oldOff=old.off.occurrence(day.minusDays(1)),oldOn=old.on.occurrence(day.plusDays(1));
            if(newOn!=null&&oldOff!=null&&oldOff.isAfter(now)&&!newOn.isBefore(oldOff)&&Duration.between(oldOff,newOn).compareTo(gap)<0)
                return "הכיבוי של התזמון הקיים ב־"+shownTime(old.off.clock)+" וההדלקה החדשה ב־"+shownTime(from.clock)+" משני צדי חצות. יש ביניהם פחות מ־"+min+" דקות.";
            if(newOff!=null&&oldOn!=null&&newOff.isAfter(now)&&!oldOn.isBefore(newOff)&&Duration.between(newOff,oldOn).compareTo(gap)<0)
                return "הכיבוי החדש ב־"+shownTime(until.clock)+" וההדלקה של התזמון הקיים ב־"+shownTime(old.on.clock)+" משני צדי חצות. יש ביניהם פחות מ־"+min+" דקות.";
        }
        return "";
    }
    static String planWarning(Plan plan,ScheduleBook book,Set<String> skip,Instant now,int minutes){
        if(plan.on==null)return offWarning(plan,book,skip,now,minutes);
        if(book==null||book.partial)return "לא כל ההתנגשויות נבדקו. רעננו ובדקו את רשימת התזמונים.";
        int min=Math.max(4,minutes);List<String> warnings=new ArrayList<>();
        for(Rows other:otherPairs(book,skip)){
            String warning=windowIssue(plan.on.rule(),plan.off.rule(),other,now,min,true);
            if(!warning.isEmpty())warnings.add(warning);
            warning=neighborDayWarning(plan.on.rule(),plan.off.rule(),other,now,min);
            if(!warning.isEmpty())warnings.add(warning);
        }
        return String.join("\n",warnings);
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
    static void requirePlan(Plan plan,ScheduleBook book,Set<String> exclude,Instant now,int min)throws Blocked {
        List<String> errors=validate(plan,book,exclude,now,min);
        if(!errors.isEmpty())throw new Blocked(String.join("\n",errors));
    }
    static Set<String> excluded(ScheduleBook.Rule on,ScheduleBook.Rule off){
        Set<String> ids=new HashSet<>();if(on!=null)ids.add(on.id);if(off!=null)ids.add(off.id);return ids;
    }
    static boolean possibleRun(Rows rows,Instant now){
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
    static boolean canCompletePair(ScheduleBook book,ScheduleBook.Rule row){
        String key=prefix(row);
        if(!exactWriteView(book)||key==null||!row.name.equals(key+"-OFF")||!sameChild(row,find(book,row.id))||
            !Boolean.FALSE.equals(row.on)||!Boolean.TRUE.equals(row.enabled))return false;
        return book.rules.stream().noneMatch(other->!other.id.equals(row.id)&&key.equals(prefix(other)));
    }
}
