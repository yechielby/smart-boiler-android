package il.boiler.demo;

/** A clock and relay for rehearsal only. Has no network, credentials, persistence, or audit path. */
final class DemoControl {
    private long deadline, duration, changedAt=-1;
    private String note="";
    private long waitSeconds;
    void restore(long end,long length,long changed){deadline=end;duration=length;changedAt=changed;}
    long deadline(){return deadline;}
    long duration(){return duration;}
    long changedAt(){return changedAt;}
    String note(){return note;}
    long waitSeconds(){return waitSeconds;}
    long remaining(long now){
        if(deadline>0&&now>=deadline){changedAt=deadline;deadline=duration=0;waitSeconds=0;note="הספירה הסתיימה והמתג כבה בהדמיה.";}
        return Math.max(0,deadline-now);
    }
    /** True requests confirmation for a time change that would be an OFF. */
    boolean apply(BoilerControl.Action action,long now,long interval){return apply(action,now,interval,BoilerControl.START);}
    boolean apply(BoilerControl.Action action,long now,long interval,long selectedSeconds){
        long left=remaining(now),wait=changedAt<0?0:Math.max(0,interval-(now-changedAt));
        waitSeconds=0;
        String hold="בהדמיה יש להמתין עוד "+((wait+999)/1000)+" שניות לפני שינוי מצב רגיל.";
        switch(action){
            case READ:note="מצב ההדגמה מתעדכן בטלפון בלבד.";break;
            case ON:
                if(left>0)note="המתג כבר דולק בהדמיה.";
                else if(wait>0){note=hold;waitSeconds=(wait+999)/1000;}
                else if(!BoilerControl.validStart(selectedSeconds))note="משך חימום לא תקין בהדמיה.";
                else {duration=selectedSeconds*1000;deadline=now+duration;changedAt=now;note="המתג הודלק ל־"+(selectedSeconds/60)+" דקות בהדמיה.";}
                break;
            case OFF:case EMERGENCY:
                if(left<=0)note="המתג כבר כבוי בהדמיה.";
                else if(action!=BoilerControl.Action.EMERGENCY&&wait>0){note=hold;waitSeconds=(wait+999)/1000;}
                else {deadline=duration=0;changedAt=now;note="המתג כבה בהדמיה.";}
                break;
            case EXTEND:case SHORTEN:case SHORTEN_OFF:
                boolean plus=action==BoilerControl.Action.EXTEND;
                if(left<=0){note="אין טיימר פעיל בהדמיה.";break;}
                long target=left+(plus?BoilerControl.EXTEND:-BoilerControl.EXTEND)*1000;
                if(!plus&&target<BoilerControl.MIN_SHORTEN*1000){
                    if(wait>0){note=hold;waitSeconds=(wait+999)/1000;break;}
                    if(action==BoilerControl.Action.SHORTEN){note="יישאר פחות מדקה. לא שונה הטיימר בהדמיה.";return true;}
                    deadline=duration=0;changedAt=now;note="הטיימר בוטל והמתג כבה בהדמיה.";break;
                }
                if(action==BoilerControl.Action.SHORTEN_OFF){note="הטיימר השתנה. לא בוצע כיבוי בהדמיה.";break;}
                if(plus&&left<=BoilerControl.EXTEND_GUARD_MS){note="הספירה קרובה לסיום. לא הוארכה בהדמיה.";break;}
                if(target>BoilerControl.MAX*1000){note="ההארכה חורגת ממגבלת הטיימר בהדמיה.";break;}
                deadline=now+target;duration=Math.max(duration,target);
                note=plus?"נוספו 5 דקות בהדמיה.":"הופחתו 5 דקות בהדמיה.";
                break;
            default:break;
        }
        return false;
    }
}
