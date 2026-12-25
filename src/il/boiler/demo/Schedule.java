package il.boiler.demo;

import java.io.IOException;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.*;
import org.json.*;

/**
 * One Tuya timer group.
 *
 * A heating schedule never turns ON without two independent cutoffs, saved together in one group:
 * 1. The ON task also carries a countdown, which the switch runs by itself, even offline.
 * 2. A second task sends a plain OFF from the cloud, {@link #BACKUP} after the countdown ends.
 * Tuya creates, changes, disables and deletes a group as a whole, so the cutoffs can't be left behind.
 * The backup must come after the countdown: an earlier OFF would leave the countdown running.
 *
 * Versions up to 0.32 stored ON and OFF as two groups. Those rows still parse: such an ON has
 * seconds==0 ({@link #needsSeparateOff()}).
 */
final class Schedule {
    static final ZoneId ISRAEL = ZoneId.of("Asia/Jerusalem");
    static final String CATEGORY = "scheduleCategory";
    static final int MAX_SECONDS = 86400;
    static final Duration LEAD = Duration.ofMinutes(5);
    static final Duration BACKUP = Duration.ofMinutes(2);
    static final String[] DAY_NAMES = {"ראשון", "שני", "שלישי", "רביעי", "חמישי", "שישי", "שבת"};
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.US);
    private static final DateTimeFormatter DATE =
        DateTimeFormatter.ofPattern("uuuuMMdd", Locale.US).withResolverStyle(ResolverStyle.STRICT);

    /** Group ID on Tuya; empty for a schedule that was not saved yet. */
    final String id;
    final String name;
    final LocalTime start;
    /** Seven digits, Sunday first. Null for a one-off. */
    final String days;
    /** Null for a weekly schedule. */
    final LocalDate date;
    /** True heats, false only turns off, null is a command this app doesn't know. */
    final Boolean on;
    final int seconds;
    /** Whether the group also holds the matching backup OFF. */
    final boolean backedUp;
    final boolean enabled;
    /** False when the row can be shown but must not be changed from here. */
    final boolean editable;

    Schedule(String id, String name, LocalTime start, String days, LocalDate date, Boolean on, int seconds,
             boolean backedUp, boolean enabled, boolean editable) {
        this.id = id;
        this.name = name;
        this.start = start;
        this.days = days;
        this.date = date;
        this.on = on;
        this.seconds = seconds;
        this.backedUp = backedUp;
        this.enabled = enabled;
        this.editable = editable;
    }

    /** A heating window, with its backup OFF. {@link #problem} refuses one that passes midnight. */
    static Schedule heating(LocalTime start, LocalTime end, String days, LocalDate date) {
        int seconds = Math.floorMod(end.toSecondOfDay() - start.toSecondOfDay(), MAX_SECONDS);
        return new Schedule("", "Boiler " + time(start) + " " + seconds / 60 + "m", start, days, date, true, seconds, true, true, true);
    }

    static Schedule offOnly(LocalTime at, String days, LocalDate date) {
        return new Schedule("", "Boiler OFF " + time(at), at, days, date, false, 0, false, true, true);
    }

    static String time(LocalTime value) {
        return TIME.format(value);
    }

    boolean heats() {
        return Boolean.TRUE.equals(on);
    }

    boolean needsSeparateOff() {
        return heats() && seconds == 0;
    }

    LocalTime end() {
        return start.plusSeconds(seconds);
    }

    LocalTime backupTime() {
        return end().plus(BACKUP);
    }

    /** From the start until the last cutoff of this schedule has passed. */
    Duration span() {
        return heats() ? BACKUP.plusSeconds(seconds) : Duration.ZERO;
    }

    /** Whether its cutoffs may be needed right now. */
    boolean running(Instant now) {
        return enabled && heats() && !starts(now.minus(span()), now.plusMillis(1)).isEmpty();
    }

    boolean fires(LocalDate day) {
        return date != null ? date.equals(day) : days.charAt(day.getDayOfWeek().getValue() % 7) == '1';
    }

    private Instant at(LocalDate day) {
        return day.atTime(start).atZone(ISRAEL).toInstant();
    }

    /** Every start in [from, until). */
    List<Instant> starts(Instant from, Instant until) {
        List<Instant> found = new ArrayList<>();
        LocalDate last = until.atZone(ISRAEL).toLocalDate();
        for (LocalDate day = from.atZone(ISRAEL).toLocalDate(); !day.isAfter(last); day = day.plusDays(1)) {
            if (!fires(day)) continue;
            Instant start = at(day);
            if (!start.isBefore(from) && start.isBefore(until)) found.add(start);
        }
        return found;
    }

    /** The next start, or null when a one-off is over. */
    Instant next(Instant now) {
        if (date != null) return at(date).isAfter(now) ? at(date) : null;
        List<Instant> week = starts(now.plusMillis(1), now.plus(Duration.ofDays(8)));
        return week.isEmpty() ? null : week.get(0);
    }

    /** The first reason this can't be saved, or an empty string. */
    String problem(Instant now, int minimumMinutes) {
        if (heats()) {
            if (seconds == 0) return "שעת ההדלקה ושעת הכיבוי זהות. בחרו שעות שונות.";
            if (start.toSecondOfDay() + span().getSeconds() >= MAX_SECONDS)
                return "הכיבוי צריך להיות אחרי ההדלקה, באותו יום, ולא יאוחר מ־\u206623:57\u2069.";
            if (seconds < minimumMinutes * 60) return "משך החימום קצר מ־" + minimumMinutes + " דקות. בחרו משך ארוך יותר.";
        }
        if (date != null && (ISRAEL.getRules().getValidOffsets(date.atTime(start)).size() != 1 ||
            !date.atTime(start).atZone(ISRAEL).plus(span()).toLocalTime().equals(start.plus(span()))))
            return "השעה הזאת לא קיימת או כפולה במעבר שעון. בחרו שעה אחרת.";
        Instant next = next(now);
        if (next == null) return "המועד שבחרתם כבר עבר.";
        if (next.isBefore(now.plus(LEAD))) return "נותרו פחות מ־5 דקות למועד הקרוב. Tuya עלולה לדלג עליו; בחרו שעה מאוחרת יותר.";
        return "";
    }

    /** Whether Tuya now reports exactly this plan, with its backup. */
    boolean sameCommand(Schedule other) {
        return other != null && Objects.equals(on, other.on) && seconds == other.seconds && backedUp == other.backedUp && start.equals(other.start) &&
            Objects.equals(days, other.days) && Objects.equals(date, other.date);
    }

    JSONObject json(String countdownCode, Instant now) throws JSONException {
        JSONArray commands = new JSONArray().put(new JSONObject().put("code", "switch").put("value", on.booleanValue()));
        if (heats()) commands.put(new JSONObject().put("code", countdownCode).put("value", seconds));
        JSONArray tasks = new JSONArray().put(task(start, commands));
        if (heats()) tasks.put(task(backupTime(), new JSONArray().put(new JSONObject().put("code", "switch").put("value", false))));
        Instant next = next(now);
        return new JSONObject().put("category", CATEGORY).put("alias_name", name)
            .put("loops", date == null ? days : "0000000").put("timezone_id", ISRAEL.getId())
            .put("time_zone", ISRAEL.getRules().getOffset(next == null ? now : next).getId())
            .put("instruct", tasks);
    }

    private JSONObject task(LocalTime at, JSONArray commands) throws JSONException {
        JSONObject task = new JSONObject().put("time", time(at)).put("functions", commands);
        return date == null ? task : task.put("date", DATE.format(date));
    }

    /** Tuya's answer: the rows, and whether something in it couldn't be read. */
    static final class Listing {
        final List<Schedule> rows;
        final boolean partial;

        Listing(List<Schedule> rows, boolean partial) {
            List<Schedule> sorted = new ArrayList<>(rows);
            sorted.sort(Comparator.comparing((Schedule s) -> s.start));
            this.rows = Collections.unmodifiableList(sorted);
            this.partial = partial;
        }

        Schedule find(String id) {
            for (Schedule row : rows) if (row.editable && row.id.equals(id)) return row;
            return null;
        }
    }

    static Listing parse(JSONObject response) throws IOException {
        JSONArray categories = response.optJSONArray("result");
        if (categories == null) throw new IOException("Invalid timer list");
        List<Schedule> rows = new ArrayList<>();
        boolean partial = false;
        for (int i = 0; i < categories.length(); i++) {
            JSONObject entry = categories.optJSONObject(i);
            JSONObject category = entry == null ? null : entry.optJSONObject("category");
            JSONArray groups = entry == null ? null : entry.optJSONArray("groups");
            if (category == null || groups == null) {
                partial = true;
                continue;
            }
            boolean ours = CATEGORY.equals(category.optString("category")) && category.optInt("status", -1) == 1;
            for (int j = 0; j < groups.length(); j++) {
                JSONObject group = groups.optJSONObject(j);
                JSONArray timers = group == null ? null : group.optJSONArray("timers");
                if (timers == null) {
                    partial = true;
                    continue;
                }
                String id = group.optString("id");
                List<Schedule> found = new ArrayList<>();
                boolean readable = true;
                for (int k = 0; k < timers.length(); k++) {
                    JSONObject timer = timers.optJSONObject(k);
                    if (timer != null && timer.optInt("status", -1) == 2) continue; // Deleted on Tuya.
                    Schedule row = timer == null ? null : row(id, timer, category.optInt("status", -1) == 1);
                    if (row == null) readable = false;
                    else found.add(row);
                }
                Schedule heating = withBackup(found);
                // Writes address a whole group, so a group is changed only when it is understood as one schedule.
                boolean editable = ours && validId(id) && readable && (heating != null || found.size() == 1);
                partial |= !readable;
                if (heating != null) rows.add(heating.editable(editable));
                else for (Schedule row : found) rows.add(row.editable(editable && row.on != null));
            }
        }
        return new Listing(rows, partial);
    }

    /** A start with a countdown and one OFF are a single schedule, or null when the group is something else. */
    private static Schedule withBackup(List<Schedule> group) {
        if (group.size() != 2) return null;
        Schedule on = group.get(group.get(0).heats() ? 0 : 1), off = group.get(group.get(0).heats() ? 1 : 0);
        // Our own group whose countdown was not saved is still one schedule, so it can be stopped and removed.
        boolean ours = on.seconds > 0 || on.name.startsWith("Boiler ");
        if (!on.heats() || !ours || !Boolean.FALSE.equals(off.on)) return null;
        // Smart Life can change one of the two. Such a schedule is shown as missing its backup.
        boolean backedUp = on.seconds > 0 && on.start.toSecondOfDay() + on.span().getSeconds() < MAX_SECONDS && off.start.equals(on.backupTime()) &&
            off.enabled == on.enabled && Objects.equals(off.days, on.days) && Objects.equals(off.date, on.date);
        return new Schedule(on.id, on.name, on.start, on.days, on.date, true, on.seconds, backedUp, on.enabled, false);
    }

    private Schedule editable(boolean value) {
        return new Schedule(id, name, start, days, date, on, seconds, backedUp, enabled, value);
    }

    static boolean validId(String id) {
        return id != null && id.matches("[A-Za-z0-9_-]{1,48}");
    }

    private static Schedule row(String id, JSONObject timer, boolean categoryOn) {
        int status = timer.optInt("status", -1);
        if (status != 0 && status != 1 || !ISRAEL.getId().equals(timer.optString("timezone_id"))) return null;
        LocalTime start;
        LocalDate date = null;
        String days = timer.optString("loops");
        try {
            start = LocalTime.parse(timer.optString("time"), TIME);
            if ("0000000".equals(days)) {
                date = LocalDate.parse(timer.optString("date"), DATE);
                days = null;
            } else if (!days.matches("[01]{7}")) return null;
        } catch (DateTimeException e) {
            return null;
        }
        Boolean on = null;
        int seconds = 0;
        boolean known = true;
        JSONArray commands = timer.optJSONArray("functions");
        for (int i = 0; commands != null && i < commands.length(); i++) {
            JSONObject command = commands.optJSONObject(i);
            String code = command == null ? "" : command.optString("code");
            Object value = command == null ? null : command.opt("value");
            if (("switch".equals(code) || "switch_1".equals(code)) && value instanceof Boolean) on = (Boolean) value;
            else if (("countdown".equals(code) || "countdown_1".equals(code)) && value instanceof Number) seconds = ((Number) value).intValue();
            else known = false;
        }
        // A countdown next to OFF would turn the switch back ON when it ends. Show it, never treat it as a plain OFF.
        if (seconds < 0 || seconds > MAX_SECONDS || seconds > 0 && !Boolean.TRUE.equals(on)) known = false;
        String name = timer.optString("alias_name").replaceAll("[\\p{Cc}\\p{Cf}]", "").trim();
        return new Schedule(id, name.length() > 75 ? name.substring(0, 75) : name, start, days, date,
            known ? on : null, known ? seconds : 0, false, categoryOn && status == 1, false);
    }
}
