package il.boiler.demo;

import java.io.IOException;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.*;
import org.json.*;

/**
 * One Tuya timer.
 *
 * A heating schedule is a single timer that carries two commands: switch ON, and a countdown in
 * seconds. The switch runs the countdown itself, so ON and its cutoff can't be separated, edited
 * out of order, or half-saved. A timer that only turns OFF has no countdown.
 *
 * Versions up to 0.32 stored ON and OFF as two timers. Those rows still parse: such an ON has
 * seconds==0 ({@link #needsSeparateOff()}).
 */
final class Schedule {
    static final ZoneId ISRAEL = ZoneId.of("Asia/Jerusalem");
    static final String CATEGORY = "scheduleCategory";
    static final int MAX_SECONDS = 86400;
    static final Duration LEAD = Duration.ofMinutes(5);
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
    final boolean enabled;
    /** False when the row can be shown but must not be changed from here. */
    final boolean editable;

    Schedule(String id, String name, LocalTime start, String days, LocalDate date, Boolean on, int seconds,
             boolean enabled, boolean editable) {
        this.id = id;
        this.name = name;
        this.start = start;
        this.days = days;
        this.date = date;
        this.on = on;
        this.seconds = seconds;
        this.enabled = enabled;
        this.editable = editable;
    }

    /** A heating window. An end at or before the start is on the following day. */
    static Schedule heating(LocalTime start, LocalTime end, String days, LocalDate date) {
        int seconds = Math.floorMod(end.toSecondOfDay() - start.toSecondOfDay(), MAX_SECONDS);
        return new Schedule("", "Boiler " + time(start) + " " + seconds / 60 + "m", start, days, date, true, seconds, true, true);
    }

    static Schedule offOnly(LocalTime at, String days, LocalDate date) {
        return new Schedule("", "Boiler OFF " + time(at), at, days, date, false, 0, true, true);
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
            if (seconds < minimumMinutes * 60) return "משך החימום קצר מ־" + minimumMinutes + " דקות. בחרו משך ארוך יותר.";
        }
        if (date != null && ISRAEL.getRules().getValidOffsets(date.atTime(start)).size() != 1)
            return "השעה הזאת לא קיימת או כפולה במעבר שעון. בחרו שעה אחרת.";
        Instant next = next(now);
        if (next == null) return "המועד שבחרתם כבר עבר.";
        if (next.isBefore(now.plus(LEAD))) return "נותרו פחות מ־5 דקות למועד הקרוב. Tuya עלולה לדלג עליו; בחרו שעה מאוחרת יותר.";
        return "";
    }

    /** The timer as Tuya should now report it. */
    boolean sameCommand(Schedule other) {
        return other != null && Objects.equals(on, other.on) && seconds == other.seconds && start.equals(other.start) &&
            Objects.equals(days, other.days) && Objects.equals(date, other.date);
    }

    JSONObject json(String countdownCode, Instant now) throws JSONException {
        JSONArray commands = new JSONArray().put(new JSONObject().put("code", "switch").put("value", on.booleanValue()));
        if (heats()) commands.put(new JSONObject().put("code", countdownCode).put("value", seconds));
        JSONObject task = new JSONObject().put("time", time(start)).put("functions", commands);
        if (date != null) task.put("date", DATE.format(date));
        Instant next = next(now);
        return new JSONObject().put("category", CATEGORY).put("alias_name", name)
            .put("loops", date == null ? days : "0000000").put("timezone_id", ISRAEL.getId())
            .put("time_zone", ISRAEL.getRules().getOffset(next == null ? now : next).getId())
            .put("instruct", new JSONArray().put(task));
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
                // Writes address a whole group, so only a group of one timer can be changed safely.
                boolean editable = ours && validId(id) && timers.length() == 1;
                for (int k = 0; k < timers.length(); k++) {
                    JSONObject timer = timers.optJSONObject(k);
                    if (timer != null && timer.optInt("status", -1) == 2) continue; // Deleted on Tuya.
                    Schedule row = timer == null ? null : row(id, timer, category.optInt("status", -1) == 1, editable);
                    if (row == null) partial = true;
                    else rows.add(row);
                }
            }
        }
        return new Listing(rows, partial);
    }

    static boolean validId(String id) {
        return id != null && id.matches("[A-Za-z0-9_-]{1,48}");
    }

    private static Schedule row(String id, JSONObject timer, boolean categoryOn, boolean editable) {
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
            known ? on : null, known ? seconds : 0, categoryOn && status == 1, editable && known && on != null);
    }
}
