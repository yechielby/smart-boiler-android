package il.boiler.demo;

import java.io.IOException;
import java.time.*;
import java.util.*;
import org.json.JSONObject;
import static il.boiler.demo.TimerEditor.*;

/** One schedule-mutation entry point. Every request consumes one exact, fresh dual-read snapshot. */
final class VerifiedScheduleWriter {
    // Only a failure proved local and before dispatch may cancel a journal entry.
    static final class NotSent extends Blocked {NotSent(){super(MIRROR_UNVERIFIED);}}
    interface History {
        String read() throws IOException;
        void write(String exactInventory) throws IOException;
    }
    interface Access {
        ScheduleBook fresh(long strictlyAfter, ScheduleBook previous) throws Exception;
        String create(ScheduleBook proof, Spec spec, String preparedBody) throws Exception;
        void modify(ScheduleBook proof, ScheduleBook.Rule row, Spec spec, String preparedBody) throws Exception;
        void status(ScheduleBook proof, ScheduleBook.Rule row, String preparedBody) throws Exception;
        void delete(ScheduleBook proof, ScheduleBook.Rule row) throws Exception;
        void requireRelayOff() throws Exception;
    }
    private final Access io;
    private final History history;
    private final Clock clock;
    private final int min;
    private ScheduleBook book;
    VerifiedScheduleWriter(Access io,History history,Clock clock,int min){
        this.io=io;this.history=history;this.clock=clock;this.min=min;
    }
    private static Blocked unclear(){return new Blocked(MIRROR_UNVERIFIED);}
    private static boolean sameInventory(List<ScheduleBook.Rule> expected, ScheduleBook actual){
        return expected.size()==actual.rules.size()&&expected.stream().allMatch(row->sameChild(row,find(actual,row.id)));
    }
    static void rememberRead(History history,ScheduleBook book)throws IOException{
        rememberRead(history,book,false,Instant.EPOCH);
    }
    static void rememberRead(History history,ScheduleBook book,boolean strictFresh,Instant now)throws IOException{
        ScheduleEvidence evidence=ScheduleEvidence.read(history);evidence.observe(book,strictFresh,now);evidence.save(history);
    }
    static boolean offered(History history,ScheduleBook book)throws IOException{
        if(!exactWriteView(book))return false;
        ScheduleEvidence e=ScheduleEvidence.read(history);
        return e.pending==null&&e.ids.equals(ScheduleEvidence.known(book));
    }
    ScheduleBook apply(Change change,ScheduleBook opening,ScheduleBook.Rule selected,Plan plan)throws Exception{
        if(change==null||!exactWriteView(opening))throw unclear();
        ScheduleEvidence e=ScheduleEvidence.read(history);
        if(e.pending!=null)throw new Blocked(ScheduleEvidence.PENDING_MESSAGE);
        ScheduleBook.Rule openingRow=selected==null?null:find(opening,selected.id);
        if(selected!=null&&!sameChild(openingRow,selected))throw unclear();
        // Query relay first, then read both schedule feeds immediately before an OFF deletion.
        if(change==Change.DELETE&&openingRow!=null&&Boolean.FALSE.equals(openingRow.on)&&pairFor(opening,openingRow)==null)io.requireRelayOff();
        book=io.fresh(0,null);
        if(!sameInventory(opening.rules,book)){
            rememberRead(history,book);throw unclear();
        }
        // Allow reconciliation only from known, past one-offs. Do not admit unfamiliar rows
        // between the review screen and the mutation, or resolve an earlier uncertain write here.
        e.expire(book,clock.instant());
        if(!e.ids.equals(ScheduleEvidence.known(book))){rememberRead(history,book);throw unclear();}
        e.recordDates(book);e.save(history);
        ScheduleBook.Rule row=selected==null?null:find(book,selected.id);
        if(row==null){
            if(change!=Change.SAVE||plan==null)throw unclear();
            return createPlan(plan,null);
        }
        Rows pair=pairFor(book,row);
        if(pair!=null&&Boolean.FALSE.equals(row.on)||Boolean.TRUE.equals(row.on)&&
            !(change==Change.DISABLE||ordered(pair)||change==Change.SAVE&&editablePair(pair)))throw unclear();
        if(change==Change.COMPLETE_PAIR){
            if(!canCompletePair(book,row)||plan==null||plan.on==null||!plan.off.matches(row))throw unclear();
            return createPlan(plan,row);
        }
        if(change==Change.SAVE){
            String problem=editBlocker(book,row,pair);
            if(!problem.isEmpty())throw new Blocked(problem);
            if(plan==null||(pair!=null)!=(plan.on!=null))throw unclear();
            return pair==null?editOff(row,plan):editPair(pair,plan);
        }
        if(change==Change.ENABLE||change==Change.DISABLE){
            boolean enable=change==Change.ENABLE;
            if(enable==row.enabled)return book;
            if(enable&&pair!=null){
                protectOtherStarts(pair.on,pair.off);
                checkPlan(planFor(pair),pair.on,pair.off);
            }else if(enable){
                checkSingleTime(row);
            }else if(pair==null&&!Boolean.TRUE.equals(row.on)){
                protectOtherStarts(null,row);
            }
            status(row,enable);
            return book;
        }
        if(change!=Change.DELETE)throw unclear();
        if(pair==null)protectOtherStarts(null,row);
        mutate(row,null,null,true);
        return book;
    }
    private void checkSingleTime(ScheduleBook.Rule row)throws Blocked{
        Plan draft=new Plan(newPrefix(),row.mask,row.oneDay,null,row.clock,false);
        checkPlan(draft,null,row);
    }
    private void checkPlan(Plan plan,ScheduleBook.Rule on,ScheduleBook.Rule off)throws Blocked{
        requirePlan(plan,validationView(book),excluded(on,off),clock.instant(),min);
    }
    private void protectOtherStarts(ScheduleBook.Rule on,ScheduleBook.Rule off)throws Blocked{
        for(ScheduleBook.Rule row:book.rules){
            if(!Boolean.TRUE.equals(row.on)||on!=null&&row.id.equals(on.id))continue;
            Rows pair=pairFor(book,row);
            if(!ordered(pair)||off!=null&&off.id.equals(pair.off.id))
                throw new Blocked("ייתכן שכיבוי נחוץ להדלקה אחרת שאין לה כיבוי מאומת. בדקו את רשימת התזמונים.");
        }
    }
    private ScheduleBook createPlan(Plan plan,ScheduleBook.Rule off)throws Exception{
        if(plan.on!=null){
            protectOtherStarts(null,off);
            if(book.rules.stream().anyMatch(r->plan.on.alias.equals(r.name)))throw unclear();
        }
        checkPlan(plan,null,off);
        if(plan.on!=null&&book.rules.size()+(off==null?2:1)>100)throw unclear();
        if(off==null)off=create(plan.off);
        if(plan.on!=null){
            // Only the OFF from this plan, with active status in both feeds, can authorize creating ON.
            if(!plan.off.matches(off)||!Boolean.TRUE.equals(off.enabled))throw unclear();
            checkPlan(plan,null,off);
            create(plan.on);
        }
        return book;
    }
    private ScheduleBook editOff(ScheduleBook.Rule row,Plan plan)throws Exception{
        if(!row.name.equals(plan.off.alias)||(row.oneDay==null)!=(plan.off.date==null))throw unclear();
        protectOtherStarts(null,row);checkPlan(plan,null,row);
        if(!plan.off.matches(row))mutate(row,plan.off,null,false);
        return book;
    }
    private ScheduleBook editPair(Rows old,Plan plan)throws Exception{
        if(!old.on.name.equals(plan.on.alias)||!old.off.name.equals(plan.off.alias)||
            (old.on.oneDay==null)!=(plan.on.date==null))throw unclear();
        protectOtherStarts(old.on,old.off);checkPlan(plan,old.on,old.off);
        boolean moveOff=!plan.off.matches(old.off),moveOn=!plan.on.matches(old.on),restore=old.on.enabled;
        if(!moveOff&&!moveOn)return book;
        checkWindow(old);
        if(restore)status(old.on,false);
        ScheduleBook.Rule on=find(book,old.on.id),off=find(book,old.off.id);
        checkWindow(old);checkPlan(plan,on,off);
        if(moveOff){mutate(off,plan.off,null,false);off=find(book,off.id);}
        checkWindow(old);checkPlan(plan,on,off);
        if(moveOn){mutate(on,plan.on,null,false);on=find(book,on.id);}
        if(restore){
            checkPlan(plan,on,off);
            if(!ordered(new Rows(on,off)))throw unclear();
            status(on,true);
        }
        return book;
    }
    private void checkWindow(Rows old)throws Blocked{
        if(possibleRun(old,clock.instant()))throw new Blocked("ייתכן שהדוד בחלון חימום או סמוך אליו. בדקו את הרשימה וערכו לאחר הכיבוי.");
    }
    private ScheduleBook.Rule create(Spec spec)throws Exception{
        if(book.rules.size()>=100||book.rules.stream().anyMatch(r->spec.alias.equals(r.name)))throw unclear();
        ScheduleBook prior=book;
        String prepared=prepare(spec);
        ScheduleEvidence e=begin(null,spec,null,false);
        long sent=System.currentTimeMillis();String group;
        try{confirmPrepared(e,spec,prepared);group=io.create(prior,spec,prepared);}
        catch(NotSent safe){e.pending=null;e.save(history);throw safe;}
        e.pending.receivedGroup=group;e.pending.ack=true;e.save(history);
        ScheduleBook next=io.fresh(sent,prior);
        ScheduleBook.Rule actual=find(next,group);
        if(!spec.matches(actual)||!Boolean.TRUE.equals(actual.enabled)||find(prior,group)!=null){
            rememberRead(history,next);throw unclear();
        }
        List<ScheduleBook.Rule> expected=new ArrayList<>(prior.rules);expected.add(actual);
        accept(expected,next);
        return actual;
    }
    private void status(ScheduleBook.Rule row,boolean enabled)throws Exception{mutate(row,null,enabled,false);}
    private void mutate(ScheduleBook.Rule row,Spec spec,Boolean enabled,boolean delete)throws Exception{
        ScheduleBook prior=book;
        List<ScheduleBook.Rule> expected=new ArrayList<>(prior.rules);expected.removeIf(member->member.id.equals(row.id));
        if(!delete){
            Spec normalized=spec==null?Spec.from(row):spec;
            expected.add(new ScheduleBook.Rule(row.id,normalized.alias,normalized.mask,row.zone,normalized.clock,normalized.date,
                normalized.on,enabled==null?row.enabled:enabled,row.editable,row.appPush,row.timerId));
        }
        if(spec!=null&&(!Boolean.valueOf(spec.on).equals(row.on)||!spec.alias.equals(row.name)))throw unclear();
        String prepared=delete?null:spec!=null?prepare(spec):new JSONObject().put("value",enabled?"1":"0").toString();
        ScheduleEvidence e=begin(expected,null,row,delete);
        long sent=System.currentTimeMillis();
        try{
            if(delete)io.delete(prior,row);
            else if(spec!=null){confirmPrepared(e,spec,prepared);io.modify(prior,row,spec,prepared);}
            else io.status(prior,row,prepared);
        }catch(NotSent safe){e.pending=null;e.save(history);throw safe;}
        e.pending.ack=true;e.save(history);
        accept(expected,io.fresh(sent,prior));
    }
    private String prepare(Spec spec)throws Exception{
        Instant now=clock.instant();String prepared=spec.panelJson(now).toString();
        if(spec.rule().next(now).isBefore(now.plus(LEAD)))throw new Blocked(LEAD_TEXT);
        return prepared;
    }
    // Recheck the planned occurrence and offset after the disk sync. This catch cannot see HTTP failures.
    private void confirmPrepared(ScheduleEvidence e,Spec spec,String prepared)throws Exception{
        try{if(!prepared.equals(prepare(spec)))throw new IOException("Planned timing changed before dispatch");}
        catch(Exception invalid){e.pending=null;e.save(history);throw invalid;}
    }
    private ScheduleEvidence begin(List<ScheduleBook.Rule> expected,Spec create,ScheduleBook.Rule row,boolean delete)throws IOException{
        ScheduleEvidence e=ScheduleEvidence.read(history);
        if(e.pending!=null)throw new Blocked(ScheduleEvidence.PENDING_MESSAGE);
        if(!e.ids.equals(ScheduleEvidence.known(book)))throw unclear();
        e.pending=new ScheduleEvidence.Pending(book,expected,create,row,delete,System.currentTimeMillis());
        e.save(history);return e;
    }
    private void accept(List<ScheduleBook.Rule> expected,ScheduleBook next)throws Exception{
        if(!sameInventory(expected,next)){rememberRead(history,next);throw unclear();}
        ScheduleEvidence e=ScheduleEvidence.read(history);
        if(e.pending==null)throw unclear();
        e.confirmed(next);e.save(history);book=next;
    }
}
