package il.boiler.demo;

import java.io.IOException;
import java.time.*;
import java.util.*;
import org.json.*;
import static il.boiler.demo.TimerEditor.*;

/** Durable schedule evidence. A pending intention is recorded and synced before its request. */
final class ScheduleEvidence {
    static final String PENDING_MESSAGE="יש שינוי תזמון שלא אומת. רענון בודק שני מקורות מאחורי הקלעים, בלי לשנות תזמונים. אם הבדיקה לא פותרת את הבעיה, פתחו את ׳עזרה בשינוי שלא אומת׳.";
    final Set<String> ids=new TreeSet<>();
    // The exact classic binding from a previously verified one-off, and the end of its local date.
    final Map<String,Long> oneOff=new TreeMap<>();
    Pending pending;
    static ScheduleEvidence read(VerifiedScheduleWriter.History history)throws IOException{
        String text=history.read();ScheduleEvidence evidence=new ScheduleEvidence();
        if(text==null)return evidence;
        try{
            JSONObject state=new JSONObject(text);
            JSONArray ids=state.getJSONArray("ids");
            for(int i=0;i<ids.length();i++)evidence.ids.add(ids.getString(i));
            JSONObject once=state.getJSONObject("oneOff");
            Iterator<String> names=once.keys();
            while(names.hasNext()){
                String key=names.next();if(!evidence.ids.contains(key)||key.split("\\t",-1).length!=5)throw new IOException("Invalid one-off binding");
                evidence.oneOff.put(key,once.getLong(key));
            }
            if(!state.has("pending"))throw new IOException("Missing schedule journal state");
            if(!state.isNull("pending"))evidence.pending=new Pending(state.getJSONObject("pending"));
            return evidence;
        }catch(JSONException|RuntimeException e){throw new IOException("Invalid schedule evidence",e);}
    }
    void save(VerifiedScheduleWriter.History history)throws IOException{
        try{
            JSONObject text=new JSONObject().put("ids",new JSONArray(ids)).put("oneOff",new JSONObject(oneOff));
            text.put("pending",pending==null?JSONObject.NULL:pending.json());
            String serialized=text.toString();if(!serialized.equals(history.read()))history.write(serialized);
        }catch(JSONException e){throw new IOException("Could not record schedule evidence",e);}
    }
    static String binding(ScheduleBook.Rule r){return "R\t"+r.id+"\t"+r.timerId+"\t"+r.name+"\t"+r.on;}
    static Set<String> known(ScheduleBook book){
        Set<String> keys=new TreeSet<>(book.observedIds);
        if(book.mutationShape)for(ScheduleBook.Rule row:book.rules)keys.add(binding(row));
        return keys;
    }
    static String snapshot(List<ScheduleBook.Rule> rows){
        List<String> signatures=new ArrayList<>();
        for(ScheduleBook.Rule r:rows)signatures.add(binding(r)+"\t"+r.zone+"\t"+r.clock+"\t"+r.oneDay+"\t"+r.mask+"\t"+r.enabled+"\t"+r.appPush);
        Collections.sort(signatures);return String.join("\n",signatures);
    }
    void observe(ScheduleBook book,boolean strictFresh,Instant now){
        if(book==null)return;
        ids.addAll(known(book));
        if(!strictFresh||!exactWriteView(book))return;
        if(pending!=null){
            if(book.replyTime<=pending.started||book.legacyProjection.replyTime<=pending.started||!pending.resolves(book))return;
            if(pending.delete&&pending.ack&&pending.target!=null&&pending.after.equals(snapshot(book.rules)))forget(pending.target);
            pending=null;
        }
        expire(book,now);
        recordDates(book);
    }
    // Never retire a weekly timer, a merely filtered/tombstoned row, a future one-off, or an
    // unverified identity. A known one-off has no future occurrence after its exact local date.
    // This is schedule reconciliation, not a claim that the switch actually fired.
    void expire(ScheduleBook book,Instant now){
        if(pending!=null)return;
        List<String> elapsed=new ArrayList<>();
        long verifiedTime=Math.min(now.toEpochMilli(),Math.min(book.replyTime,book.legacyProjection.replyTime));
        for(Map.Entry<String,Long> last:oneOff.entrySet()){
            if(last.getValue()>verifiedTime)continue;
            String[] tuple=last.getKey().split("\\t",-1);
            if(book.observedIds.contains("I\t"+tuple[2])||book.rules.stream().anyMatch(r->r.id.equals(tuple[1])||r.name.equals(tuple[3])))continue;
            elapsed.add(last.getKey());
        }
        for(String binding:elapsed)forget(binding);
    }
    private void forget(String key){
        String[] tuple=key.split("\\t",-1);if(tuple.length!=5)return;
        ids.remove(key);ids.remove("G\t"+tuple[1]+"\t"+tuple[2]);
        if(ids.stream().noneMatch(k->k.startsWith("G\t")&&k.endsWith("\t"+tuple[2])))ids.remove("I\t"+tuple[2]);
        oneOff.remove(key);
    }
    void recordDates(ScheduleBook book){
        for(ScheduleBook.Rule row:book.rules){
            String key=binding(row);
            if(row.oneDay!=null&&row.occurrence(row.oneDay)!=null)
                oneOff.put(key,row.oneDay.plusDays(1).atStartOfDay(row.zone).toInstant().toEpochMilli());
            else oneOff.remove(key);
        }
    }
    void confirmed(ScheduleBook book){
        if(pending!=null&&pending.delete)forget(pending.target);
        ids.addAll(known(book));pending=null;recordDates(book);
    }
    static final class Pending {
        final String before,after,target;
        final Spec create;
        final boolean delete;
        final long started;
        boolean ack;
        String receivedGroup;
        Pending(ScheduleBook before, List<ScheduleBook.Rule> after, Spec create, ScheduleBook.Rule target, boolean delete, long started){
            this.before=snapshot(before.rules);this.after=after==null?null:snapshot(after);this.create=create;
            this.target=target==null?null:binding(target);this.delete=delete;this.started=started;
        }
        Pending(JSONObject json)throws JSONException{
            this.before=json.getString("before");this.after=json.isNull("after")?null:json.getString("after");
            this.target=json.isNull("target")?null:json.getString("target");this.delete=json.getBoolean("delete");this.started=json.getLong("started");
            this.ack=json.getBoolean("ack");this.receivedGroup=json.isNull("receipt")?null:json.getString("receipt");
            if(!json.has("create")||!json.has("after")||!json.has("target")||!json.has("receipt"))throw new JSONException("Missing pending fields");
            JSONObject planned=json.isNull("create")?null:json.getJSONObject("create");
            this.create=planned==null?null:new Spec(planned.getString("alias"),planned.isNull("mask")?null:planned.getString("mask"),
                planned.isNull("date")?null:LocalDate.parse(planned.getString("date")),LocalTime.parse(planned.getString("clock")),planned.getBoolean("on"));
            if(started<=0||(create!=null)==(after!=null)||delete&&target==null)throw new JSONException("Invalid pending schedule operation");
        }
        JSONObject json()throws JSONException{
            JSONObject planned=create==null?null:new JSONObject().put("alias",create.alias).put("on",create.on).put("clock",create.clock.toString())
                .put("mask",create.mask==null?JSONObject.NULL:create.mask).put("date",create.date==null?JSONObject.NULL:create.date.toString());
            return new JSONObject().put("before",before).put("after",after==null?JSONObject.NULL:after).put("target",target==null?JSONObject.NULL:target)
                .put("delete",delete).put("started",started).put("ack",ack).put("receipt",receivedGroup==null?JSONObject.NULL:receivedGroup)
                .put("create",planned==null?JSONObject.NULL:planned);
        }
        String supportSummary(){
            String attempted=Instant.ofEpochMilli(started).atZone(ScheduleBook.ISRAEL)
                .format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.uuuu HH:mm",Locale.ROOT));
            String detail;
            if(create!=null)detail="יצירת "+(create.on?"הדלקה":"כיבוי")+" ל־"+when(create.clock,create.date,create.mask);
            else {
                String old=describe(before),next=describe(after);
                if(delete)detail="בקשת מחיקה: "+old;
                else detail="לפני הבקשה: "+old+"\nמצב מבוקש: "+next;
            }
            return "הדוד שלי · בקשת תזמון שלא אומתה\nזמן הבקשה בטלפון: "+"\u2066"+attempted+"\u2069"+" (שעון ישראל)\n"+detail;
        }
        private String describe(String inventory){
            if(target!=null&&inventory!=null)for(String line:inventory.split("\n"))if(line.startsWith(target+"\t")){
                String[] f=line.split("\t",-1);
                try{return ("true".equals(f[4])?"הדלקה":"כיבוי")+" · "+when(LocalTime.parse(f[6]),
                    "null".equals(f[7])?null:LocalDate.parse(f[7]),f[8])+" · "+("true".equals(f[9])?"פעיל":"מושבת");}
                catch(IndexOutOfBoundsException|DateTimeException invalid){break;}
            }
            return "אין תיאור זמין";
        }
        private static String when(LocalTime clock,LocalDate date,String mask){
            String time="\u2066"+ScheduleBook.time(clock)+"\u2069";
            if(date!=null)return time+" · "+"\u2066"+date.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.uuuu",Locale.ROOT))+"\u2069";
            StringJoiner days=new StringJoiner(", ");String[] hebrew={"א׳","ב׳","ג׳","ד׳","ה׳","ו׳","שבת"};
            if(mask!=null&&mask.matches("[01]{7}"))for(int i=0;i<7;i++)if(mask.charAt(i)=='1')days.add(hebrew[i]);
            return time+(days.length()==0?"":" · "+days);
        }
        boolean resolves(ScheduleBook book){
            String current=snapshot(book.rules);
            if(create==null){
                // A lost deletion is never inferred from absence alone. A positive prior acknowledgement
                // plus exact unchanged neighboring rows is sufficient, as in the original transaction.
                // Old rows can be stale even when both response envelopes are new.
                return (!delete||ack)&&(ack||!after.equals(before))&&after.equals(current);
            }
            ScheduleBook.Rule found=null;
            for(ScheduleBook.Rule row:book.rules)if(create.matches(row)){
                if(found!=null||!Boolean.TRUE.equals(row.enabled))return false;
                found=row;
            }
            if(found==null||receivedGroup!=null&&!receivedGroup.equals(found.id))return false;
            List<ScheduleBook.Rule> unrelated=new ArrayList<>(book.rules);unrelated.remove(found);
            return before.equals(snapshot(unrelated));
        }
    }
}
