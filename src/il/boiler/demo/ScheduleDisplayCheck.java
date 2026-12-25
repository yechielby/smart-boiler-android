package il.boiler.demo;

import java.util.*;

/** Presentation only. This never builds evidence for a schedule write or creates a pair. */
final class ScheduleDisplayCheck {
    static final String INCOMPLETE="לא כל התזמונים נבדקו";
    static final String UNMATCHED="ייתכן שיש הדלקה שלא מופיעה כאן";
    static final String UNIDENTIFIED="חסרים פרטי זיהוי של הדלקה";
    static final String UNPAIRED_PUSH="לא נמצא שיוך לכיבוי";
    static final String ROW_CONFLICT="יש דיווחים שונים על התזמון הזה";
    static final String HISTORY="לא ניתן לאמת שהתזמונים שנצפו קודם עדיין תואמים לרשימה. שינויים נשארים חסומים. אל תמחקו את נתוני האפליקציה.";
    final Map<String,String> rows=new HashMap<>();
    String title="",message="";
    private void banner(String name,String text){title=name;message=text;}
    private static boolean mayStart(ScheduleBook.Rule row){return !Boolean.FALSE.equals(row.on)&&!Boolean.FALSE.equals(row.enabled);}

    static ScheduleDisplayCheck inspect(ScheduleBook visible){
        ScheduleDisplayCheck d=new ScheduleDisplayCheck();
        if(visible==null)return d;
        ScheduleBook background=visible.legacyProjection;
        if(background==null){
            if(!visible.legacyChecked)d.banner(INCOMPLETE,"בדיקת התזמונים מול Tuya לא הסתיימה. רעננו לפני שתסתמכו על התזמון.");
            else if(visible.partial)d.banner(INCOMPLETE,"התקבל מ־Tuya מידע חלקי. ייתכן שיש תזמונים שלא מופיעים כאן.");
            return d;
        }
        if(visible.partial||background.partial){
            d.banner(INCOMPLETE,"התקבל מ־Tuya מידע חלקי. ייתכן שיש הדלקות שלא מופיעות כאן. רעננו לבדיקה.");
            return d;
        }
        if(!TimerEditor.comparableAtReceipt(visible)){
            d.banner(INCOMPLETE,"לא התקבלו דיווחים עדכניים מספיק מ־Tuya. ייתכן שלא כל ההדלקות מופיעות כאן. רעננו לבדיקה.");
            return d;
        }
        // Exact current match of any inventory size. This does not override the attempt journal
        // or remember/forget identities, and does not enable controls.
        if(TimerEditor.exactWriteView(visible))return d;
        // Do not make a row-local identity claim if raw categories, unique IDs, response shape
        // or completeness were not established. Warn about possible starts, but never list them.
        if(!visible.mutationShape||!background.mutationShape){
            if(background.rules.stream().anyMatch(r->mayStart(r)&&(r.name.isEmpty()||r.id.isEmpty())))
                d.banner(UNIDENTIFIED,"חסרים נתונים כדי לבדוק אם כל ההדלקות מופיעות כאן. אל תסתמכו על כיבוי שלא אומת. אפשר לרענן בלי לשנות תזמון.");
            else if(background.rules.stream().anyMatch(ScheduleDisplayCheck::mayStart))
                d.banner(UNMATCHED,"לא ניתן לזהות בוודאות את כל ההדלקות מול Tuya. שעה זהה לא מוכיחה שזה אותו תזמון. אל תסתמכו על הדלקה או כיבוי שלא אומתו.");
            else d.banner(INCOMPLETE,"מבנה נתוני התזמון מ־Tuya לא אפשר להשלים את הבדיקה. רעננו לבדיקה.");
            return d;
        }
        Map<String,ScheduleBook.Rule> byIdentity=new HashMap<>();
        for(ScheduleBook.Rule row:background.rules)byIdentity.put(row.id,row);
        for(ScheduleBook.Rule row:visible.rules){
            ScheduleBook.Rule match=byIdentity.remove(row.timerId);
            if(match==null)d.rows.put(row.id,"לא התקבל דיווח תואם לתזמון הזה. אל תסתמכו עליו עד לבדיקה.");
            else if(!row.ready()||row.enabled==null||!TimerEditor.matchedProjection(row,match))d.rows.put(row.id,describe(row,match));
        }
        if(byIdentity.values().stream().anyMatch(ScheduleDisplayCheck::mayStart))
            d.banner(UNMATCHED,"התקבל מ־Tuya דיווח על הדלקה שלא ניתן לקשר לתזמון כאן. שעה זהה לא מוכיחה שזה אותו תזמון. אל תסתמכו על כיבוי מתוזמן עד לבדיקה.");
        else if(!byIdentity.isEmpty())d.banner(INCOMPLETE,"התקבל מ־Tuya דיווח על תזמון נוסף שלא ניתן לאמת. רעננו לבדיקה.");
        return d;
    }
    static String unpairedPushMessage(ScheduleBook.Rule row){
        String notification=Boolean.TRUE.equals(row.appPushReported)?"התקבל מ־Tuya דיווח שהתראת האפליקציה פעילה.":
            "לא התקבל מ־Tuya דיווח תקין על מצב התראת האפליקציה.";
        return "חסר סימון שמקשר בין ההדלקה לכיבוי. "+notification+" האפליקציה לא שינתה את ההגדרה.";
    }
    private static String describe(ScheduleBook.Rule row,ScheduleBook.Rule match){
        List<String> fields=new ArrayList<>();
        if(!Objects.equals(row.clock,match.clock))fields.add("שעה");
        if(!Objects.equals(row.mask,match.mask)||!Objects.equals(row.oneDay,match.oneDay))fields.add("ימים או תאריך");
        if(!Objects.equals(row.zone,match.zone))fields.add("אזור זמן");
        if(!Objects.equals(row.enabled,match.enabled))fields.add("מצב פעיל או מושבת");
        if(!Objects.equals(row.on,match.on))fields.add("הדלקה או כיבוי");
        if(!Objects.equals(row.name,match.name))fields.add("שיוך");
        String what=fields.isEmpty()?"לא ניתן לאמת את פרטי התזמון":"התקבלו מ־Tuya דיווחים שונים על "+String.join(", ",fields);
        if(fields.size()==1&&fields.contains("שעה")&&match.clock!=null)what+=" (בדיווח הנוסף: \u2066"+ScheduleBook.time(match.clock)+"\u2069)";
        return what+". אל תסתמכו על התזמון עד לבדיקה.";
    }
}
