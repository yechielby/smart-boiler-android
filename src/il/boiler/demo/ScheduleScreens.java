package il.boiler.demo;

import android.app.*;
import android.os.SystemClock;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** The schedule list, the schedule form, and the 24-hour log. */
final class ScheduleScreens {
    static final String HOW = "לכל הדלקה יש שני כיבויים שנשמרים יחד איתה. המתג סופר לאחור בעצמו, גם בלי אינטרנט. שתי דקות אחרי הסוף נשלח גם כיבוי גיבוי מהענן, למקרה שהספירה לא פעלה.";
    static final String LIMITS = "ההדלקה עצמה מגיעה מהענן: אם המתג לא מחובר באותו רגע, לא תהיה הדלקה. אף אפליקציה לא יכולה לכבות מתג שנתקע במצב דולק. אם יש ספק, כבו במתג הפיזי.";
    static final String TRY_FIRST = "לפני התזמון הראשון צריך לוודא שהמתג מקבל הדלקה וכיבוי בפקודה אחת.\n\nחזרו למסך הראשי והדליקו פעם אחת לזמן קצר, כשאתם ליד המתג. האפליקציה תבדוק את התגובה לבד, ואז אפשר לשמור תזמונים.";
    static final String NOT_TOGETHER = "בהדלקה האחרונה המתג לא קיבל את ההדלקה ואת הכיבוי בפקודה אחת, ולכן תזמון כזה עלול להדליק בלי לכבות. אפשר לנסות שוב להדליק מהמסך הראשי. תזמון ״כיבוי בלבד״ עדיין זמין.";
    static final String AFTER_OUTAGE = "המתג מוגדר לחזור למצב דולק אחרי הפסקת חשמל, או למצב שהיה לפניה. אם החשמל נופל באמצע חימום, הדוד עלול לחזור לפעול בלי ספירה. לכן אי אפשר לשמור תזמון חימום לפני שינוי ההגדרה.";
    static final String STAY_OFF = "להישאר כבוי אחרי הפסקת חשמל";
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.uuuu", Locale.US);
    private static final DateTimeFormatter MOMENT = DateTimeFormatter.ofPattern("dd.MM.uuuu HH:mm", Locale.US).withZone(Schedule.ISRAEL);
    private static final String[] SHORT_DAYS = {"א׳", "ב׳", "ג׳", "ד׳", "ה׳", "ו׳", "שבת"};
    private static final long FRESH_MS = 60_000, REPEAT_MS = 4_000;

    private interface Work { Schedule.Listing run(ScheduleService service) throws Exception; }

    private final MainActivity ui;
    Schedule.Listing list;
    long listAt = -1;
    OperationLog reports, timers;
    long logsAt = -1;
    private String listNote = "", logNote = "", feedback = "";
    private boolean busy;
    /** The switch confirmed the outage setting after the last snapshot of the home screen. */
    private volatile boolean stayOffConfirmed;
    /** Grows when the connection or mode changes, so a late answer is ignored. */
    private int epoch;
    private Draft draft = new Draft();

    ScheduleScreens(MainActivity ui) { this.ui = ui; }

    private static final class Draft {
        Schedule editing, oldOn, oldOff;
        final boolean[] days = new boolean[7];
        boolean once, offOnly;
        LocalDate date;
        LocalTime start, end;

        static Draft of(Schedule row) {
            Draft d = new Draft();
            d.once = row.date != null;
            d.date = row.date;
            for (int i = 0; i < 7; i++) d.days[i] = row.days != null && row.days.charAt(i) == '1';
            d.offOnly = !row.heats();
            if (row.heats()) d.start = row.start;
            d.end = row.heats() ? row.end() : row.start;
            return d;
        }

        String mask() {
            StringBuilder mask = new StringBuilder();
            for (boolean day : days) mask.append(day ? '1' : '0');
            return mask.toString();
        }

        String missing() {
            if (once && date == null) return "בחרו תאריך.";
            if (!once && "0000000".equals(mask())) return "בחרו לפחות יום אחד.";
            if (!offOnly && start == null) return "בחרו שעת הדלקה.";
            return end == null ? "בחרו שעת כיבוי." : "";
        }

        Schedule plan() {
            String days = once ? null : mask();
            LocalDate day = once ? date : null;
            return offOnly ? Schedule.offOnly(end, days, day) : Schedule.heating(start, end, days, day);
        }
    }

    // ---- Lifecycle, called by MainActivity ----

    void reset() {
        epoch++;
        list = null;
        reports = timers = null;
        listAt = logsAt = -1;
        stayOffConfirmed = false;
        listNote = logNote = feedback = "";
        draft = new Draft();
    }

    boolean editing() { return draft.editing != null || draft.oldOn != null; }

    void editingInterrupted() { feedback = "העריכה נסגרה כשהמסך נטען מחדש. פתחו שוב את התזמון כדי לערוך אותו."; }

    void opened(String screen) {
        if ("schedules".equals(screen) && (list == null || SystemClock.elapsedRealtime() - listAt > FRESH_MS)) load();
        if ("scheduleLogs".equals(screen) && logsAt < 0) loadLogs();
    }

    // ---- List ----

    void listPage() {
        LinearLayout body = ui.body;
        ui.heading(body, "תזמונים", 29);
        body.addView(ui.label("שעון ישראל", 14, UiActivity.MUTED, false, false));
        ui.gap(body, 8);
        if (!feedback.isEmpty() && !ui.demoMode()) ui.infoAt(body, "עדכון", feedback);
        if (ui.demoMode()) ui.infoAt(body, "מצב הדגמה", "הרשימה לא נטענת ואין כאן תזמונים מדומים או בקשות לשרת.");
        else if (!ui.phoneKeys.exists()) ui.infoAt(body, "אין פרטי חיבור", "כדי לראות תזמונים, הגדירו את החיבור ל־Tuya.");
        else if (list == null) ui.infoAt(body, "רשימת תזמונים", busy ? "טוען את הרשימה…" : listNote.isEmpty() ? "הרשימה עוד לא נטענה." : listNote);
        else {
            if (SystemClock.elapsedRealtime() - listAt > FRESH_MS) body.addView(ui.label("תוצאה קודמת · רעננו לבדיקה", 14, UiActivity.BROWN, true, false));
            if (list.partial) warn(body, "הרשימה חלקית", "יש ב־Tuya תזמון שהאפליקציה לא מצליחה לקרוא. אפשר לראות אותו ב־Smart Life.");
            if (returnsOnAfterOutage()) {
                warn(body, "אחרי הפסקת חשמל", AFTER_OUTAGE);
                Button stay = ui.button(STAY_OFF, 16, UiActivity.GREEN, UiActivity.WHITE, 0, 48, this::confirmStayOff);
                stay.setEnabled(!busy);
                fill(body, stay);
                ui.gap(body, 8);
            }
            if (list.rows.isEmpty() && !list.partial) ui.infoAt(body, "אין תזמונים", "אפשר ליצור תזמון חדש.");
            for (Schedule row : list.rows) card(body, row);
        }
        Button create = ui.button("תזמון חדש", 18, UiActivity.GREEN, UiActivity.WHITE, 0, 48, () -> open(new Draft()));
        create.setEnabled(!busy);
        fill(body, create);
        ui.gap(body, 8);
        if (!ui.demoMode() && ui.phoneKeys.exists()) {
            Button refresh = ui.button("רענון", 16, UiActivity.WHITE, UiActivity.GREEN, UiActivity.LINE, 48, this::load);
            refresh.setEnabled(!busy);
            fill(body, refresh);
            ui.gap(body, 6);
            fill(body, ui.button("יומן 24 שעות", 16, UiActivity.WHITE, UiActivity.GREEN, UiActivity.LINE, 48, () -> ui.go("scheduleLogs")));
            ui.gap(body, 8);
        }
        ui.infoAt(body, "איך זה עובד", HOW + "\n\n" + LIMITS);
        fill(body, ui.button("חזרה למצב המתג", 16, UiActivity.WHITE, UiActivity.GREEN, UiActivity.LINE, 48, () -> ui.go("cloud")));
    }

    /** The two switch settings that can restart heating after a power cut, without its countdown. */
    private boolean returnsOnAfterOutage() {
        return !stayOffConfirmed && ui.snapshot != null && ("on".equals(ui.snapshot.recovery) || "memory".equals(ui.snapshot.recovery));
    }

    private void card(LinearLayout body, Schedule row) {
        LinearLayout card = ui.box(UiActivity.WHITE, UiActivity.LINE, 8);
        body.addView(card);
        ui.gap(body, 7);
        LinearLayout top = ui.row();
        top.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(top);

        LinearLayout summary = ui.col();
        summary.setPadding(ui.d(6), ui.d(2), ui.d(6), ui.d(2));
        summary.setMinimumHeight(ui.d(48));
        summary.setBackground(ui.bg(UiActivity.SOFT, 11, 0));
        summary.setFocusable(true);
        top.addView(summary, new LinearLayout.LayoutParams(0, -2, 1));
        String state = row.enabled ? "פעיל" : "מושבת";
        summary.addView(ui.label(times(row), 25, UiActivity.INK, true, false));
        summary.addView(ui.label(kind(row) + " · " + state, 14, row.enabled ? UiActivity.GREEN : UiActivity.MUTED, true, false));
        summary.addView(ui.label(when(row), 13, UiActivity.MUTED, false, false));

        LinearLayout details = ui.col();
        details.setPadding(ui.d(6), ui.d(6), ui.d(6), ui.d(4));
        details.setVisibility(View.GONE);
        boolean canChange = row.editable && !busy && !ui.demoMode();
        // An old ON has no cutoff of its own. It can be stopped here but never switched back on.
        boolean canToggle = canChange && (row.enabled || !row.heats() || row.backedUp);
        if (canToggle) {
            Button toggle = ui.button(row.enabled ? "השבתה" : "הפעלה", 14, UiActivity.WHITE, UiActivity.GREEN, UiActivity.LINE, 48, () -> confirmToggle(row));
            toggle.setContentDescription((row.enabled ? "השבתת " : "הפעלת ") + kind(row) + " " + times(row));
            LinearLayout.LayoutParams side = new LinearLayout.LayoutParams(-2, -2);
            side.setMarginStart(ui.d(6));
            top.addView(toggle, side);
        }
        if (row.needsSeparateOff()) oldStart(card, row, canChange);
        else if (row.heats() && !row.backedUp) {
            ui.gap(card, 4);
            warn(card, "אין כיבוי גיבוי", "לתזמון הזה יש רק ספירה במתג. פתחו אותו לעריכה ושמרו מחדש כדי להוסיף כיבוי מהענן.");
        }
        if (row.backedUp) details.addView(ui.label("כיבוי גיבוי מהענן: " + clock(row.backupTime()), 15, UiActivity.MUTED, false, false));
        Instant next = row.enabled ? row.next(Instant.now()) : null;
        if (next != null) details.addView(ui.label("המועד הבא: " + moment(next), 15, UiActivity.MUTED, false, false));
        if (row.date != null && row.next(Instant.now()) == null) details.addView(ui.label("המועד עבר.", 15, UiActivity.MUTED, false, false));
        if (!row.editable) details.addView(ui.label("התזמון נוצר מחוץ לאפליקציה ואפשר לשנות אותו רק ב־Smart Life.", 15, UiActivity.MUTED, false, false));
        if (canChange && !row.needsSeparateOff()) {
            fill(details, ui.button("עריכה", 17, UiActivity.GREEN, UiActivity.WHITE, 0, 48, () -> {
                Draft edit = Draft.of(row);
                edit.editing = row;
                open(edit);
            }));
            ui.gap(details, 4);
        }
        if (canChange) fill(details, ui.button("מחיקה", 16, UiActivity.WHITE, UiActivity.RED, UiActivity.LINE, 48, () -> confirmDelete(row)));
        card.addView(details);

        String spoken = kind(row) + " " + times(row) + " · " + state + " · " + when(row);
        summary.setContentDescription(spoken + " · הצגת פרטים");
        summary.setOnClickListener(v -> {
            boolean show = details.getVisibility() != View.VISIBLE;
            details.setVisibility(show ? View.VISIBLE : View.GONE);
            summary.setContentDescription(spoken + (show ? " · הסתרת פרטים" : " · הצגת פרטים"));
        });
        for (int i = 0; i < summary.getChildCount(); i++) summary.getChildAt(i).setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    private void oldStart(LinearLayout card, Schedule on, boolean canChange) {
        Schedule off = ScheduleRules.oldPartner(on, list.rows);
        ui.gap(card, 4);
        warn(card, "תזמון בשיטה הישנה", off == null ?
            "ההדלקה הזאת תלויה בכיבוי נפרד. צרו במקומה תזמון חדש ומחקו אותה." :
            "הכיבוי ב־" + UiActivity.bidi(Schedule.time(off.start)) + " שמור בנפרד ועלול לא להגיע. המרה תאחד אותם לתזמון אחד.");
        if (off == null || !canChange) return;
        fill(card, ui.button("המרה לתזמון אחד", 16, UiActivity.GREEN, UiActivity.WHITE, 0, 48, () -> {
            Draft merged = Draft.of(on);
            merged.end = off.start;
            merged.oldOn = on;
            merged.oldOff = off;
            open(merged);
        }));
    }

    // ---- Form ----

    private void open(Draft next) {
        draft = next;
        ui.go("scheduleDraft");
    }

    void draftPage() {
        LinearLayout body = ui.body;
        ui.heading(body, draft.oldOn != null ? "המרה לתזמון אחד" : draft.editing != null ? "עריכת תזמון" : "תזמון חדש", 34);
        ui.gap(body, 10);
        if (ui.demoMode()) ui.infoAt(body, "מצב הדגמה", "אפשר לבדוק את הטופס. אין חיבור ל־Tuya ולא יישמר דבר.");
        LinearLayout form = ui.box(UiActivity.WHITE, UiActivity.LINE, 14);
        body.addView(form);
        if (!editing()) {
            option(form, "כיבוי בלבד", draft.offOnly, on -> draft.offOnly = on);
            option(form, "חד־פעמי", draft.once, on -> draft.once = on);
        }
        if (draft.once) pick(form, "תאריך", draft.date == null ? "בחירה" : UiActivity.bidi(draft.date.format(DATE)), this::chooseDate);
        else dayBoxes(form);
        if (!draft.offOnly) {
            ui.gap(form, 8);
            pick(form, "הדלקה", clock(draft.start), () -> chooseTime(true));
        }
        ui.gap(form, 8);
        pick(form, "כיבוי", clock(draft.end), () -> chooseTime(false));
        if (!draft.offOnly && draft.start != null && draft.end != null && draft.end.isAfter(draft.start)) {
            ui.gap(form, 8);
            Schedule plan = Schedule.heating(draft.start, draft.end, "1111111", null);
            form.addView(ui.label(length(plan) + " · כיבוי גיבוי ב־" + clock(plan.backupTime()), 17, UiActivity.GREEN, true, true));
        }
        ui.gap(body, 10);
        fill(body, ui.button(busy ? "שומר…" : "שמירה", 20, busy ? UiActivity.WHITE : UiActivity.GREEN, busy ? UiActivity.MUTED : UiActivity.WHITE,
            busy ? UiActivity.LINE : 0, 54, this::save));
        ui.gap(body, 10);
        ui.back("חזרה לתזמונים");
    }

    private interface Toggle { void set(boolean on); }

    private void option(LinearLayout form, String title, boolean on, Toggle change) {
        Switch view = new Switch(ui);
        view.setText(title);
        view.setTextSize(19);
        view.setTextColor(UiActivity.INK);
        view.setMinHeight(ui.d(48));
        view.setChecked(on);
        form.addView(view);
        view.setOnCheckedChangeListener((v, checked) -> {
            change.set(checked);
            ui.render();
        });
    }

    private void pick(LinearLayout form, String title, String value, Runnable choose) {
        ui.addButton(form, title + ": " + value, UiActivity.WHITE, UiActivity.GREEN, UiActivity.LINE, 48, choose);
    }

    private void dayBoxes(LinearLayout form) {
        ui.heading(form, "חוזר בכל שבוע", 19);
        LinearLayout row = null;
        for (int i = 0; i < 7; i++) {
            if (i % 2 == 0) {
                row = ui.row();
                form.addView(row);
            }
            final int day = i;
            CheckBox box = new CheckBox(ui);
            box.setText(Schedule.DAY_NAMES[i]);
            box.setTextSize(18);
            box.setTextColor(UiActivity.INK);
            box.setMinHeight(ui.d(48));
            box.setChecked(draft.days[i]);
            box.setOnCheckedChangeListener((v, checked) -> draft.days[day] = checked);
            row.addView(box, new LinearLayout.LayoutParams(0, -2, 1));
        }
        row.addView(new Space(ui), new LinearLayout.LayoutParams(0, ui.d(48), 1));
    }

    private void chooseDate() {
        LocalDate shown = draft.date == null ? LocalDate.now(Schedule.ISRAEL) : draft.date;
        DatePickerDialog dialog = new DatePickerDialog(ui, (v, year, month, day) -> {
            draft.date = LocalDate.of(year, month + 1, day);
            ui.render();
        }, shown.getYear(), shown.getMonthValue() - 1, shown.getDayOfMonth());
        dialog.setTitle("תאריך לפי שעון ישראל");
        dialog.show();
    }

    private void chooseTime(boolean start) {
        LocalTime value = start ? draft.start : draft.end;
        LocalTime shown = value == null ? LocalTime.now(Schedule.ISRAEL) : value;
        TimePickerDialog dialog = new TimePickerDialog(ui, (v, hour, minute) -> {
            if (start) draft.start = LocalTime.of(hour, minute);
            else draft.end = LocalTime.of(hour, minute);
            ui.render();
        }, shown.getHour(), shown.getMinute(), true);
        dialog.setTitle(start ? "שעת הדלקה" : "שעת כיבוי");
        dialog.show();
    }

    private void save() {
        String problem = blocker();
        if (problem.isEmpty()) problem = draft.missing();
        if (!problem.isEmpty()) {
            dialog("אי אפשר לשמור", problem);
            return;
        }
        Schedule plan = draft.plan();
        int minimum = ui.cooldownMinutes();
        Instant now = Instant.now();
        problem = plan.problem(now, minimum);
        if (problem.isEmpty() && plan.heats() && !Boolean.TRUE.equals(ui.startsTogether()))
            problem = ui.startsTogether() == null ? TRY_FIRST : NOT_TOGETHER;
        if (!problem.isEmpty()) {
            dialog("אי אפשר לשמור", problem);
            return;
        }
        Draft saving = draft;
        List<Schedule> known = list == null ? Collections.emptyList() : list.rows;
        Set<String> replaced = new HashSet<>();
        for (Schedule old : new Schedule[]{saving.editing, saving.oldOn, saving.oldOff}) if (old != null) replaced.add(old.id);
        boolean active = saving.editing == null || saving.editing.enabled;
        Schedule other = active ? ScheduleRules.conflict(plan, known, replaced, now) : null;
        if (other != null || active && plan.heats() && returnsOnAfterOutage()) {
            dialog("אי אפשר לשמור", other != null ? ScheduleService.conflictText(other) : ScheduleService.OUTAGE);
            return;
        }
        StringBuilder text = new StringBuilder(kind(plan) + " " + times(plan) + "\n" + when(plan));
        if (plan.heats()) text.append("\nכיבוי גיבוי מהענן: ").append(clock(plan.backupTime()));
        if (saving.editing != null && !saving.editing.enabled) text.append("\n\nהתזמון מושבת ויישאר מושבת.");
        if (saving.oldOn != null) text.append("\n\nהתזמון החדש יישמר קודם. רק אחרי שיאושר יימחקו ההדלקה והכיבוי הישנים.");
        for (String warning : ScheduleRules.warnings(plan, known, replaced, now)) text.append("\n\n").append(warning);
        confirm("לשמור את התזמון?", text.toString(), "שמירה", "התזמון נשמר ב־Tuya.", service ->
            saving.oldOn != null ? service.convert(saving.oldOn, saving.oldOff, plan, minimum) :
                service.save(saving.editing, plan, minimum));
    }

    // ---- Changes ----

    private void confirmToggle(Schedule row) {
        if (row.enabled) confirm("להשבית את התזמון?", kind(row) + " " + times(row) + "\n\nזה לא משנה את מצב המתג עכשיו.", "השבתה", "התזמון הושבת.",
            service -> service.setEnabled(row, false));
        else confirm("להפעיל את התזמון?", kind(row) + " " + times(row) + "\n" + when(row), "הפעלה", "התזמון הופעל.",
            service -> service.setEnabled(row, true));
    }

    private void confirmStayOff() {
        confirm("לשנות את הגדרת המתג?", "אחרי הפסקת חשמל המתג יישאר כבוי, עד ההדלקה הבאה שלכם או של תזמון. זה לא משנה את מצב המתג עכשיו.",
            "שינוי", "המתג אישר: הוא יישאר כבוי אחרי הפסקת חשמל.", service -> {
                Schedule.Listing latest = service.stayOff();
                stayOffConfirmed = true;
                return latest;
            });
    }

    private void confirmDelete(Schedule row) {
        confirm("למחוק את התזמון?", kind(row) + " " + times(row) + "\n" + when(row) + "\n\nהוא יימחק גם מ־Smart Life. זה לא משנה את מצב המתג עכשיו.",
            "מחיקה", "התזמון נמחק.", service -> service.delete(row));
    }

    private String blocker() {
        if (ui.demoMode()) return "מצב הדגמה פעיל. כדי לשמור ב־Tuya, כבו אותו בהגדרות.";
        if (!ui.phoneKeys.exists()) return "לא נשמרו פרטי חיבור. הגדירו את החיבור ל־Tuya לפני שמירת תזמון.";
        return busy || ui.cloudBusy || ui.secretBusy || OfflineMode.busy() ? "פעולה קודמת עדיין מתבצעת. המתינו לסיומה ונסו שוב." : "";
    }

    private void confirm(String title, String text, String yes, String done, Work work) {
        String problem = blocker();
        if (!problem.isEmpty()) {
            dialog("אי אפשר לשנות עכשיו", problem);
            return;
        }
        new AlertDialog.Builder(ui).setTitle(title).setMessage(text).setNegativeButton("ביטול", null)
            .setPositiveButton(yes, (d, w) -> change(done, work)).show();
    }

    private void change(String done, Work work) {
        if (!ui.resumed || !blocker().isEmpty() || !OfflineMode.beginRead(ui.prefs)) return;
        feedback = "";
        inBackground(session -> {
            Schedule.Listing latest = null;
            String failure = "";
            try {
                latest = work.run(new ScheduleService(session, Clock.systemUTC(), () -> Thread.sleep(1000)));
            } catch (Exception e) {
                failure = message(e);
                try { latest = session.list(); } catch (Exception ignored) { /* Shown as "not loaded". */ }
            }
            Schedule.Listing shown = latest;
            String problem = failure;
            return () -> {
                showList(shown, "");
                feedback = problem.isEmpty() ? done : problem;
                if ("scheduleDraft".equals(ui.screen)) ui.screen = "schedules";
                if (!problem.isEmpty()) dialog("השינוי לא הושלם", problem);
            };
        });
    }

    // ---- Loading ----

    private void load() {
        if (!canLoad(listAt)) return;
        feedback = "";
        inBackground(session -> {
            Schedule.Listing latest = session.list();
            return () -> showList(latest, "");
        });
    }

    private void loadLogs() {
        if (!canLoad(logsAt)) return;
        inBackground(session -> {
            long end = System.currentTimeMillis(), start = end - OperationLog.WINDOW_MS;
            OperationLog timerEvents = session.operationLog(start, end, OperationLog.TIMERS);
            OperationLog switchReports = session.operationLog(start, end, OperationLog.REPORTS);
            return () -> {
                timers = timerEvents;
                reports = switchReports;
                logNote = "";
                logsAt = SystemClock.elapsedRealtime();
            };
        });
    }

    private boolean canLoad(long last) {
        if (ui.demoMode() || !ui.phoneKeys.exists() || !ui.resumed) return false;
        if (last >= 0 && SystemClock.elapsedRealtime() - last < REPEAT_MS) return false;
        if (!blocker().isEmpty() || !OfflineMode.beginRead(ui.prefs)) {
            Toast.makeText(ui, "פעולה קודמת עדיין מתבצעת. אפשר לרענן בעוד רגע.", Toast.LENGTH_SHORT).show();
            return false;
        }
        return true;
    }

    private void showList(Schedule.Listing latest, String note) {
        list = latest;
        listNote = note;
        listAt = latest == null ? -1 : SystemClock.elapsedRealtime();
    }

    /** Runs on the network thread and returns what to do on the screen thread. */
    private interface Task { Runnable run(TuyaClient.Session session) throws Exception; }

    /** The caller has already taken the OfflineMode fence; it is released here. */
    private void inBackground(Task task) {
        busy = true;
        int started = epoch;
        ui.render();
        ui.cloudWorker.execute(() -> {
            TuyaClient.Keys keys = null;
            Runnable finish;
            try {
                keys = ui.phoneKeys.load();
                finish = task.run(ui.cloudClient.open(keys));
            } catch (Exception e) {
                String note = message(e);
                finish = () -> {
                    if ("scheduleLogs".equals(ui.screen)) logNote = note;
                    else showList(null, note);
                };
            } finally {
                if (keys != null) keys.clear();
                OfflineMode.endRead();
            }
            Runnable shown = finish;
            ui.handler.post(() -> {
                if (ui.isDestroyed()) return;
                busy = false;
                if (ui.demoMode() || started != epoch) return;
                shown.run();
                if (ui.screen.startsWith("schedule")) ui.render();
            });
        });
    }

    private static String message(Exception e) {
        if (e instanceof ScheduleService.Problem) return e.getMessage();
        if (e instanceof TuyaClient.TuyaError) return "Tuya לא אישרה את הבקשה (קוד " + ((TuyaClient.TuyaError) e).code + ").";
        return "לא התקבלה תשובה תקינה מ־Tuya. בדקו את החיבור ואת הרשימה לפני ניסיון נוסף.";
    }

    // ---- Log ----

    void logsPage() {
        LinearLayout body = ui.body;
        ui.heading(body, "יומן 24 שעות", 34);
        ui.gap(body, 10);
        if (ui.demoMode()) ui.infoAt(body, "מצב הדגמה", "היומן לא נקרא במצב הדגמה.");
        else {
            showLog("תזמונים שהופעלו", timers);
            showLog("דיווחי המתג", reports);
            body.addView(ui.label("דיווח המתג מראה מה המתג שלח לענן, לא מדידה של גוף החימום.", 14, UiActivity.MUTED, false, false));
            ui.gap(body, 8);
            Button refresh = ui.button("רענון", 18, UiActivity.WHITE, UiActivity.GREEN, UiActivity.LINE, 48, this::loadLogs);
            refresh.setEnabled(!busy);
            fill(body, refresh);
        }
        ui.back("חזרה לתזמונים");
    }

    private void showLog(String title, OperationLog log) {
        if (log == null) {
            ui.infoAt(ui.body, title, busy ? "טוען…" : logNote.isEmpty() ? "היומן עוד לא נטען." : logNote);
            return;
        }
        StringBuilder text = new StringBuilder();
        for (OperationLog.Entry entry : log.entries) {
            if (text.length() > 0) text.append('\n');
            text.append(moment(entry.at)).append(entry.on == null ? "" : entry.on ? " · דולק" : " · כבוי");
        }
        if (text.length() == 0) text.append("לא נמצאו אירועים.");
        if (log.truncated) text.append("\nמוצגים רק האירועים האחרונים.");
        ui.infoAt(ui.body, title, text.toString());
    }

    // ---- Words ----

    private static String kind(Schedule row) {
        return row.on == null ? "פקודה אחרת" : !row.on ? "כיבוי" : row.seconds == 0 ? "הדלקה" : "חימום " + length(row);
    }

    private static String length(Schedule row) {
        int minutes = row.seconds / 60;
        return minutes == 1 ? "דקה אחת" : minutes + " דקות";
    }

    private static boolean overnight(Schedule row) {
        return row.seconds > 0 && row.start.toSecondOfDay() + row.seconds >= Schedule.MAX_SECONDS;
    }

    private static String times(Schedule row) {
        String start = Schedule.time(row.start);
        return UiActivity.bidi(row.seconds == 0 ? start : start + "–" + Schedule.time(row.end()));
    }

    private static String when(Schedule row) {
        String night = overnight(row) ? " · הכיבוי למחרת" : "";
        if (row.date != null) return UiActivity.bidi(row.date.format(DATE)) + night;
        if ("1111111".equals(row.days)) return "כל יום" + night;
        StringJoiner days = new StringJoiner(" · ");
        for (int i = 0; i < 7; i++) if (row.days.charAt(i) == '1') days.add(SHORT_DAYS[i]);
        return days + night;
    }

    private static String clock(LocalTime time) { return time == null ? "בחירת שעה" : UiActivity.bidi(Schedule.time(time)); }

    private static String moment(Instant at) { return UiActivity.bidi(MOMENT.format(at)); }

    // ---- Small view helpers ----

    private void warn(LinearLayout target, String title, String text) {
        LinearLayout note = ui.box(UiActivity.AMBER, 0, 8);
        target.addView(note);
        note.addView(ui.label(title, 16, UiActivity.BROWN, true, false));
        note.addView(ui.label(text, 14, UiActivity.BROWN, false, false));
        ui.gap(target, 6);
    }

    private static void fill(LinearLayout target, View child) { target.addView(child, new LinearLayout.LayoutParams(-1, -2)); }

    private void dialog(String title, String text) {
        if (!ui.resumed || ui.isFinishing() || ui.isDestroyed()) return;
        new AlertDialog.Builder(ui).setTitle(title).setMessage(text).setPositiveButton("הבנתי", null).show();
    }
}
