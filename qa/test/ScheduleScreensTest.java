package il.boiler.demo;

import android.app.*;
import android.content.SharedPreferences;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.time.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;
import static org.junit.Assert.*;

/** The schedule screens, driven by taps, over the real service and client and an in-memory Tuya. */
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 34, qualifiers = "he-rIL-w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ScheduleScreensTest {
    private static final String EVERY_DAY = "1111111", PAIR = "BY-0123456789a";
    private final FakeTuya tuya = new FakeTuya();
    private MainActivity a;

    private SharedPreferences prefs() { return RuntimeEnvironment.getApplication().getSharedPreferences("demo", 0); }

    private void start(boolean demo) {
        RuntimeEnvironment.getApplication().getApplicationInfo().flags |= android.content.pm.ApplicationInfo.FLAG_SUPPORTS_RTL;
        prefs().edit().putBoolean(OfflineMode.KEY, demo).apply();
        org.robolectric.android.controller.ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class);
        a = controller.get();
        a.setTheme(android.R.style.Theme_Material_Light_NoActionBar);
        controller.setup();
        a.cloudClient = tuya.client();
        a.phoneKeys = new PhoneKeys(a) {
            @Override boolean exists() { return true; }
            @Override TuyaClient.Keys load() { return TuyaClientTest.keys(TuyaClient.CONTROL_DEVICE); }
        };
    }

    private void openList() throws Exception {
        start(false);
        a.go("schedules");
        settle();
    }

    /** Lets the network thread finish and its answer reach the screen. */
    private void settle() throws Exception {
        a.cloudWorker.submit(() -> {}).get();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private void switchTakesBoth(boolean yes) { prefs().edit().putBoolean("start.together.v33", yes).apply(); }

    private View find(View v, String text) {
        if (v instanceof TextView && ((TextView) v).getText().toString().contains(text)) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            View found = find(((ViewGroup) v).getChildAt(i), text);
            if (found != null) return found;
        }
        return null;
    }

    private View find(String text) { return find(a.findViewById(android.R.id.content), text); }

    private View shown(String text) {
        View v = find(text);
        assertNotNull(text, v);
        return v;
    }

    /** Clicks the first control whose text starts with these words. */
    private void tap(String text) {
        Button control = button(a.findViewById(android.R.id.content), text);
        assertNotNull(text, control);
        control.performClick();
    }

    private Button button(View v, String text) {
        if (v instanceof Button && ((Button) v).getText().toString().startsWith(text)) return (Button) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            Button found = button(((ViewGroup) v).getChildAt(i), text);
            if (found != null) return found;
        }
        return null;
    }

    private void time(String button, int hour, int minute) {
        tap(button);
        TimePickerDialog picker = (TimePickerDialog) ShadowDialog.getLatestDialog();
        picker.updateTime(hour, minute);
        picker.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private AlertDialog dialog() { return (AlertDialog) ShadowDialog.getLatestDialog(); }

    private String dialogText() { return ((TextView) dialog().findViewById(android.R.id.message)).getText().toString(); }

    private void accept() throws Exception {
        dialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        settle();
    }

    private static String range(String from, String to) { return "\u2066" + from + "–" + to + "\u2069"; }

    private void capture(String name) throws Exception {
        View v = a.findViewById(android.R.id.content);
        int width = 720, height = 2000;
        v.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, width, height);
        File output = ScreenTest.screenshotOutput("boiler-v033-" + name + ".png");
        if (output == null) return;
        Bitmap b = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(b));
        try (FileOutputStream f = new FileOutputStream(output)) { assertTrue(b.compress(Bitmap.CompressFormat.PNG, 100, f)); }
    }

    @Test public void aHeatingScheduleIsOneCardWithBothTimes() throws Exception {
        tuya.heating("05:30", "0111110", 45 * 60, 1);
        openList();
        shown(range("05:30", "06:15"));
        shown("חימום 45 דקות · פעיל");
        shown("ב׳ · ג׳ · ד׳ · ה׳ · ו׳");
        assertEquals("One list and nothing else", 1, tuya.reads);
        assertTrue(tuya.writes.isEmpty());
        capture("list");
    }

    @Test public void anEmptyListInvitesTheFirstSchedule() throws Exception {
        openList();
        shown("אין תזמונים");
        shown("תזמון חדש");
        capture("empty");
    }

    @Test public void creatingFromTheFormSavesOneGroupWithBothCutoffs() throws Exception {
        switchTakesBoth(true);
        openList();
        tap("תזמון חדש");
        tap("ראשון");
        time("הדלקה: ", 5, 30);
        time("כיבוי: ", 6, 15);
        shown("45 דקות · כיבוי גיבוי ב־\u206606:17\u2069");
        capture("form");
        tap("שמירה");
        assertTrue(dialogText(), dialogText().contains("חימום 45 דקות"));
        assertTrue(dialogText(), dialogText().contains("כיבוי גיבוי מהענן: \u206606:17\u2069"));
        assertTrue("Nothing is sent before the confirmation", tuya.writes.isEmpty());
        accept();
        assertEquals(Collections.singletonList("POST "), tuya.writes);
        assertEquals(1, tuya.groups.size());
        assertEquals(2, tuya.groups.values().iterator().next().size());
        assertEquals(2, tuya.groups.values().iterator().next().get(0).getJSONArray("functions").length());
        assertEquals("schedules", a.screen);
        shown(range("05:30", "06:15"));
        shown("התזמון נשמר ב־Tuya.");
    }

    @Test public void heatingWaitsForAProvenStartButOffOnlyDoesNot() throws Exception {
        openList();
        tap("תזמון חדש");
        tap("ראשון");
        time("הדלקה: ", 5, 30);
        time("כיבוי: ", 6, 15);
        tap("שמירה");
        assertEquals(ScheduleScreens.TRY_FIRST, dialogText());
        dialog().dismiss();
        switchTakesBoth(false);
        tap("שמירה");
        assertEquals(ScheduleScreens.NOT_TOGETHER, dialogText());
        dialog().dismiss();
        assertTrue(tuya.writes.isEmpty());

        tap("כיבוי בלבד");
        assertNull(find("הדלקה: "));
        tap("שמירה");
        accept();
        assertEquals(Collections.singletonList("POST "), tuya.writes);
        shown("כיבוי · פעיל");
    }

    @Test public void theFormSaysWhatIsMissing() throws Exception {
        openList();
        tap("תזמון חדש");
        tap("שמירה");
        assertEquals("בחרו לפחות יום אחד.", dialogText());
        dialog().dismiss();
        tap("ראשון");
        tap("שמירה");
        assertEquals("בחרו שעת הדלקה.", dialogText());
        dialog().dismiss();
        time("הדלקה: ", 23, 30);
        tap("שמירה");
        assertEquals("בחרו שעת כיבוי.", dialogText());
        dialog().dismiss();
        time("כיבוי: ", 0, 15);
        tap("שמירה");
        assertTrue(dialogText(), dialogText().contains("באותו יום"));
        dialog().dismiss();
        tap("חד־פעמי");
        tap("שמירה");
        assertEquals("בחרו תאריך.", dialogText());
        assertTrue(tuya.writes.isEmpty());
    }

    @Test public void anOldPairIsMarkedAndConvertsToOneTimer() throws Exception {
        switchTakesBoth(true);
        tuya.add(PAIR + "-ON", "12:30", "0000010", true, 0, 1);
        tuya.add(PAIR + "-OFF", "15:30", "0000010", false, 0, 1);
        openList();
        shown("תזמון בשיטה הישנה");
        capture("old-pair");
        tap("המרה לתזמון אחד");
        shown("180 דקות");
        capture("convert");
        tap("שמירה");
        assertTrue(dialogText().contains("יישמר קודם"));
        accept();
        assertEquals(Arrays.asList("POST ", "DELETE", "DELETE"), Arrays.asList(tuya.writes.get(0), tuya.writes.get(1).split(" ")[0], tuya.writes.get(2).split(" ")[0]));
        assertEquals(3, tuya.writes.size());
        assertEquals(1, tuya.groups.size());
        shown(range("12:30", "15:30"));
        assertNull(find("תזמון בשיטה הישנה"));
    }

    @Test public void anOldStartCanBeStoppedButNotRestarted() throws Exception {
        tuya.add("Morning", "05:00", EVERY_DAY, true, 0, 0);
        openList();
        shown("צרו במקומה תזמון חדש");
        assertNull(find("הפעלה"));
        assertNull(find("המרה"));
        assertNull(find("עריכה"));
    }

    @Test public void togglingAsksFirstAndChangesOnlyThatRow() throws Exception {
        String id = tuya.heating("05:30", EVERY_DAY, 2700, 1);
        String other = tuya.heating("19:00", EVERY_DAY, 1800, 1);
        openList();
        tap("השבתה");
        assertTrue(tuya.writes.isEmpty());
        accept();
        assertEquals(Arrays.asList(0, 0), tuya.status(id));
        assertEquals(Arrays.asList(1, 1), tuya.status(other));
        shown("חימום 45 דקות · מושבת");
        shown("התזמון הושבת.");
    }

    @Test public void editingKeepsTheKindAndUpdatesInPlace() throws Exception {
        switchTakesBoth(true);
        String id = tuya.heating("05:30", EVERY_DAY, 2700, 1);
        openList();
        tap("עריכה");
        assertNull("The kind of a saved schedule is fixed", find("כיבוי בלבד"));
        time("כיבוי: ", 6, 30);
        tap("שמירה");
        accept();
        assertEquals(1, tuya.groups.size());
        assertEquals(3600, tuya.groups.get(id).get(0).getJSONArray("functions").getJSONObject(1).getInt("value"));
        shown(range("05:30", "06:30"));
    }

    @Test public void aFailedSaveIsShownAndTheListIsReadAgain() throws Exception {
        switchTakesBoth(true);
        tuya.dropsCountdown = true;
        openList();
        tap("תזמון חדש");
        tap("ראשון");
        time("הדלקה: ", 5, 30);
        time("כיבוי: ", 6, 15);
        tap("שמירה");
        accept();
        assertTrue(dialogText(), dialogText().contains("הושבת"));
        assertEquals(0, tuya.groups.values().iterator().next().get(0).getInt("status"));
        shown("הדלקה · מושבת");
    }

    @Test public void heatingIsBlockedUntilTheSwitchStaysOffAfterAnOutage() throws Exception {
        switchTakesBoth(true);
        tuya.outage = "memory";
        start(false);
        a.snapshot = new TuyaClient.Snapshot(false, 1, 1, 0, "memory");
        a.go("schedules");
        settle();
        shown(ScheduleScreens.AFTER_OUTAGE);
        capture("outage");
        tap("תזמון חדש");
        tap("ראשון");
        time("הדלקה: ", 5, 30);
        time("כיבוי: ", 6, 15);
        tap("שמירה");
        assertEquals(ScheduleService.OUTAGE, dialogText());
        dialog().dismiss();
        a.go("schedules");
        tap(ScheduleScreens.STAY_OFF);
        accept();
        assertEquals("off", tuya.outage);
        assertNull(find(ScheduleScreens.AFTER_OUTAGE));
        shown("המתג אישר");
    }

    @Test public void meetingWindowsAreRefusedInTheForm() throws Exception {
        switchTakesBoth(true);
        tuya.heating("06:16", EVERY_DAY, 1800, 1);
        openList();
        tap("תזמון חדש");
        tap("ראשון");
        time("הדלקה: ", 5, 30);
        time("כיבוי: ", 6, 15);
        tap("שמירה");
        assertTrue(dialogText(), dialogText().contains("נפגש"));
        assertTrue(tuya.writes.isEmpty());
    }

    @Test public void aScheduleThatLostItsBackupIsMarked() throws Exception {
        String id = tuya.heating("05:30", EVERY_DAY, 2700, 1);
        tuya.groups.get(id).remove(0);
        openList();
        shown("אין כיבוי גיבוי");
        shown("השבתה");
        capture("no-backup");
    }

    @Test public void demoNeverContactsTuya() throws Exception {
        start(true);
        a.go("schedules");
        settle();
        shown("אין כאן תזמונים מדומים");
        tap("תזמון חדש");
        tap("ראשון");
        time("הדלקה: ", 5, 30);
        time("כיבוי: ", 6, 15);
        tap("שמירה");
        assertTrue(dialogText().contains("מצב הדגמה"));
        assertEquals(0, tuya.reads);
        assertTrue(tuya.writes.isEmpty());
    }
}
