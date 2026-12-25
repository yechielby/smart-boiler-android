package il.boiler.demo;

import java.time.*;
import java.util.*;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(manifest = Config.NONE, sdk = 34)
public class ScheduleTest {
    /** Thursday, 05:00 in Israel. */
    private static final Instant NOW = Instant.parse("2027-01-21T03:00:00Z");
    private static LocalTime t(String time) { return LocalTime.parse(time); }
    private static Schedule heat(String start, String end, String days) { return Schedule.heating(t(start), t(end), days, null); }
    private static Schedule withId(Schedule s, String id, String name) {
        return new Schedule(id, name, s.start, s.days, s.date, s.on, s.seconds, true, true);
    }
    private static Schedule old(String id, String name, String time, String days, boolean on) {
        return new Schedule(id, name, t(time), days, null, on, 0, true, true);
    }
    private static Schedule parseOne(JSONArray functions) throws Exception {
        FakeTuya tuya = new FakeTuya();
        tuya.groups.put("g1", tuya.timer("x", "06:00", "1000000", "00000000", functions, 1));
        return tuya.open().list().rows.get(0);
    }
    private static JSONObject command(String code, Object value) throws Exception { return new JSONObject().put("code", code).put("value", value); }

    @Test public void oneTimerCarriesOnAndCutoff() throws Exception {
        JSONObject body = heat("06:00", "07:30", "1111100").json("countdown_1", NOW);
        assertEquals(1, body.getJSONArray("instruct").length());
        JSONArray commands = body.getJSONArray("instruct").getJSONObject(0).getJSONArray("functions");
        assertEquals("[{\"code\":\"switch\",\"value\":true},{\"code\":\"countdown_1\",\"value\":5400}]", commands.toString());
        assertEquals("1111100", body.getString("loops"));
        assertEquals("scheduleCategory", body.getString("category"));
    }
    @Test public void oneOffHasDateAndItsOwnSummerOffset() throws Exception {
        JSONObject body = Schedule.offOnly(t("12:00"), null, LocalDate.of(2027, 7, 2)).json("", NOW);
        assertEquals("+03:00", body.getString("time_zone"));
        assertEquals("0000000", body.getString("loops"));
        JSONObject task = body.getJSONArray("instruct").getJSONObject(0);
        assertEquals("20270702", task.getString("date"));
        assertEquals("[{\"code\":\"switch\",\"value\":false}]", task.getJSONArray("functions").toString());
        assertEquals("+02:00", heat("06:00", "07:00", "1111111").json("countdown_1", NOW).getString("time_zone"));
    }
    @Test public void windowMayCrossMidnight() {
        Schedule night = heat("23:30", "01:00", "0000100");
        assertEquals(5400, night.seconds);
        assertEquals(t("01:00"), night.end());
        assertEquals(Instant.parse("2027-01-21T21:30:00Z"), night.next(NOW));
    }
    @Test public void firstDigitIsSunday() {
        assertEquals(Instant.parse("2027-01-24T04:00:00Z"), heat("06:00", "07:00", "1000000").next(NOW));
    }
    @Test public void problemsAreExplained() {
        assertTrue(heat("06:00", "06:00", "1111111").problem(NOW, 4).contains("זהות"));
        assertTrue(heat("06:00", "06:03", "1111111").problem(NOW, 4).contains("קצר"));
        assertEquals("", heat("06:00", "06:04", "1111111").problem(NOW, 4));
        assertTrue(heat("05:04", "06:00", "1111111").problem(NOW, 4).contains("5 דקות"));
        assertEquals("", heat("05:05", "06:00", "1111111").problem(NOW, 4));
        assertTrue(Schedule.heating(t("04:00"), t("05:00"), null, LocalDate.of(2027, 1, 21)).problem(NOW, 4).contains("עבר"));
        assertTrue(Schedule.offOnly(t("02:30"), null, LocalDate.of(2027, 3, 26)).problem(NOW, 4).contains("מעבר שעון"));
    }
    @Test public void parsesNewOldAndUnknownCommands() throws Exception {
        Schedule paired = parseOne(new JSONArray().put(command("switch", true)).put(command("countdown", 3600)));
        assertEquals(3600, paired.seconds); assertTrue(paired.editable); assertFalse(paired.needsSeparateOff());
        assertTrue(parseOne(new JSONArray().put(command("switch_1", true))).needsSeparateOff());
        Schedule unknown = parseOne(new JSONArray().put(command("switch", true)).put(command("switch_2", true)));
        assertNull(unknown.on); assertFalse(unknown.editable);
    }
    @Test public void countdownBesideOffIsNeverShownAsPlainOff() throws Exception {
        assertNull(parseOne(new JSONArray().put(command("switch", false)).put(command("countdown_1", 60))).on);
        assertNull(parseOne(new JSONArray().put(command("countdown_1", 60))).on);
    }
    @Test public void unreadableRowsMarkTheListPartialAndDeletedOnesDoNot() throws Exception {
        FakeTuya tuya = new FakeTuya();
        tuya.add("a", "06:00", "1000000", true, 600, 1);
        tuya.add("gone", "07:00", "1000000", true, 600, 2);
        Schedule.Listing list = tuya.open().list();
        assertEquals(1, list.rows.size()); assertFalse(list.partial);
        tuya.groups.get("g1").put("time", "26:00");
        list = tuya.open().list();
        assertTrue(list.rows.isEmpty()); assertTrue(list.partial);
        try { Schedule.parse(new JSONObject()); fail(); } catch (java.io.IOException expected) { }
    }
    @Test public void overlapsWarnButTouchingWindowsAndOtherDaysDoNot() {
        List<Schedule> rows = Collections.singletonList(withId(heat("07:00", "10:00", "0000010"), "g1", "x"));
        Set<String> none = Collections.emptySet();
        assertEquals(1, ScheduleRules.warnings(heat("08:00", "09:00", "0000010"), rows, none, NOW).size());
        assertEquals(1, ScheduleRules.warnings(Schedule.offOnly(t("08:00"), "0000010", null), rows, none, NOW).size());
        assertEquals(1, ScheduleRules.warnings(heat("23:00", "08:00", "0000100"), rows, none, NOW).size());
        assertTrue(ScheduleRules.warnings(heat("10:00", "11:00", "0000010"), rows, none, NOW).isEmpty());
        assertTrue(ScheduleRules.warnings(heat("08:00", "09:00", "0000001"), rows, none, NOW).isEmpty());
        assertTrue(ScheduleRules.warnings(heat("08:00", "09:00", "0000010"), rows, Collections.singleton("g1"), NOW).isEmpty());
    }
    @Test public void farOneOffIsComparedWithWeeklyRows() {
        List<Schedule> weekly = Collections.singletonList(withId(heat("07:00", "10:00", "1111111"), "g1", "x"));
        Schedule later = Schedule.heating(t("08:00"), t("09:00"), null, LocalDate.of(2027, 5, 5));
        assertEquals(1, ScheduleRules.warnings(later, weekly, Collections.emptySet(), NOW).size());
        assertEquals(1, ScheduleRules.warnings(weekly.get(0), Collections.singletonList(withId(later, "g2", "y")), Collections.emptySet(), NOW).size());
    }
    @Test public void oldPairsAreRecognisedByNameNotByTime() {
        Schedule on = old("1", "BY-123456789ab-ON", "06:00", "1000000", true), off = old("2", "BY-123456789ab-OFF", "07:00", "1000000", false);
        Schedule stranger = old("3", "", "07:00", "1000000", false);
        assertSame(off, ScheduleRules.oldPartner(on, Arrays.asList(on, stranger, off)));
        assertNull(ScheduleRules.oldPartner(on, Arrays.asList(on, stranger)));
        assertTrue(ScheduleRules.isNeededOff(off, Arrays.asList(on, off)));
        assertFalse(ScheduleRules.isNeededOff(off, Arrays.asList(on, off, stranger)));
        assertFalse(ScheduleRules.isNeededOff(off, Arrays.asList(off, withId(heat("06:00", "08:00", "1000000"), "4", "x"))));
    }
    @Test public void logKeepsSwitchReportsApartFromTimerEvents() throws Exception {
        JSONArray rows = new JSONArray()
            .put(new JSONObject().put("event_id", 7).put("code", "switch").put("value", "false").put("event_from", "1").put("status", "1").put("event_time", 90))
            .put(new JSONObject().put("event_id", 7).put("code", "switch").put("value", "true").put("event_from", "4").put("status", "1").put("event_time", 83))
            .put(new JSONObject().put("event_id", 10).put("code", "switch_1").put("value", "true").put("event_time", 89));
        JSONObject reply = new JSONObject().put("result", new JSONObject().put("device_id", "Fixture1").put("has_next", true).put("logs", rows));
        OperationLog reports = OperationLog.parse(reply, "Fixture1", 7, 1, 100);
        assertEquals(1, reports.entries.size()); assertEquals(Boolean.FALSE, reports.entries.get(0).on); assertTrue(reports.truncated);
        assertNull(OperationLog.parse(reply, "Fixture1", 10, 1, 100).entries.get(0).on);
        try { OperationLog.parse(reply, "Other", 7, 1, 100); fail(); } catch (java.io.IOException expected) { }
    }
}
