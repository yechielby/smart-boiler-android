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
        return new Schedule(id, name, s.start, s.days, s.date, s.on, s.seconds, s.backedUp, true, true);
    }
    private static Schedule old(String id, String name, String time, String days, boolean on) {
        return new Schedule(id, name, t(time), days, null, on, 0, false, true, true);
    }
    private static Schedule parseOne(JSONArray functions) throws Exception {
        FakeTuya tuya = new FakeTuya();
        tuya.groups.put("g1", Collections.singletonList(tuya.timer("x", "06:00", "1000000", "00000000", functions, 1)));
        return tuya.open().list().rows.get(0);
    }
    private static JSONObject command(String code, Object value) throws Exception { return new JSONObject().put("code", code).put("value", value); }

    @Test public void oneGroupCarriesOnWithItsCountdownAndABackupOff() throws Exception {
        JSONObject body = heat("06:00", "07:30", "1111100").json("countdown_1", NOW);
        assertEquals(2, body.getJSONArray("instruct").length());
        assertEquals("{\"time\":\"07:32\",\"functions\":[{\"code\":\"switch\",\"value\":false}]}", body.getJSONArray("instruct").getJSONObject(1).toString());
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
        JSONArray dated = Schedule.heating(t("12:00"), t("13:00"), null, LocalDate.of(2027, 7, 2)).json("countdown_1", NOW).getJSONArray("instruct");
        assertEquals("20270702", dated.getJSONObject(0).getString("date")); assertEquals("20270702", dated.getJSONObject(1).getString("date"));
        assertEquals("+02:00", heat("06:00", "07:00", "1111111").json("countdown_1", NOW).getString("time_zone"));
    }
    @Test public void windowAndItsBackupStayInOneDay() {
        assertTrue(heat("23:30", "01:00", "1111111").problem(NOW, 4).contains("באותו יום"));
        assertTrue(heat("23:00", "23:58", "1111111").problem(NOW, 4).contains("באותו יום"));
        assertEquals("", heat("23:00", "23:57", "1111111").problem(NOW, 4));
    }
    @Test public void windowIsRunningUntilItsBackupHasPassed() {
        Schedule s = heat("05:00", "06:00", "0000100"); // NOW is Thursday 05:00.
        assertFalse(s.running(NOW.minusSeconds(1))); assertTrue(s.running(NOW));
        assertTrue(s.running(NOW.plusSeconds(3600 + 120))); assertFalse(s.running(NOW.plusSeconds(3600 + 121)));
    }
    @Test public void groupIsBackedUpOnlyWhenTheOffMatches() throws Exception {
        FakeTuya tuya = new FakeTuya();
        String id = tuya.heating("06:00", "1000000", 3600, 1);
        Schedule row = tuya.open().list().rows.get(0);
        assertEquals(1, tuya.open().list().rows.size());
        assertTrue(row.backedUp); assertTrue(row.editable); assertEquals(t("07:02"), row.backupTime());
        JSONObject off = tuya.groups.get(id).get(0);
        for (Object[] change : new Object[][]{{"status", 0, 1}, {"time", "06:30", "07:02"}, {"loops", "0100000", "1000000"}}) {
            off.put((String) change[0], change[1]);
            row = tuya.open().list().rows.get(0);
            assertFalse((String) change[0], row.backedUp); assertTrue(row.editable);
            off.put((String) change[0], change[2]);
        }
        assertTrue(tuya.open().list().rows.get(0).backedUp);
        off.put("status", 2); // The backup was deleted in Smart Life.
        assertFalse(tuya.open().list().rows.get(0).backedUp);
    }
    @Test public void otherGroupsOfSeveralTimersAreReadOnly() throws Exception {
        FakeTuya tuya = new FakeTuya();
        String id = tuya.heating("06:00", "1000000", 3600, 1);
        tuya.groups.get(id).add(tuya.timer("x", "09:00", "1000000", "00000000", new JSONArray().put(command("switch", true)), 1));
        Schedule.Listing list = tuya.open().list();
        assertEquals(3, list.rows.size());
        for (Schedule row : list.rows) assertFalse(row.editable);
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
        assertEquals(3600, paired.seconds); assertTrue(paired.editable); assertFalse(paired.backedUp); assertFalse(paired.needsSeparateOff());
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
        tuya.groups.get("g1").get(0).put("time", "26:00");
        list = tuya.open().list();
        assertTrue(list.rows.isEmpty()); assertTrue(list.partial);
        try { Schedule.parse(new JSONObject()); fail(); } catch (java.io.IOException expected) { }
    }
    private static boolean conflict(Schedule plan, Schedule row, String... replaced) {
        return ScheduleRules.conflict(plan, Collections.singletonList(row), new HashSet<>(Arrays.asList(replaced)), NOW) != null;
    }
    @Test public void heatingWindowsMayNotMeetIncludingTheBackup() {
        Schedule friday = withId(heat("07:00", "10:00", "0000010"), "g1", "x");
        assertTrue(conflict(heat("08:00", "09:00", "0000010"), friday));
        assertTrue(conflict(heat("10:00", "11:00", "0000010"), friday));
        assertTrue(conflict(heat("10:02", "11:00", "0000010"), friday));
        assertFalse(conflict(heat("10:03", "11:00", "0000010"), friday));
        assertTrue(conflict(heat("06:00", "06:58", "0000010"), friday));
        assertFalse(conflict(heat("06:00", "06:57", "0000010"), friday));
        assertFalse(conflict(heat("08:00", "09:00", "0000001"), friday));
        assertFalse(conflict(heat("08:00", "09:00", "0000010"), friday, "g1"));
    }
    @Test public void farOneOffIsComparedWithWeeklyRows() {
        Schedule weekly = withId(heat("07:00", "10:00", "1111111"), "g1", "x");
        Schedule later = Schedule.heating(t("08:00"), t("09:00"), null, LocalDate.of(2027, 5, 5));
        assertTrue(conflict(later, weekly)); assertTrue(conflict(weekly, withId(later, "g2", "y")));
    }
    @Test public void anOffInsideAWindowIsAWarning() {
        List<Schedule> heating = Collections.singletonList(withId(heat("07:00", "10:00", "0000010"), "g1", "x"));
        Schedule off = Schedule.offOnly(t("08:00"), "0000010", null);
        assertEquals(1, ScheduleRules.warnings(off, heating, Collections.emptySet(), NOW).size());
        assertEquals(1, ScheduleRules.warnings(heating.get(0), Collections.singletonList(withId(off, "g2", "y")), Collections.emptySet(), NOW).size());
        assertTrue(ScheduleRules.warnings(Schedule.offOnly(t("08:00"), "0000001", null), heating, Collections.emptySet(), NOW).isEmpty());
        assertFalse(conflict(off, heating.get(0)));
    }
    @Test public void oldPairsAreRecognisedByNameNotByTime() {
        Schedule on = old("1", "BY-123456789ab-ON", "06:00", "1000000", true), off = old("2", "BY-123456789ab-OFF", "07:00", "1000000", false);
        Schedule stranger = old("3", "", "07:00", "1000000", false);
        assertSame(off, ScheduleRules.oldPartner(on, Arrays.asList(on, stranger, off)));
        assertNull(ScheduleRules.oldPartner(on, Arrays.asList(on, stranger)));
        assertTrue(ScheduleRules.isNeededOff(off, Arrays.asList(on, off), NOW));
        assertFalse(ScheduleRules.isNeededOff(off, Arrays.asList(on, off, stranger), NOW));
        assertFalse(ScheduleRules.isNeededOff(off, Arrays.asList(off, withId(heat("06:00", "08:00", "1000000"), "4", "x")), NOW));
    }
    private static boolean needed(Schedule off, Schedule... others) {
        List<Schedule> rows = new ArrayList<>(Arrays.asList(others));
        rows.add(off);
        return ScheduleRules.isNeededOff(off, rows, NOW);
    }
    private static Schedule once(String id, String time, LocalDate day, boolean on) {
        return new Schedule(id, id, t(time), null, day, on, 0, false, true, true);
    }
    @Test public void neededOffIsTheFirstOneAfterAStart() {
        Schedule on = old("on", "", "06:00", "0000010", true), first = old("a", "", "07:00", "0000010", false), later = old("b", "", "09:00", "0000010", false);
        assertTrue(needed(first, on, later)); // Without it the boiler would heat two more hours.
        assertFalse(needed(later, on, first));
        assertFalse(needed(old("c", "", "05:00", "0000010", false), on, first));
        assertFalse(needed(first));
    }
    @Test public void neededOffCoversOneOffsRunningHeatingAndUnknownCommands() {
        LocalDate far = LocalDate.of(2027, 5, 5), today = LocalDate.of(2027, 1, 21);
        assertTrue(needed(once("off", "09:00", far, false), once("on", "08:00", far, true)));
        assertTrue(needed(old("off", "", "09:00", "1111111", false), once("on", "08:00", far, true)));
        assertTrue(needed(once("off", "09:00", far, false), old("on", "", "08:00", "1111111", true)));
        assertTrue(needed(once("off", "05:30", today, false), once("on", "04:30", today, true))); // Already heating.
        assertFalse(needed(once("off", "04:45", today, false), once("on", "04:30", today, true))); // Already over.
        Schedule unknown = new Schedule("u", "", t("06:00"), "1111111", null, null, 0, false, true, false);
        assertTrue(needed(old("off", "", "07:00", "1111111", false), unknown));
        Schedule countdownOnly = new Schedule("c", "", t("06:00"), "1111111", null, true, 600, false, true, true);
        assertTrue(needed(old("off", "", "07:00", "1111111", false), countdownOnly));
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
