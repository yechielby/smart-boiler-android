package il.boiler.demo;

import java.io.IOException;
import java.time.Clock;
import java.util.*;
import org.json.JSONObject;

/**
 * Changes schedules on Tuya. Each change is one request followed by a fresh list, which is the only
 * source of truth: nothing about schedules is stored on the phone. A heating schedule becomes active only
 * with both of its cutoffs confirmed.
 */
final class ScheduleService {
    interface Api {
        Schedule.Listing list() throws Exception;
        /** The code this switch uses for its countdown in timers, or an empty string. */
        String countdownCode() throws Exception;
        String create(JSONObject body) throws Exception;
        void update(String id, JSONObject body) throws Exception;
        void enable(String id, boolean on) throws Exception;
        void delete(String id) throws Exception;
        TuyaClient.Snapshot read() throws Exception;
        /** Sets the switch to stay OFF when power returns. */
        void stayOffAfterOutage() throws Exception;
    }

    /** A message for the person. */
    static final class Problem extends IOException {
        Problem(String message) { super(message); }
    }

    static final String OUTAGE = "המתג לא מוגדר להישאר כבוי אחרי הפסקת חשמל. אם החשמל נופל באמצע חימום, הדוד עלול לחזור לפעול בלי כיבוי. שנו קודם את ההגדרה במסך התזמונים.";
    static final String CHECK_LIST = "בדקו את הרשימה לפני ניסיון נוסף. אם יש ספק שהדוד דולק, כבו במתג הפיזי.";
    private final Api api;
    private final Clock clock;
    private final BoilerControl.Sleep pause;

    ScheduleService(Api api, Clock clock, BoilerControl.Sleep pause) {
        this.api = api;
        this.clock = clock;
        this.pause = pause;
    }

    /**
     * Saves a new schedule (existing==null) or replaces the timing of an existing one.
     */
    Schedule.Listing save(Schedule existing, Schedule plan, int minimumMinutes) throws Exception {
        return save(existing, plan, existing == null ? Collections.emptySet() : Collections.singleton(existing.id), minimumMinutes);
    }

    private Schedule.Listing save(Schedule existing, Schedule plan, Set<String> replaced, int minimumMinutes) throws Exception {
        String problem = plan.problem(clock.instant(), minimumMinutes);
        if (!problem.isEmpty()) throw new Problem(problem);
        String countdown = plan.heats() ? api.countdownCode() : "";
        if (plan.heats() && countdown.isEmpty()) throw new Problem("Tuya לא מציעה ספירה לכיבוי בתזמונים של המתג הזה. לא נשמר דבר.");
        List<Schedule> known = existing == null ? api.list().rows : protectCutoffs(existing);
        if (existing == null || existing.enabled) requireSafe(plan, known, replaced);
        JSONObject body = plan.json(countdown, clock.instant());
        String id = existing == null ? "" : existing.id;
        Exception lost = null;
        try {
            if (existing == null) id = api.create(body);
            else api.update(id, body);
        } catch (TuyaClient.TuyaError refused) {
            throw refused; // Tuya answered: nothing was saved.
        } catch (Exception noAnswer) {
            lost = noAnswer; // It may have been saved. The list decides.
        }
        Schedule.Listing list = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            if (attempt > 0) pause.waitForReport();
            try {
                list = api.list();
            } catch (Exception unreadable) {
                continue;
            }
            Schedule saved = id.isEmpty() ? newRow(list, plan, known) : list.find(id);
            if (saved == null) continue;
            id = saved.id;
            if (!plan.sameCommand(saved)) continue;
            if (existing != null && saved.enabled != existing.enabled) {
                api.enable(id, existing.enabled);
                return confirmEnabled(id, existing.enabled);
            }
            return list;
        }
        // An ON that may have lost its countdown must not stay active. An edit whose request never
        // arrived still shows the old, complete schedule, so there is nothing to stop.
        Schedule seen = list == null || id.isEmpty() ? null : list.find(id);
        boolean untouched = lost != null && existing != null && existing.sameCommand(seen);
        if (plan.heats() && !id.isEmpty() && !untouched) {
            try {
                api.enable(id, false);
            } catch (Exception e) {
                throw new Problem("השמירה לא אומתה, וגם ההשבתה של התזמון לא אומתה. ייתכן שתהיה הדלקה בלי כיבוי. " + CHECK_LIST);
            }
            throw new Problem("Tuya לא אישרה שההדלקה נשמרה יחד עם הכיבוי שלה, ולכן התזמון הושבת. " + CHECK_LIST);
        }
        throw new Problem("לא התקבל אישור שהשינוי נשמר. " + CHECK_LIST);
    }

    private static Schedule newRow(Schedule.Listing list, Schedule plan, List<Schedule> known) {
        Set<String> old = new HashSet<>();
        for (Schedule row : known) old.add(row.id);
        for (Schedule row : list.rows) if (row.editable && !old.contains(row.id) && row.name.equals(plan.name)) return row;
        return null;
    }

    /** Replaces an old ON/OFF pair. The new schedule is confirmed first, so every step in between still has a cutoff. */
    Schedule.Listing convert(Schedule on, Schedule off, Schedule plan, int minimumMinutes) throws Exception {
        requireOff();
        save(null, plan, new HashSet<>(Arrays.asList(on.id, off.id)), minimumMinutes);
        try {
            delete(on);
            return delete(off);
        } catch (Exception e) {
            throw new Problem("התזמון החדש נשמר, אבל השורות הישנות לא הוסרו במלואן. מחקו מהרשימה את מה שנשאר, קודם את ההדלקה ואחר כך את הכיבוי.");
        }
    }

    Schedule.Listing setEnabled(Schedule row, boolean on) throws Exception {
        if (on && row.needsSeparateOff()) throw new Problem("להדלקה הזאת אין כיבוי משלה. צרו במקומה תזמון חדש.");
        if (on && row.heats() && !row.backedUp) throw new Problem("לתזמון הזה אין כיבוי גיבוי תקין. פתחו אותו לעריכה ושמרו מחדש לפני ההפעלה.");
        if (on) {
            String problem = row.problem(clock.instant(), 0);
            if (!problem.isEmpty()) throw new Problem(problem);
            requireSafe(row, unchanged(row).rows, Collections.singleton(row.id));
        } else protectCutoffs(row);
        api.enable(row.id, on);
        return confirmEnabled(row.id, on);
    }

    private Schedule.Listing confirmEnabled(String id, boolean on) throws Exception {
        for (int attempt = 0; attempt < 2; attempt++) {
            if (attempt > 0) pause.waitForReport();
            Schedule.Listing list = api.list();
            Schedule row = list.find(id);
            if (row != null && row.enabled == on && (!on || !row.heats() || row.backedUp)) return list;
        }
        throw new Problem("לא התקבל אישור שהתזמון " + (on ? "הופעל" : "הושבת") + ". " + CHECK_LIST);
    }

    Schedule.Listing delete(Schedule row) throws Exception {
        protectCutoffs(row);
        api.delete(row.id);
        for (int attempt = 0; attempt < 2; attempt++) {
            if (attempt > 0) pause.waitForReport();
            Schedule.Listing list = api.list();
            if (list.find(row.id) == null && !list.partial) return list;
        }
        throw new Problem("לא התקבל אישור שהתזמון נמחק. " + CHECK_LIST);
    }

    /** What must hold before a heating schedule may become active. */
    private void requireSafe(Schedule plan, List<Schedule> rows, Set<String> replaced) throws Exception {
        if (!plan.heats()) return;
        Schedule other = ScheduleRules.conflict(plan, rows, replaced, clock.instant());
        if (other != null) throw new Problem(conflictText(other));
        if (!"off".equals(api.read().recovery)) throw new Problem(OUTAGE);
    }

    static String conflictText(Schedule other) {
        return "החימום נפגש עם תזמון שמתחיל ב־\u2066" + Schedule.time(other.start) + "\u2069, והכיבוי של אחד יקטע את השני. השאירו לפחות 3 דקות בין סוף חימום להדלקה הבאה.";
    }

    /** Sets the switch to stay OFF after a power cut, and waits until it reports so. */
    Schedule.Listing stayOff() throws Exception {
        try {
            api.stayOffAfterOutage();
        } catch (TuyaClient.TuyaError refused) {
            throw refused;
        } catch (Exception noAnswer) { /* The report decides. */ }
        for (int attempt = 0; attempt < 3; attempt++) {
            if (attempt > 0) pause.waitForReport();
            if ("off".equals(api.read().recovery)) return api.list();
        }
        throw new Problem("המתג לא אישר את השינוי. אפשר לשנות את ההגדרה ב־Smart Life: מצב אחרי הפסקת חשמל ← כבוי.");
    }

    /** The current list, if the row is still as it was shown. Decisions on an outdated row could remove a needed OFF. */
    private Schedule.Listing unchanged(Schedule row) throws Exception {
        Schedule.Listing list = api.list();
        Schedule now = list.find(row.id);
        if (now == null || now.enabled != row.enabled || !row.sameCommand(now))
            throw new Problem("התזמון השתנה ב־Tuya מאז שהרשימה נטענה. לא נשלח שינוי. בדקו אותו ברשימה המעודכנת.");
        return list;
    }

    /**
     * Every edit, disable and delete of an existing schedule passes here first. It refuses a change that
     * could leave a start, or heating that already runs, without its cutoff.
     */
    private List<Schedule> protectCutoffs(Schedule row) throws Exception {
        Schedule.Listing list = unchanged(row);
        if (!row.enabled) return list.rows;
        if (row.heats()) {
            // While it heats, a change would also remove the cutoffs that the boiler still needs.
            if (row.running(clock.instant())) requireOff();
            return list.rows;
        }
        if (list.partial) throw new Problem("יש ב־Tuya תזמון שהאפליקציה לא מצליחה לקרוא, וייתכן שהוא תלוי בכיבוי הזה. בדקו אותו ב־Smart Life.");
        if (ScheduleRules.isNeededOff(row, list.rows, clock.instant()))
            throw new Problem("הדלקה אחרת ברשימה תלויה בכיבוי הזה. המירו, השביתו או מחקו קודם את ההדלקה.");
        requireOff();
        return list.rows;
    }

    private void requireOff() throws Exception {
        TuyaClient.Snapshot state = api.read();
        if (!state.hasRelay() || !Boolean.FALSE.equals(state.relay))
            throw new Problem("המתג לא מדווח ככבוי, וייתכן שהכיבוי הזה נחוץ עכשיו. נסו שוב אחרי שהדוד נכבה.");
    }
}
