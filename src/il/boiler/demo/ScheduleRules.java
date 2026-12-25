package il.boiler.demo;

import java.time.*;
import java.util.*;

/** Questions about how several schedules affect each other. No network and no screen code. */
final class ScheduleRules {
    private ScheduleRules() {}

    /**
     * The first heating window that runs into this one, or null. One window's cutoffs would stop the
     * other, so windows may not meet, backup OFF included.
     */
    static Schedule conflict(Schedule plan, List<Schedule> rows, Set<String> replaced, Instant now) {
        for (Schedule other : rows)
            if (plan.heats() && other.heats() && other.enabled && !replaced.contains(other.id) && meets(plan, other, now)) return other;
        return null;
    }

    /** What the person should know before saving. */
    static List<String> warnings(Schedule plan, List<Schedule> rows, Set<String> replaced, Instant now) {
        List<String> warnings = new ArrayList<>();
        for (Schedule other : rows) {
            if (!other.enabled || plan.heats() && other.heats() || replaced.contains(other.id) || !meets(plan, other, now)) continue;
            String at = "\u2066" + Schedule.time(other.start) + "\u2069";
            if (other.on == null) warnings.add("יש פקודה לא מוכרת בשעה " + at + " בזמן החימום.");
            else if (!other.heats()) warnings.add("הכיבוי הקיים ב־" + at + " יקטע את החימום.");
            else warnings.add("הכיבוי יקטע את החימום שמתחיל ב־" + at + ".");
        }
        return warnings;
    }

    private static boolean meets(Schedule plan, Schedule other, Instant now) {
        Instant anchor = other.date != null ? other.next(now) : plan.next(now);
        if (anchor == null) return false;
        Instant from = anchor.minus(Duration.ofDays(1)), until = anchor.plus(Duration.ofDays(8));
        List<Instant> others = other.starts(from, until);
        for (Instant a : plan.starts(from, until)) {
            for (Instant b : others) {
                if (!a.isAfter(b.plus(other.span())) && !b.isAfter(a.plus(plan.span()))) return true;
            }
        }
        return false;
    }

    /** The OFF row that version 0.32 or older saved together with this ON, or null. */
    static Schedule oldPartner(Schedule on, List<Schedule> rows) {
        if (!on.needsSeparateOff() || !on.name.matches("BY-[0-9a-f]{11}-ON")) return null;
        String name = on.name.substring(0, 14) + "-OFF";
        Schedule found = null;
        for (Schedule row : rows) {
            if (!row.name.equals(name) || !row.editable || row.heats()) continue;
            if (found != null) return null;
            found = row;
        }
        return found != null && Objects.equals(found.days, on.days) && Objects.equals(found.date, on.date) &&
            found.start.isAfter(on.start) ? found : null;
    }

    /** True when an active old-style ON relies on this OFF and has no other. */
    static boolean isNeededOff(Schedule off, List<Schedule> rows) {
        for (Schedule on : rows) {
            if (!on.enabled || !on.needsSeparateOff() || !cutsOff(off, on)) continue;
            boolean another = false;
            for (Schedule row : rows) another |= !row.id.equals(off.id) && cutsOff(row, on);
            if (!another) return true;
        }
        return false;
    }

    private static boolean cutsOff(Schedule off, Schedule on) {
        if (!off.enabled || !Boolean.FALSE.equals(off.on) || !off.start.isAfter(on.start)) return false;
        if (on.date != null) return off.fires(on.date);
        if (off.date != null) return false;
        for (int i = 0; i < 7; i++) if (on.days.charAt(i) == '1' && off.days.charAt(i) != '1') return false;
        return true;
    }
}
