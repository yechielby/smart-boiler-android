package il.boiler.demo;

import java.time.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(manifest = Config.NONE, sdk = 34)
public class ScheduleServiceTest {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2027-01-21T03:00:00Z"), ZoneOffset.UTC);
    private final FakeTuya tuya = new FakeTuya();
    private ScheduleService service;
    private static final Schedule MORNING = Schedule.heating(LocalTime.of(6, 0), LocalTime.of(7, 30), "1111100", null);

    @Before public void open() throws Exception { service = new ScheduleService(tuya.open(), CLOCK, () -> {}); }
    private List<Schedule> rows() throws Exception { return tuya.open().list().rows; }
    private interface Step { void run() throws Exception; }
    private static String refused(Step step) throws Exception {
        try { step.run(); } catch (ScheduleService.Problem e) { return e.getMessage(); }
        throw new AssertionError("Expected a refusal");
    }

    @Test public void createIsOneWriteBetweenTwoLists() throws Exception {
        Schedule.Listing list = service.save(null, MORNING, 4);
        assertEquals(Collections.singletonList("POST "), tuya.writes);
        assertEquals(4, tuya.reads); // Function list, list, switch state, and the list again.
        assertTrue(MORNING.sameCommand(list.rows.get(0))); assertTrue(list.rows.get(0).enabled);
    }
    @Test public void editIsOneWriteAndKeepsTheRow() throws Exception {
        String id = tuya.heating("05:30", "1000000", 600, 1);
        Schedule.Listing list = service.save(rows().get(0), MORNING, 4);
        assertEquals(Collections.singletonList("PUT /groups/" + id), tuya.writes);
        assertTrue(MORNING.sameCommand(list.find(id)));
    }
    @Test public void editingADisabledRowLeavesItDisabled() throws Exception {
        String id = tuya.heating("05:30", "1000000", 600, 0);
        assertFalse(service.save(rows().get(0), MORNING, 4).find(id).enabled);
    }
    @Test public void droppedCountdownDisablesTheNewRow() throws Exception {
        tuya.dropsCountdown = true;
        assertTrue(refused(() -> service.save(null, MORNING, 4)).contains("הושבת"));
        assertFalse(rows().get(0).enabled);
    }
    @Test public void droppedCountdownDisablesTheEditedRow() throws Exception {
        tuya.heating("05:30", "1000000", 600, 1);
        tuya.dropsCountdown = true;
        assertTrue(refused(() -> service.save(rows().get(0), MORNING, 4)).contains("הושבת"));
        assertFalse(rows().get(0).enabled);
    }
    @Test public void lostCreateReplyIsSettledByTheListWithoutASecondCreate() throws Exception {
        tuya.loseReply.add("POST");
        assertTrue(MORNING.sameCommand(service.save(null, MORNING, 4).rows.get(0)));
        assertEquals(1, tuya.writes.size());
    }
    @Test public void lostCreateRequestSavesNothingAndSaysSo() throws Exception {
        tuya.loseRequest.add("POST");
        assertTrue(refused(() -> service.save(null, MORNING, 4)).contains("לא התקבל אישור"));
        assertEquals(1, tuya.writes.size()); assertTrue(rows().isEmpty());
        tuya.loseRequest.clear(); // Nothing is locked: the next attempt works.
        assertEquals(1, service.save(null, MORNING, 4).rows.size());
    }
    @Test public void lostEditRequestLeavesTheOldScheduleRunning() throws Exception {
        tuya.heating("05:30", "1000000", 600, 1);
        tuya.loseRequest.add("PUT");
        refused(() -> service.save(rows().get(0), MORNING, 4));
        assertEquals(1, tuya.writes.size()); assertTrue(rows().get(0).enabled); assertEquals(600, rows().get(0).seconds);
    }
    @Test public void switchWithoutCountdownNeverGetsAHeatingSchedule() throws Exception {
        tuya.countdown = "something_else";
        assertTrue(refused(() -> service.save(null, MORNING, 4)).contains("לא מציעה ספירה"));
        service.save(null, Schedule.offOnly(LocalTime.of(22, 0), "1111111", null), 4);
        assertEquals(1, tuya.writes.size());
    }
    @Test public void tooSoonIsRefusedBeforeAnyRequest() throws Exception {
        Schedule soon = Schedule.heating(LocalTime.of(5, 3), LocalTime.of(6, 0), "1111111", null);
        assertTrue(refused(() -> service.save(null, soon, 4)).contains("5 דקות"));
        assertEquals(0, tuya.reads); assertTrue(tuya.writes.isEmpty());
    }
    @Test public void heatingRowCanBeDisabledEnabledAndDeletedWhileTheSwitchIsOn() throws Exception {
        tuya.relay = true;
        tuya.heating("06:00", "1000000", 600, 1);
        assertFalse(service.setEnabled(rows().get(0), false).rows.get(0).enabled);
        assertTrue(service.setEnabled(rows().get(0), true).rows.get(0).enabled);
        assertTrue(service.delete(rows().get(0)).rows.isEmpty());
    }

    @Test public void missingBackupDisablesTheWholeGroup() throws Exception {
        tuya.dropsBackup = true;
        assertTrue(refused(() -> service.save(null, MORNING, 4)).contains("הושבת"));
        assertFalse(rows().get(0).enabled);
        assertTrue(refused(() -> service.setEnabled(rows().get(0), true)).contains("כיבוי גיבוי"));
        tuya.dropsBackup = false;
        String id = tuya.heating("12:00", "0000010", 600, 1);
        tuya.dropsBackup = true;
        Schedule saved = tuya.open().list().find(id);
        refused(() -> service.save(saved, Schedule.heating(LocalTime.of(13, 0), LocalTime.of(14, 0), "0000010", null), 4));
        assertEquals(Collections.singletonList(0), tuya.status(id));
    }
    @Test public void disablingAndEnablingMoveBothCutoffsTogether() throws Exception {
        String id = tuya.heating("06:00", "1000000", 600, 1);
        service.setEnabled(rows().get(0), false);
        assertEquals(Arrays.asList(0, 0), tuya.status(id));
        service.setEnabled(rows().get(0), true);
        assertEquals(Arrays.asList(1, 1), tuya.status(id));
    }
    @Test public void heatingNeedsASwitchThatStaysOffAfterAnOutage() throws Exception {
        for (String setting : new String[]{"memory", "on", "last", "unknown"}) {
            tuya.outage = setting;
            assertEquals(ScheduleService.OUTAGE, refused(() -> service.save(null, MORNING, 4)));
        }
        tuya.heating("06:00", "1000000", 600, 0);
        assertEquals(ScheduleService.OUTAGE, refused(() -> service.setEnabled(rows().get(0), true)));
        assertTrue(tuya.writes.isEmpty());
        service.save(null, Schedule.offOnly(LocalTime.of(22, 0), "1111111", null), 4);
        assertEquals(1, tuya.writes.size());
        service.stayOff();
        assertEquals("off", tuya.outage);
        service.setEnabled(rows().get(0), true);
    }
    @Test public void outageChangeIsBelievedOnlyWhenTheSwitchReportsIt() throws Exception {
        tuya.outage = "memory";
        tuya.ignoresOutageChange = true;
        assertTrue(refused(() -> service.stayOff()).contains("לא אישר"));
        tuya.ignoresOutageChange = false;
        tuya.loseReply.add("POST");
        service.stayOff();
        assertEquals(2, tuya.writes.size());
    }
    @Test public void meetingWindowIsRefusedFromTheFreshList() throws Exception {
        tuya.heating("07:00", "1000000", 3600, 1);
        assertTrue(refused(() -> service.save(null, MORNING, 4)).contains("נפגש"));
        tuya.heating("07:10", "1000000", 600, 0);
        assertTrue(refused(() -> service.setEnabled(rows().get(1), true)).contains("נפגש"));
        assertTrue(tuya.writes.isEmpty());
    }
    @Test public void cutoffsAreNotTouchedWhileTheScheduleIsHeating() throws Exception {
        tuya.heating("04:30", "0000100", 3600, 1); // Now it is Thursday 05:00.
        tuya.relay = true;
        Schedule running = rows().get(0);
        refused(() -> service.delete(running));
        refused(() -> service.setEnabled(running, false));
        refused(() -> service.save(running, MORNING, 4));
        assertTrue(tuya.writes.isEmpty());
        tuya.relay = false; // It was switched off by hand.
        assertTrue(service.delete(running).rows.isEmpty());
    }

    private void oldPair() throws Exception {
        tuya.add("BY-123456789ab-ON", "06:00", "1000000", true, 0, 1);
        tuya.add("BY-123456789ab-OFF", "07:00", "1000000", false, 0, 1);
    }
    @Test public void neededOffCannotBeRemovedOrDisabled() throws Exception {
        oldPair();
        Schedule off = rows().get(1);
        assertTrue(refused(() -> service.delete(off)).contains("תלויה"));
        assertTrue(refused(() -> service.setEnabled(off, false)).contains("תלויה"));
        assertTrue(tuya.writes.isEmpty());
    }
    @Test public void offIsNotRemovedWhileTheSwitchReportsOn() throws Exception {
        tuya.add("x", "22:00", "1111111", false, 0, 1);
        tuya.relay = true;
        assertTrue(refused(() -> service.delete(rows().get(0))).contains("לא מדווח ככבוי"));
        assertTrue(tuya.writes.isEmpty());
    }
    @Test public void oldStartCanBeDisabledButNotEnabled() throws Exception {
        oldPair();
        assertFalse(service.setEnabled(rows().get(0), false).rows.get(0).enabled);
        assertTrue(refused(() -> service.setEnabled(rows().get(0), true)).contains("אין כיבוי משלה"));
    }
    @Test public void conversionSavesFirstThenRemovesOnThenOff() throws Exception {
        oldPair();
        List<Schedule> old = rows();
        Schedule plan = Schedule.heating(old.get(0).start, old.get(1).start, old.get(0).days, null);
        Schedule.Listing list = service.convert(old.get(0), old.get(1), plan, 4);
        assertEquals(Arrays.asList("POST ", "DELETE /categories/scheduleCategory/groups/g1", "DELETE /categories/scheduleCategory/groups/g2"), tuya.writes);
        assertEquals(1, list.rows.size()); assertTrue(plan.sameCommand(list.rows.get(0)));
    }
    @Test public void conversionThatFailsToSaveKeepsTheOldPair() throws Exception {
        oldPair();
        tuya.dropsCountdown = true;
        List<Schedule> old = rows();
        refused(() -> service.convert(old.get(0), old.get(1), Schedule.heating(old.get(0).start, old.get(1).start, old.get(0).days, null), 4));
        assertEquals(3, rows().size());
        for (Schedule row : rows()) assertEquals(!row.name.startsWith("Boiler"), row.enabled);
    }
    @Test public void conversionWaitsUntilTheSwitchIsOff() throws Exception {
        oldPair();
        tuya.relay = true;
        List<Schedule> old = rows();
        refused(() -> service.convert(old.get(0), old.get(1), MORNING, 4));
        assertTrue(tuya.writes.isEmpty());
    }
}
