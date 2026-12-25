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

    @Test public void createIsOneWriteAndTwoReads() throws Exception {
        Schedule.Listing list = service.save(null, MORNING, rows(), 4);
        assertEquals(Collections.singletonList("POST "), tuya.writes);
        assertEquals(1 + 2, tuya.reads); // rows() above, then the function list and the readback.
        assertTrue(MORNING.sameCommand(list.rows.get(0))); assertTrue(list.rows.get(0).enabled);
    }
    @Test public void editIsOneWriteAndKeepsTheRow() throws Exception {
        String id = tuya.add("x", "05:30", "1000000", true, 600, 1);
        Schedule.Listing list = service.save(rows().get(0), MORNING, rows(), 4);
        assertEquals(Collections.singletonList("PUT /groups/" + id), tuya.writes);
        assertTrue(MORNING.sameCommand(list.find(id)));
    }
    @Test public void editingADisabledRowLeavesItDisabled() throws Exception {
        String id = tuya.add("x", "05:30", "1000000", true, 600, 0);
        assertFalse(service.save(rows().get(0), MORNING, rows(), 4).find(id).enabled);
    }
    @Test public void droppedCountdownDisablesTheNewRow() throws Exception {
        tuya.dropsCountdown = true;
        assertTrue(refused(() -> service.save(null, MORNING, Collections.emptyList(), 4)).contains("הושבת"));
        assertFalse(rows().get(0).enabled);
    }
    @Test public void droppedCountdownDisablesTheEditedRow() throws Exception {
        tuya.add("x", "05:30", "1000000", true, 600, 1);
        tuya.dropsCountdown = true;
        assertTrue(refused(() -> service.save(rows().get(0), MORNING, rows(), 4)).contains("הושבת"));
        assertFalse(rows().get(0).enabled);
    }
    @Test public void lostCreateReplyIsSettledByTheListWithoutASecondCreate() throws Exception {
        tuya.loseReply.add("POST");
        assertTrue(MORNING.sameCommand(service.save(null, MORNING, rows(), 4).rows.get(0)));
        assertEquals(1, tuya.writes.size());
    }
    @Test public void lostCreateRequestSavesNothingAndSaysSo() throws Exception {
        tuya.loseRequest.add("POST");
        assertTrue(refused(() -> service.save(null, MORNING, rows(), 4)).contains("לא התקבל אישור"));
        assertEquals(1, tuya.writes.size()); assertTrue(rows().isEmpty());
        tuya.loseRequest.clear(); // Nothing is locked: the next attempt works.
        assertEquals(1, service.save(null, MORNING, rows(), 4).rows.size());
    }
    @Test public void lostEditRequestLeavesTheOldScheduleRunning() throws Exception {
        tuya.add("x", "05:30", "1000000", true, 600, 1);
        tuya.loseRequest.add("PUT");
        refused(() -> service.save(rows().get(0), MORNING, rows(), 4));
        assertEquals(1, tuya.writes.size()); assertTrue(rows().get(0).enabled); assertEquals(600, rows().get(0).seconds);
    }
    @Test public void switchWithoutCountdownNeverGetsAHeatingSchedule() throws Exception {
        tuya.countdown = "something_else";
        assertTrue(refused(() -> service.save(null, MORNING, rows(), 4)).contains("לא מציעה ספירה"));
        service.save(null, Schedule.offOnly(LocalTime.of(22, 0), "1111111", null), rows(), 4);
        assertEquals(1, tuya.writes.size());
    }
    @Test public void tooSoonIsRefusedBeforeAnyRequest() throws Exception {
        Schedule soon = Schedule.heating(LocalTime.of(5, 3), LocalTime.of(6, 0), "1111111", null);
        assertTrue(refused(() -> service.save(null, soon, Collections.emptyList(), 4)).contains("5 דקות"));
        assertEquals(0, tuya.reads); assertTrue(tuya.writes.isEmpty());
    }
    @Test public void heatingRowCanBeDisabledEnabledAndDeletedWhileTheSwitchIsOn() throws Exception {
        tuya.relay = true;
        tuya.add("x", "06:00", "1000000", true, 600, 1);
        assertFalse(service.setEnabled(rows().get(0), false).rows.get(0).enabled);
        assertTrue(service.setEnabled(rows().get(0), true).rows.get(0).enabled);
        assertTrue(service.delete(rows().get(0)).rows.isEmpty());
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
        Schedule.Listing list = service.convert(old.get(0), old.get(1), plan, old, 4);
        assertEquals(Arrays.asList("POST ", "DELETE /categories/scheduleCategory/groups/g1", "DELETE /categories/scheduleCategory/groups/g2"), tuya.writes);
        assertEquals(1, list.rows.size()); assertTrue(plan.sameCommand(list.rows.get(0)));
    }
    @Test public void conversionThatFailsToSaveKeepsTheOldPair() throws Exception {
        oldPair();
        tuya.dropsCountdown = true;
        List<Schedule> old = rows();
        refused(() -> service.convert(old.get(0), old.get(1), Schedule.heating(old.get(0).start, old.get(1).start, old.get(0).days, null), old, 4));
        assertEquals(3, rows().size());
        for (Schedule row : rows()) assertEquals(!row.name.startsWith("Boiler"), row.enabled);
    }
    @Test public void conversionWaitsUntilTheSwitchIsOff() throws Exception {
        oldPair();
        tuya.relay = true;
        List<Schedule> old = rows();
        refused(() -> service.convert(old.get(0), old.get(1), MORNING, old, 4));
        assertTrue(tuya.writes.isEmpty());
    }
}
