package il.boiler.demo;

import java.io.IOException;
import java.time.Clock;
import java.util.*;
import org.json.JSONObject;

/**
 * Changes schedules on Tuya. Each change is one request followed by a fresh list, which is the only
 * source of truth: nothing about schedules is stored on the phone.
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
    }

    /** A message for the person. */
    static final class Problem extends IOException {
        Problem(String message) { super(message); }
    }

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
     * @param known the rows on screen, used to recognise a new row when the reply to a create is lost
     */
    Schedule.Listing save(Schedule existing, Schedule plan, List<Schedule> known, int minimumMinutes) throws Exception {
        String problem = plan.problem(clock.instant(), minimumMinutes);
        if (!problem.isEmpty()) throw new Problem(problem);
        String countdown = plan.heats() ? api.countdownCode() : "";
        if (plan.heats() && countdown.isEmpty()) throw new Problem("Tuya לא מציעה ספירה לכיבוי בתזמונים של המתג הזה. לא נשמר דבר.");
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
    Schedule.Listing convert(Schedule on, Schedule off, Schedule plan, List<Schedule> known, int minimumMinutes) throws Exception {
        requireOff();
        save(null, plan, known, minimumMinutes);
        try {
            delete(on);
            return delete(off);
        } catch (Exception e) {
            throw new Problem("התזמון החדש נשמר, אבל השורות הישנות לא הוסרו במלואן. מחקו מהרשימה את מה שנשאר, קודם את ההדלקה ואחר כך את הכיבוי.");
        }
    }

    Schedule.Listing setEnabled(Schedule row, boolean on) throws Exception {
        if (on && row.needsSeparateOff()) throw new Problem("להדלקה הזאת אין כיבוי משלה. צרו במקומה תזמון חדש.");
        if (on) {
            String problem = row.problem(clock.instant(), 0);
            if (!problem.isEmpty()) throw new Problem(problem);
        } else protectOff(row, api.list().rows);
        api.enable(row.id, on);
        return confirmEnabled(row.id, on);
    }

    private Schedule.Listing confirmEnabled(String id, boolean on) throws Exception {
        for (int attempt = 0; attempt < 2; attempt++) {
            if (attempt > 0) pause.waitForReport();
            Schedule.Listing list = api.list();
            Schedule row = list.find(id);
            if (row != null && row.enabled == on) return list;
        }
        throw new Problem("לא התקבל אישור שהתזמון " + (on ? "הופעל" : "הושבת") + ". " + CHECK_LIST);
    }

    Schedule.Listing delete(Schedule row) throws Exception {
        protectOff(row, api.list().rows);
        api.delete(row.id);
        for (int attempt = 0; attempt < 2; attempt++) {
            if (attempt > 0) pause.waitForReport();
            Schedule.Listing list = api.list();
            if (list.find(row.id) == null && !list.partial) return list;
        }
        throw new Problem("לא התקבל אישור שהתזמון נמחק. " + CHECK_LIST);
    }

    /** Removing an OFF is the only change that can leave heating without a cutoff. */
    private void protectOff(Schedule row, List<Schedule> rows) throws Exception {
        if (row.heats()) return;
        if (ScheduleRules.isNeededOff(row, rows)) throw new Problem("הדלקה ישנה ברשימה תלויה בכיבוי הזה. המירו או מחקו אותה קודם.");
        requireOff();
    }

    private void requireOff() throws Exception {
        TuyaClient.Snapshot state = api.read();
        if (!state.hasRelay() || !Boolean.FALSE.equals(state.relay))
            throw new Problem("המתג לא מדווח ככבוי, וייתכן שהכיבוי הזה נחוץ עכשיו. נסו שוב אחרי שהדוד נכבה.");
    }
}
