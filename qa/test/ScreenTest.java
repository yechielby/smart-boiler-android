package il.boiler.demo;

import android.app.*;
import android.content.SharedPreferences;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import java.io.*;
import java.time.Duration;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(manifest=Config.NONE,sdk=34,qualifiers="he-rIL-w360dp-h800dp-xhdpi") @GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ScreenTest {
    private ActivityController<MainActivity> c;
    private MainActivity a;
    private SharedPreferences prefs(){return RuntimeEnvironment.getApplication().getSharedPreferences("demo",0);}
    private void start(boolean demo){
        RuntimeEnvironment.getApplication().getApplicationInfo().flags|=android.content.pm.ApplicationInfo.FLAG_SUPPORTS_RTL;
        prefs().edit().putBoolean(OfflineMode.KEY,demo).apply();
        c=Robolectric.buildActivity(MainActivity.class);a=c.get();a.setTheme(android.R.style.Theme_Material_Light_NoActionBar);c.setup();
    }
    private View root(){return a.findViewById(android.R.id.content);}
    private View find(View v,String text){
        if(v instanceof TextView&&text.contentEquals(((TextView)v).getText()))return v;
        if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){View match=find(((ViewGroup)v).getChildAt(i),text);if(match!=null)return match;}
        return null;
    }
    private View match(String text){View v=find(root(),text);assertNotNull(text,v);return v;}
    private View described(View v,String text){
        if(text.contentEquals(v.getContentDescription()==null?"":v.getContentDescription()))return v;
        if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){View result=described(((ViewGroup)v).getChildAt(i),text);if(result!=null)return result;}
        return null;
    }
    private View named(String text){View v=described(root(),text);assertNotNull(text,v);return v;}
    private void expandSchedule(String hhmm){View time=match("\u2066"+hhmm+"\u2069");assertTrue(((View)time.getParent()).performClick());}
    private void tap(String text){assertTrue(match(text).performClick());}
    private void absent(String text){assertNull(text,find(root(),text));}
    private void at(long sec){Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(sec));}
    private void redraw()throws Exception{java.lang.reflect.Method m=MainActivity.class.getDeclaredMethod("render");m.setAccessible(true);m.invoke(a);}
    private void refresh()throws Exception{java.lang.reflect.Method m=MainActivity.class.getDeclaredMethod("refreshCloud");m.setAccessible(true);m.invoke(a);}
    private java.lang.reflect.Field field(String id)throws Exception{java.lang.reflect.Field f=MainActivity.class.getDeclaredField(id);f.setAccessible(true);return f;}
    private void scheduleFixture(ScheduleBook book)throws Exception{
        field("scheduleBook").set(a,book);field("scheduleFetched").setLong(a,SystemClock.elapsedRealtime());
        ScheduleHistory history=new ScheduleHistory(a.getNoBackupFilesDir());new ScheduleEvidence().save(history);
        VerifiedScheduleWriter.rememberRead(history,book);
    }
    private void captureScheduleDialog(String file,AlertDialog dialog)throws Exception{
        File output=screenshotOutput("boiler-v031-"+file+".png");if(output==null)return;
        View v=dialog.getWindow().getDecorView();int w=680,limit=1280,badge=60;
        v.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(limit,View.MeasureSpec.AT_MOST));
        int h=v.getMeasuredHeight();assertTrue(h>0&&h<=limit);v.layout(0,0,w,h);
        Bitmap b=Bitmap.createBitmap(w,h+badge,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(b);canvas.drawColor(0xfff4f1e9);
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setColor(0xffffeac1);canvas.drawRect(0,0,w,badge,p);
        TextView label=new TextView(a);label.setText("תצוגת בדיקה · לא נשלחה בקשה לשרת");label.setTextSize(15);label.setTextColor(0xff664020);label.setGravity(Gravity.CENTER);
        label.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(badge,View.MeasureSpec.EXACTLY));label.layout(0,0,w,badge);label.draw(canvas);
        canvas.translate(0,badge);v.draw(canvas);
        try(FileOutputStream out=new FileOutputStream(output)){assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,out));}
    }
    private void capture(String name,int width)throws Exception{
        boolean mock=name.endsWith("-mock");int h=name.startsWith("display-")?1970:mock?1750:name.equals("duration-idle")||name.equals("duration-max")?1780:1600, badge=mock?64:0;
        capture(name,width,h,badge);
    }
    private void capture(String name,int width,int h,int badge)throws Exception{
        View v=root();v.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));v.layout(0,0,width,h);
        File output=screenshotOutput("boiler-v030-"+name+".png");if(output==null)return;
        Bitmap b=Bitmap.createBitmap(width,h+badge,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(b);
        if(badge>0){Paint mark=new Paint(Paint.ANTI_ALIAS_FLAG);mark.setColor(0xffffeac1);canvas.drawRect(0,0,width,badge,mark);
            TextView banner=new TextView(a);banner.setText("תצוגת בדיקה · לא נשלחה בקשה לשרת");banner.setTextSize(15/Math.max(1f,a.getResources().getConfiguration().fontScale));banner.setTextColor(0xff664020);banner.setGravity(Gravity.CENTER);banner.setTextDirection(View.TEXT_DIRECTION_RTL);
            banner.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(badge,View.MeasureSpec.EXACTLY));banner.layout(0,0,width,badge);banner.draw(canvas);canvas.translate(0,badge);}
        v.draw(canvas);
        try(FileOutputStream f=new FileOutputStream(output)){assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,f));}
    }
    static File screenshotOutput(String file)throws IOException{
        String path=System.getProperty("boiler.screenshots.dir","");if(path.isBlank())return null;
        File folder=new File(path);if(!folder.isDirectory()&&!folder.mkdirs()&&!folder.isDirectory())throw new IOException("Cannot create screenshot directory: "+path);
        return new File(folder,file);
    }
    private void synthetic(Boolean state,long age,long timer)throws Exception{
        long t=java.time.Instant.parse("2030-01-15T12:00:00Z").toEpochMilli();field("snapshot").set(a,new TuyaClient.Snapshot(state,t,t+age,timer,t,timer/1000,"synthetic"));
        field("fetchedElapsed").setLong(a,SystemClock.elapsedRealtime());redraw();
    }
    private Rect fullyVisible(View v){
        Rect r=new Rect();assertTrue(v.getGlobalVisibleRect(r));assertEquals(v.getWidth(),r.width());assertEquals(v.getHeight(),r.height());return r;
    }
    private final String caution="!  כיבוי לא מובטח";
    private boolean descendant(View child,View expectedParent){
        android.view.ViewParent p=child.getParent();while(p!=null){if(p==expectedParent)return true;p=p.getParent();}return false;
    }
    @Test public void compactControlsStayVisibleAndSchedulesFollowTheContents()throws Exception{
        RuntimeEnvironment.setQualifiers("he-rIL-w320dp-h610dp-xhdpi");
        start(false);assertTrue(new File(a.getNoBackupFilesDir(),"tuya-project-v1.bin").createNewFile());
        field("controlReady").setBoolean(a,true);synthetic(false,3_600_000,0);tap("60");
        capture("small-unknown-selection",640,1220,64);
        ScrollView scroller=(ScrollView)field("pageScroll").get(a);
        View schedules=match("תזמונים"),off=match("כבה עכשיו"),refresh=match("רענן"),gear=named("הגדרות");
        assertTrue(descendant(schedules,scroller));assertSame(refresh,named("רענון מצב המכשיר"));assertTrue(refresh.getHeight()>=96);
        LinearLayout header=(LinearLayout)gear.getParent();
        assertTrue(fullyVisible(header.getChildAt(0)).left>fullyVisible(header.getChildAt(1)).left);
        assertTrue(fullyVisible(header.getChildAt(1)).left>fullyVisible(gear).left);
        fullyVisible(match(caution));fullyVisible(match("הדלק ל־60 דקות"));fullyVisible(off);assertTrue(off.isLongClickable());
        fullyVisible(match("לחיצה ארוכה: כיבוי בלי להמתין."));
        assertTrue(schedules.getTop()>((View)field("startButton").get(a)).getTop());
        scroller.fullScroll(View.FOCUS_DOWN);at(0);fullyVisible(schedules);capture("small-unknown-scrolled",640,1220,64);
        synthetic(false,1000,0);capture("small-confirmed-off",640,1220,64);assertFalse(match(caution).isShown());
        synthetic(true,1000,25*60_000L);capture("small-running",640,1220,64);
        fullyVisible(match(caution));fullyVisible(match("כבה עכשיו"));fullyVisible(match("+"));fullyVisible(match("−"));fullyVisible(match("תזמונים"));
        tap(caution);AlertDialog dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        String detail=((TextView)dialog.findViewById(android.R.id.message)).getText().toString();
        assertTrue(detail.contains("סוף הספירה אינו אישור לכיבוי"));assertTrue(detail.contains("כבו במתג הפיזי"));
        dialog.dismiss();assertEquals(-5000,field("lastCloudAttempt").getLong(a));
    }
    @Test public void cooldownNoticeDoesNotMoveOrCoverControlsAndExpires()throws Exception{
        RuntimeEnvironment.setQualifiers("he-rIL-w320dp-h610dp-xhdpi");RuntimeEnvironment.setFontScale(1.6f);
        start(true);tap("60");capture("small-large-selected",640,1220,0);fullyVisible(match("הדלק ל־60 דקות"));
        tap("הדלק ל־60 דקות");capture("small-large-running",640,1220,0);
        View off=match("כבה עכשיו"),plus=match("+"),minus=match("−");Rect offBefore=fullyVisible(off),plusBefore=fullyVisible(plus);
        fullyVisible(minus);fullyVisible(match(caution));tap("כבה עכשיו");capture("small-large-cooldown",640,1220,0);
        Rect notice=fullyVisible(match("יש להמתין עוד 240 שניות"));
        assertEquals(offBefore,fullyVisible(off));assertEquals(plusBefore,fullyVisible(plus));assertFalse(Rect.intersects(notice,offBefore));assertFalse(Rect.intersects(notice,plusBefore));
        match("בהדמיה: המתג דולק");at(5);assertFalse(match("יש להמתין עוד 240 שניות").isShown());
        assertEquals(offBefore,fullyVisible(off));
        capture("short-large-running",640,920,0);fullyVisible(off);tap("כבה עכשיו");
        String toast=org.robolectric.shadows.ShadowToast.getTextOfLatestToast();assertNotNull(toast);assertTrue(toast.startsWith("יש להמתין עוד "));
        assertFalse(match("יש להמתין עוד 240 שניות").isShown());match("בהדמיה: המתג דולק");
        assertTrue(off.performLongClick());match("בהדמיה: המתג כבוי");
        assertEquals("",prefs().getString("network.audit.v14",""));
    }
    @Test public void compactWarningStaysTappableAndVisibleOnShortLargeTextHome()throws Exception{
        RuntimeEnvironment.setQualifiers("he-rIL-w320dp-h460dp-xhdpi");RuntimeEnvironment.setFontScale(1.6f);
        start(false);assertTrue(new File(a.getNoBackupFilesDir(),"tuya-project-v1.bin").createNewFile());
        field("controlReady").setBoolean(a,true);
        synthetic(false,3_600_000,0);tap("60");capture("warning-spaced-unknown-short-large",640,920,64);
        View unknown=match(caution);fullyVisible(unknown);fullyVisible(match("כבה עכשיו"));
        assertTrue(unknown.getHeight()>=96);assertTrue(unknown.getBackground() instanceof android.graphics.drawable.InsetDrawable);
        android.graphics.Rect paintInsets=new android.graphics.Rect();unknown.getBackground().getPadding(paintInsets);
        assertEquals(14,paintInsets.top);assertEquals(6,paintInsets.bottom);
        assertSame(unknown,named("כיבוי לא מובטח. פרטי אזהרת הכיבוי"));
        tap(caution);AlertDialog dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();assertTrue(dialog.isShowing());dialog.dismiss();
        synthetic(true,1_000,25*60_000L);capture("warning-spaced-running-short-large",640,920,64);
        View running=match(caution);fullyVisible(running);fullyVisible(match("כבה עכשיו"));fullyVisible(match("+"));fullyVisible(match("−"));
        assertTrue(running.getHeight()>=96);
        synthetic(false,1_000,0);capture("warning-spaced-off-short-large",640,920,64);
        assertFalse(match(caution).isShown());assertEquals("",prefs().getString("network.audit.v14",""));
    }
    @Test public void schedulesBackAndRemainingSettingsAtLargeText()throws Exception{
        RuntimeEnvironment.setQualifiers("he-rIL-w320dp-h610dp-xhdpi");RuntimeEnvironment.setFontScale(1.6f);
        start(true);capture("home-small-large-text",640,1220,0);
        fullyVisible(match("כבה עכשיו"));fullyVisible(match("רענן"));
        ((ScrollView)field("pageScroll").get(a)).fullScroll(View.FOCUS_DOWN);at(0);fullyVisible(match("תזמונים"));
        tap("תזמונים");match("תזמונים");match("תזמון חדש");
        a.onBackPressed();match("תזמונים");tap("תזמונים");tap("חזרה למצב המתג");match("תזמונים");
        assertTrue(named("הגדרות").performClick());match("סוג המכשיר");match("המתנה בין הדלקה לכיבוי");match("מצב הדגמה");match("הגדרות חיבור");match("בדיקת החיבור");absent("תזמונים");absent("תזמונים לפי ימים ושעות");
        capture("settings-small-large-text",640,1220,0);
        ((ScrollView)field("pageScroll").get(a)).fullScroll(View.FOCUS_DOWN);at(0);
        capture("settings-small-large-text-scrolled",640,1220,0);fullyVisible(match("חזרה למצב המתג"));
        assertEquals("",prefs().getString("network.audit.v14",""));assertFalse(OfflineMode.busy());
    }
    private Bitmap renderRing(View ring){
        Bitmap b=Bitmap.createBitmap(ring.getWidth(),ring.getHeight(),Bitmap.Config.ARGB_8888);ring.draw(new Canvas(b));return b;
    }
    private int arcPixel(Bitmap b,int degrees){
        double theta=Math.toRadians(degrees);float cx=b.getWidth()/2f,cy=b.getHeight()/2f;
        float rad=Math.min(cx,cy)-Math.round(13*a.getResources().getDisplayMetrics().density);
        return b.getPixel(Math.round(cx+(float)Math.sin(theta)*rad),Math.round(cy-(float)Math.cos(theta)*rad));
    }
    @Test public void selectionArcFillsClockwiseButOnlyExplicitStartShowsRunningArc()throws Exception{
        final int track=0xffdce7df,teal=0xff507e70,orange=0xffa34425;
        start(true);capture("arc-zero",720,1600,0);
        View picker=(View)field("selectionRing").get(a);
        assertEquals(track,arcPixel(renderRing(picker),45));
        tap("60");capture("arc-sixty-selected",720,1600,0);
        Bitmap half=renderRing(picker);
        assertEquals(teal,arcPixel(half,45));assertEquals(teal,arcPixel(half,150));
        assertEquals(track,arcPixel(half,210));assertEquals(track,arcPixel(half,315));
        match("בהדמיה: המתג כבוי");match("דקות נבחרו");
        tap("120");capture("arc-full-selected",720,1600,0);match("שעתיים נבחרו");
        assertEquals(teal,arcPixel(renderRing(picker),315));
        tap("הזנה מדויקת");AlertDialog dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        EditText input=firstEdit(dialog.getWindow().getDecorView());
        assertNotNull(input);input.setText("150");dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();at(0);
        capture("arc-over-range",720,1600,0);match("150");match("מעל טווח החוגה");
        assertEquals(teal,arcPixel(renderRing(picker),315));
        match("בהדמיה: המתג כבוי");tap("60");tap("הדלק ל־60 דקות");
        capture("arc-sixty-running",720,1600,0);match("בהדמיה: המתג דולק");match("01:00:00");assertFalse(picker.isShown());
        Bitmap running=renderRing((View)field("clockRing").get(a));
        assertEquals(orange,arcPixel(running,45));assertEquals(track,arcPixel(running,315));
        assertEquals(-5000,field("lastCloudAttempt").getLong(a));assertEquals("",prefs().getString("network.audit.v14",""));
    }
    @Test public void cleanLiveHomeAndSetupWithoutTestFeatures()throws Exception{
        start(false);match("מצב המתג כפי שדווח ל־Tuya");match("טרם הוגדר חיבור");
        absent("מצב הדגמה");absent("קריאה בלבד · אין שליטה בדוד");absent("תרגול הפעלה וכיבוי");assertFalse(match("כבה עכשיו").isEnabled());match("הגדרות חיבור");match("0");assertFalse(match("בחרו משך לפני הדלקה").isEnabled());capture("production-live-empty",720);
        assertTrue(named("הגדרות").performClick());match("הגדרות חיבור");match("בדיקת החיבור");absent("תזמונים לפי ימים ושעות");absent("תזמונים");absent("היסטוריית הפעלות");absent("התראות מראש");
        tap("הגדרות חיבור");match("Access ID / Client ID");match("Access Secret / Client Secret");match("Device ID");
        assertTrue((a.getWindow().getAttributes().flags&WindowManager.LayoutParams.FLAG_SECURE)!=0);
        tap("שמירה ובדיקת קריאה");match("בדקו שכל שלושת השדות הועתקו מהקונסולה, בלי רווחים או סימנים נוספים.");
        a.onBackPressed();assertEquals(0,a.getWindow().getAttributes().flags&WindowManager.LayoutParams.FLAG_SECURE);
        tap("בדיקת החיבור");match("בדיקת החיבור");capture("production-audit",720);
    }
    @Test public void demoUsesSameHomeAndBlocksCloudWithCredentialsPresent()throws Exception{
        start(false);synthetic(false,1000,0);match("דווח: המתג כבוי");assertTrue(named("הגדרות").performClick());
        ((Switch)match("מצב הדגמה")).setChecked(true);assertTrue(OfflineMode.isDemo(prefs()));capture("production-demo-settings",720);
        new File(a.getNoBackupFilesDir(),"tuya-project-v1.bin").createNewFile(); // Not real credentials.
        tap("חזרה למצב המתג");match("מצב הדגמה");match("בהדמיה: המתג כבוי");absent("דווח: המתג כבוי");assertFalse(match("בחרו משך לפני הדלקה").isEnabled());assertFalse(match("+").isShown());assertFalse(match("−").isShown());match("0");
        assertTrue(named("רענון מצב המכשיר").isEnabled());assertNull(field("snapshot").get(a));long old=field("lastCloudAttempt").getLong(a);
        refresh();assertEquals(old,field("lastCloudAttempt").getLong(a));assertFalse(OfflineMode.busy());capture("production-demo",720);
        c.recreate();a=c.get();match("מצב הדגמה");assertTrue(OfflineMode.isDemo(prefs()));assertFalse(OfflineMode.busy());
        assertTrue(named("הגדרות").performClick());tap("הגדרות חיבור");match("שמירה בטלפון");absent("שמירה ובדיקת קריאה");
        ((EditText)field("keyClient").get(a)).setText("FAKEINPUT");c.pause().resume();assertEquals("FAKEINPUT",((EditText)field("keyClient").get(a)).getText().toString());
        a.onBackPressed();((Switch)field("demoSwitch").get(a)).setChecked(false);assertNull(find(root(),"מצב הדוד לא ידוע"));
        assertFalse(OfflineMode.isDemo(prefs()));
    }
    @Test public void queuedReadMustFinishBeforeDemoCanBeEnabled()throws Exception{
        start(false);assertTrue(named("הגדרות").performClick());assertTrue(OfflineMode.beginRead(prefs()));
        try{
            assertFalse(OfflineMode.beginRead(prefs()));at(1);assertFalse(match("מצב הדגמה").isEnabled());
            assertFalse(OfflineMode.setDemo(prefs(),true));c.recreate();a=c.get();assertFalse(match("מצב הדגמה").isEnabled());
        }finally{OfflineMode.endRead();}
        at(1);assertTrue(match("מצב הדגמה").isEnabled());((Switch)match("מצב הדגמה")).setChecked(true);
        assertFalse(OfflineMode.beginRead(prefs()));
    }
    @Test public void reportAndRefreshTimesStayDistinctAndHistoricalNeverClaimsCurrentOff()throws Exception{
        RuntimeEnvironment.setQualifiers("he-rIL-w320dp-h745dp-xhdpi");RuntimeEnvironment.setFontScale(1.6f);
        start(false);synthetic(false,360000,0);absent("דווח: המתג כבוי");
        View state=match("מצב הדוד לא ידוע");absent("כבוי");
        String detail=((TextView)field("cloudAgeLabel").get(a)).getText().toString();
        assertTrue(detail.contains("רענון:"));assertTrue(detail.contains("דיווח אחרון: כבוי,"));
        capture("stale-off-default-mock",640);assertTrue(state.getGlobalVisibleRect(new Rect()));
        tap("30");match("מצב הדוד לא ידוע");assertEquals("30",((TextView)field("selectionDigits").get(a)).getText().toString());
        assertFalse(match("הדלק ל־30 דקות").isEnabled());capture("stale-off-selected-mock",640);
        field("cloudError").set(a,"לא התקבל עדכון. בדקו את החיבור ונסו שוב.");redraw();match("מצב הדוד לא ידוע");absent("דווח: המתג כבוי");absent("כבוי");
    }
    @Test public void configuredStaleHomeLayoutZeroSelectionAndThenThirtyNeverChangesState()throws Exception{
        start(false);new File(a.getNoBackupFilesDir(),"tuya-project-v1.bin").createNewFile();field("controlReady").setBoolean(a,true);
        synthetic(false,3_600_000,0);View title=match("מצב הדוד לא ידוע");
        assertFalse(match("בחרו משך לפני הדלקה").isEnabled());assertFalse(match("30").isSelected());
        capture("home-zero-mock",720);assertTrue(title.getGlobalVisibleRect(new Rect()));assertTrue(match("כבה עכשיו").getGlobalVisibleRect(new Rect()));
        tap("30");assertTrue(((java.util.List<?>)field("presets").get(a)).stream().anyMatch(p->((Button)p).getText().toString().equals("30")&&((Button)p).isSelected()));
        assertTrue(match("הדלק ל־30 דקות").isEnabled());
        assertTrue(match("מצב הדוד לא ידוע").isShown());assertEquals(-5000,field("lastCloudAttempt").getLong(a));
        capture("home-thirty-mock",720);
    }
    @Test public void staleOnDoesNotShowCountdownOrClaimCurrentOn()throws Exception{
        start(false);synthetic(true,360000,0);match("מצב הדוד לא ידוע");absent("דולק");
        assertTrue(((TextView)field("cloudAgeLabel").get(a)).getText().toString().contains("דיווח אחרון: דולק,"));
        assertFalse(match("בחרו משך לפני הדלקה").isShown());
    }
    @Test public void lastKnownOnWithoutTimerShowsWordRatherThanUnknown()throws Exception{
        start(false);synthetic(true,1000,0);match("דווח: המתג דולק");match("דולק");absent("--:--");
    }
    @Test public void recentReadNeverEquatesEndOfCountdownWithOff()throws Exception{
        start(false);new File(a.getNoBackupFilesDir(),"tuya-project-v1.bin").createNewFile();synthetic(true,1000,6000);match("דווח: המתג דולק");match("הערכת ספירה מהדיווח: 00:06");match("00:00:06");
        capture("production-live-status",720);at(7);match("הספירה המשוערת הסתיימה. הכיבוי לא אומת.");match("00:00:00");match("דווח: המתג דולק");
    }
    @Test public void activeHomeRendersWithoutSendingAndShowsAllThreeActions()throws Exception{
        start(false);
        assertTrue(new File(a.getNoBackupFilesDir(),"tuya-project-v1.bin").createNewFile());
        field("controlReady").setBoolean(a,true);
        synthetic(true,1000,25*60_000L);
        assertFalse(match("בחרו משך לפני הדלקה").isEnabled());assertTrue(match("+").isEnabled());assertTrue(match("−").isEnabled());
        assertEquals("הוסף 5 דקות",match("+").getContentDescription());assertEquals("הורד 5 דקות",match("−").getContentDescription());
        assertTrue(match("כבה עכשיו").isLongClickable());match("00:25:00");
        assertEquals(-5000,field("lastCloudAttempt").getLong(a));
        capture("verified-layout-synthetic-timer",720);
    }
    @Test public void demoRehearsesAllControlsWithoutCloudOrCredentials()throws Exception{
        start(true);match("בהדמיה: המתג כבוי");assertTrue(named("רענון מצב המכשיר").performClick());match("מצב ההדגמה מתעדכן בטלפון בלבד.");
        tap("30");tap("הדלק ל־30 דקות");match("00:30:00");match("בהדמיה: המתג דולק");
        tap("+");match("00:35:00");tap("−");match("00:30:00");at(5);
        String ticks=((TextView)field("clockDigits").get(a)).getText().toString();assertTrue(ticks,ticks.matches("00:29:5[4-6]"));
        capture("demo-running",720);
        tap("כבה עכשיו");match("בהדמיה: המתג דולק");
        assertTrue(match("כבה עכשיו").performLongClick());match("בהדמיה: המתג כבוי");
        tap("הדלק ל־30 דקות");match("בהדמיה: המתג כבוי");
        assertEquals(-5000,field("lastCloudAttempt").getLong(a));assertFalse(OfflineMode.busy());
        assertEquals("",prefs().getString("network.audit.v14",""));assertNull(field("snapshot").get(a));
    }
    private void polarTouch(View frame,int action,float degrees){
        View ring=frame;float cx=ring.getWidth()/2f,cy=ring.getHeight()/2f,r=Math.min(cx,cy)*.88f;
        double rad=Math.toRadians(degrees);float x=cx+(float)Math.sin(rad)*r,y=cy-(float)Math.cos(rad)*r;
        android.view.MotionEvent e=android.view.MotionEvent.obtain(0,100,action,x,y,0);
        try{frame.dispatchTouchEvent(e);}finally{e.recycle();}
    }
    @Test public void durationPresetsAndRotationOnlySelectUntilExplicitStart()throws Exception{
        start(true);match("0");assertFalse(match("בחרו משך לפני הדלקה").isEnabled());
        for(int preset:new int[]{30,60,90,120})assertFalse(match(Integer.toString(preset)).isSelected());
        capture("duration-idle",720);
        for(int minutes:new int[]{30,60,90,120}){
            View preset=match(Integer.toString(minutes));assertEquals("בחירת "+minutes+" דקות",preset.getContentDescription());
            assertTrue(preset.performClick());assertTrue(preset.isSelected());match("הדלק ל־"+minutes+" דקות");match("בהדמיה: המתג כבוי");
            assertFalse(OfflineMode.busy());
        }
        View ring=(View)field("selectionRing").get(a),frame=(View)ring.getParent();
        polarTouch(frame,MotionEvent.ACTION_DOWN,358);polarTouch(frame,MotionEvent.ACTION_MOVE,3);polarTouch(frame,MotionEvent.ACTION_MOVE,19);polarTouch(frame,MotionEvent.ACTION_UP,19);
        polarTouch(frame,MotionEvent.ACTION_DOWN,0);polarTouch(frame,MotionEvent.ACTION_UP,0);
        match("הדלק ל־120 דקות");match("שעתיים נבחרו");match("בהדמיה: המתג כבוי");capture("duration-max",720);
        assertTrue(ring.performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD,null));
        match("הדלק ל־115 דקות");tap("הדלק ל־115 דקות");match("01:55:00");match("בהדמיה: המתג דולק");
        assertFalse(match("90").isEnabled());assertFalse(match("הדלק ל־115 דקות").isShown());assertTrue(match("כבה עכשיו").isShown());
        View running=(View)field("clockRing").get(a);assertFalse(running.isClickable());
        polarTouch(running,MotionEvent.ACTION_DOWN,30);polarTouch(running,MotionEvent.ACTION_MOVE,60);polarTouch(running,MotionEvent.ACTION_UP,60);match("01:55:00");
        tap("−");match("01:50:00");tap("+");match("01:55:00");capture("duration-running-mock",720);
        assertEquals("",prefs().getString("network.audit.v14",""));assertFalse(OfflineMode.busy());
    }
    @Test public void exactDurationPickerValidatesBoundsAndSelectsWithoutStarting()throws Exception{
        start(true);tap("הזנה מדויקת");AlertDialog dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        EditText input=firstEdit(dialog.getWindow().getDecorView());assertNotNull(input);
        input.setText("1441");dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();assertTrue(dialog.isShowing());assertNotNull(input.getError());
        input.setText("137");dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();assertFalse(dialog.isShowing());
        match("הדלק ל־137 דקות");match("בהדמיה: המתג כבוי");tap("הדלק ל־137 דקות");match("02:17:00");assertFalse(OfflineMode.busy());
    }
    @Test public void longestCountdownFitsAtLargeFontScaleAndKeepsOffAccessible()throws Exception{
        RuntimeEnvironment.setQualifiers("he-rIL-w320dp-h745dp-xhdpi");RuntimeEnvironment.setFontScale(1.6f);
        start(true);((DurationDial)field("durationDial").get(a)).set(1440);redraw();tap("הדלק ל־1440 דקות");
        TextView countdown=(TextView)match("24:00:00");capture("duration-large-font-max",640);
        assertTrue(named("הגדרות").isShown());assertTrue(named("רענון מצב המכשיר").isShown());
        assertTrue(countdown.getPaint().measureText("24:00:00")<=field("clockMaxWidth").getFloat(a)+1);
        Rect visible=new Rect();assertTrue(match("כבה עכשיו").getGlobalVisibleRect(visible));assertTrue(match("כבה עכשיו").isLongClickable());
    }
    @Test public void displaySettingsPersistLocallyAndRefreshStaysOnLeft()throws Exception{
        start(true);capture("duration-idle",720);
        View status=match("בהדמיה: המתג כבוי"),refresh=named("רענון מצב המכשיר");
        int[] axy=new int[2],bxy=new int[2];status.getLocationOnScreen(axy);refresh.getLocationOnScreen(bxy);assertTrue(bxy[0]<axy[0]);assertTrue(refresh instanceof Button);assertEquals("רענן",((Button)refresh).getText());assertNotNull(((Button)refresh).getCompoundDrawablesRelative()[0]);
        View gear=named("הגדרות"),title=match("הדוד שלי");gear.getLocationOnScreen(axy);title.getLocationOnScreen(bxy);assertTrue(axy[0]<bxy[0]);assertTrue(gear instanceof ImageButton);
        Button schedules=(Button)match("תזמונים");assertTrue(schedules.getWidth()>refresh.getWidth()*2);assertNotNull(schedules.getCompoundDrawablesRelative()[0]);
        assertTrue(named("הגדרות").performClick());tap("סוג המכשיר");match("שינוי תצוגה בלבד");capture("display-type",720);
        assertTrue(named("אחר").performClick());
        EditText edit=firstEdit(root());assertNotNull(edit);tap("שמירת תצוגה");assertNotNull(edit.getError());
        edit.setText("משאבת השקיה");assertTrue(named("טיפות").performClick());assertTrue(named("טיפות").isSelected());match("משאבת השקיה");
        capture("display-other",720);tap("שמירת תצוגה");tap("חזרה למצב המתג");match("משאבת השקיה");match("בהדמיה: המתג כבוי");
        c.recreate();a=c.get();match("משאבת השקיה");
        assertEquals(DeviceIdentity.OTHER,prefs().getInt("display.type",-1));assertEquals(13,prefs().getInt("display.icon",-1));
        assertEquals(-5000,field("lastCloudAttempt").getLong(a));assertEquals("",prefs().getString("network.audit.v14",""));
        assertTrue(named("הגדרות").performClick());tap("סוג המכשיר");firstEdit(root()).setText("לא לשמור");a.onBackPressed();tap("חזרה למצב המתג");match("משאבת השקיה");absent("לא לשמור");
    }
    private EditText firstEdit(View v){
        if(v instanceof EditText)return (EditText)v;
        if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){EditText e=firstEdit(((ViewGroup)v).getChildAt(i));if(e!=null)return e;}
        return null;
    }
    @Test public void demoShortenToBelowOneMinuteRequiresExplicitOff()throws Exception{
        start(true);tap("30");tap("הדלק ל־30 דקות");at(25*60L);
        tap("−");AlertDialog dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();assertNotNull(dialog);
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();at(0);match("00:05:00");match("בהדמיה: המתג דולק");
        tap("−");dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();at(0);match("בהדמיה: המתג כבוי");match("בהדמיה: המתג כבוי");
        assertEquals(-5000,field("lastCloudAttempt").getLong(a));
    }
    @Test public void schedulingDemoNeverLoadsServerAndEditorCannotSave()throws Exception{
        start(true);tap("תזמונים");match("הרשימה לא נטענת ואין כאן תזמונים מדומים או בקשות לשרת.");
        absent("רענון רשימה מ־Tuya");tap("תזמון חדש");match("מצב הדגמה");tap("בדיקת הטיוטה");match("אי אפשר לשמור כרגע");
        org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog().dismiss();tap("שמירה ב־Tuya");
        assertTrue(((TextView)org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog().findViewById(android.R.id.message)).getText().toString().contains("מצב הדגמה פעיל"));
        assertFalse(OfflineMode.busy());
        assertEquals("",prefs().getString("network.audit.v14",""));capture("schedule-editor-demo",720);
    }
    @Test public void configuredScheduleAndLogsShowSourcesRatherThanClaimingRun()throws Exception{
        start(false);new File(a.getNoBackupFilesDir(),"tuya-project-v1.bin").createNewFile();
        String date=java.time.LocalDate.now(ScheduleBook.ISRAEL).plusDays(1).toString().replace("-","");
        java.time.LocalDate plan=java.time.LocalDate.parse(date,java.time.format.DateTimeFormatter.BASIC_ISO_DATE);
        ScheduleBook.Rule r=new ScheduleBook.Rule("123","בדיקת תצוגה",null,ScheduleBook.ISRAEL,java.time.LocalTime.of(7,0),plan,true,true);
        field("scheduleBook").set(a,new ScheduleBook(java.util.Arrays.asList(r),false));
        field("scheduleFetched").setLong(a,SystemClock.elapsedRealtime());
        java.time.Instant stamp=java.time.Instant.parse("2030-01-15T10:00:00Z");
        field("switchLog").set(a,new ScheduleBook.Log(java.util.Arrays.asList(new ScheduleBook.Entry(stamp,7,false)),false));
        field("timingLog").set(a,new ScheduleBook.Log(java.util.Arrays.asList(new ScheduleBook.Entry(stamp,10,null)),false));
        field("logsFetched").setLong(a,SystemClock.elapsedRealtime());
        tap("תזמונים");expandSchedule("07:00");tap("בדיקת תזמונים");
        match("נמצאה הדלקה בלי כיבוי פעיל מזוהה ב־24 השעות שאחריה.");capture("schedule-list-synthetic",720);
        tap("רענון, יומן ופרטים נוספים");tap("יומן ביצוע ודיווחי מתג");match("אירועי תזמון");match("דיווחי המתג");match("\u206615.01.2030 12:00\u2069 · דווח שהמתג כבוי");
        match("\u206615.01.2030 12:00\u2069 · נרשם אירוע תזמון");capture("schedule-logs-synthetic",720);
        assertFalse(OfflineMode.busy());
    }
    @Test public void renderMigrationFenceAndNoDeleteForLegacy()throws Exception{
        start(false);new File(a.getNoBackupFilesDir(),"tuya-project-v1.bin").createNewFile();
        ScheduleBook.Rule oldOn=new ScheduleBook.Rule("155","", "1000000",ScheduleBook.ISRAEL,java.time.LocalTime.of(6,0),null,true,true);
        ScheduleBook.Rule oldOff=new ScheduleBook.Rule("156","", "1000000",ScheduleBook.ISRAEL,java.time.LocalTime.of(7,0),null,false,true);
        field("scheduleBook").set(a,new ScheduleBook(java.util.Collections.emptyList(),false).withLegacy(new ScheduleBook(java.util.Arrays.asList(oldOn,oldOff),false)));
        field("scheduleFetched").setLong(a,SystemClock.elapsedRealtime());
        tap("תזמונים");match(ScheduleDisplayCheck.INCOMPLETE);
        absent("תזמונים ישנים · לקריאה בלבד");absent("מחיקה");capture("migration-mock",720);
    }
    @Test public void exactTwoPairsShowOneListAndNoUnverifiedNotice()throws Exception{
        start(false);new File(a.getNoBackupFilesDir(),"tuya-project-v1.bin").createNewFile();
        scheduleFixture(PanelTimerTest.twoPairDisplayFixture(""));tap("תזמונים");
        match("\u206608:10\u2069");match("\u206610:25\u2069");
        match("\u206609:05\u2069  כיבוי · פעיל");match("\u206611:45\u2069  כיבוי · פעיל");
        absent(ScheduleDisplayCheck.INCOMPLETE);absent(ScheduleDisplayCheck.ROW_CONFLICT);absent(ScheduleDisplayCheck.UNMATCHED);
        tap("רענון, יומן ופרטים נוספים");absent("תזמונים ישנים · לקריאה בלבד");
        capture("one-list-exact-two-pairs-mock",720,1600,64);
    }
    @Test public void knownIdentityTimeDisagreementIsExplainedOnTheCardNotASecondList()throws Exception{
        start(false);new File(a.getNoBackupFilesDir(),"tuya-project-v1.bin").createNewFile();
        scheduleFixture(PanelTimerTest.twoPairDisplayFixture("firstTime"));tap("תזמונים");
        View first=match("\u206608:10\u2069"); View card=(View)first.getParent().getParent().getParent();
        assertNotNull(find(card,ScheduleDisplayCheck.ROW_CONFLICT));
        View other=match("\u206610:25\u2069");
        assertNull(find((View)other.getParent().getParent().getParent(),ScheduleDisplayCheck.ROW_CONFLICT));
        match("התקבלו מ־Tuya דיווחים שונים על שעה (בדיווח הנוסף: \u206605:27\u2069). אל תסתמכו על התזמון עד לבדיקה.");
        absent(ScheduleDisplayCheck.UNMATCHED);absent("\u206605:27\u2069");
        capture("one-list-linked-conflict-mock",720,1740,64);
        expandSchedule("08:10");absent("עריכה");
    }
    @Test public void unmatchedStartNeedsVisibleWarningEvenWhenNoRowCanHostIt()throws Exception{
        start(false);new File(a.getNoBackupFilesDir(),"tuya-project-v1.bin").createNewFile();
        scheduleFixture(PanelTimerTest.twoPairDisplayFixture("extra"));tap("תזמונים");
        match(ScheduleDisplayCheck.UNMATCHED);absent(ScheduleDisplayCheck.ROW_CONFLICT);absent("\u206611:30\u2069");
        tap("רענון, יומן ופרטים נוספים");absent("תזמונים ישנים · לקריאה בלבד");
        capture("one-list-unmatched-start-mock",720,1720,64);
    }
    @Test public void externallyEditedStartWithLostAliasAndPushStaysSeparateAndExplainsWhy()throws Exception{
        start(false);new File(a.getNoBackupFilesDir(),"tuya-project-v1.bin").createNewFile();
        scheduleFixture(PanelTimerTest.twoPairDisplayFixture("externalAppEdit"));tap("תזמונים");
        match(ScheduleDisplayCheck.UNIDENTIFIED);match("\u206608:11\u2069");match("\u206609:05\u2069");
        match("\u206611:45\u2069  כיבוי · פעיל");absent("\u206609:05\u2069  כיבוי · פעיל");
        match(ScheduleDisplayCheck.UNPAIRED_PUSH);absent("תזמונים ישנים · לקריאה בלבד");absent("עריכה");
        match("חסר סימון שמקשר בין ההדלקה לכיבוי. התקבל מ־Tuya דיווח שהתראת האפליקציה פעילה. האפליקציה לא שינתה את ההגדרה.");
        capture("one-list-external-identity-loss-mock",720,1820,64);
        for(String fault:new String[]{"externalAppEditMissingPush","externalAppEditMalformedPush"}){
            scheduleFixture(PanelTimerTest.twoPairDisplayFixture(fault));redraw();
            match("חסר סימון שמקשר בין ההדלקה לכיבוי. לא התקבל מ־Tuya דיווח תקין על מצב התראת האפליקציה. האפליקציה לא שינתה את ההגדרה.");
            absent("עריכה");
            if(fault.endsWith("MissingPush"))capture("one-list-unknown-push-mock",720,1840,64);
        }
    }
    @Test public void isolatedOffRecoveryKeepsDaysAndOffTimeLocked()throws Exception{
        start(false);new File(a.getNoBackupFilesDir(),"tuya-project-v1.bin").createNewFile();
        ScheduleBook.Rule off=new ScheduleBook.Rule("mockGroup","BY-123456789ab-OFF","1111100",ScheduleBook.ISRAEL,java.time.LocalTime.of(22,0),null,false,true);
        scheduleFixture(PanelTimerTest.fixtureBook(off));
        field("scheduleFetched").setLong(a,SystemClock.elapsedRealtime());
        tap("תזמונים");expandSchedule("22:00");tap("הוספת הדלקה לכיבוי זה");
        match("הכיבוי הקיים נשאר ללא שינוי");absent("ראשון");absent("כיבוי: \u206622:00\u2069");
        match("הדלקה: בחירת שעה");capture("recovery-mock",720);
        tap("הדלקה: בחירת שעה");android.app.TimePickerDialog picker=(android.app.TimePickerDialog)org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        picker.updateTime(20,0);picker.getButton(AlertDialog.BUTTON_POSITIVE).performClick();at(0);
        tap("שמירה ב־Tuya");AlertDialog confirm=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        String msg=((TextView)confirm.findViewById(android.R.id.message)).getText().toString();
        assertTrue(msg.contains("20:00"));assertTrue(msg.contains("22:00"));assertTrue(msg.contains("ללא שינוי"));
        confirm.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();assertFalse(OfflineMode.busy());
    }
    @Test public void renderActiveScheduleEditorAndSavedPairFromFixture()throws Exception{
        start(false);new File(a.getNoBackupFilesDir(),"tuya-project-v1.bin").createNewFile();
        java.time.LocalDate date=java.time.LocalDate.now(ScheduleBook.ISRAEL).plusDays(2);
        TimerEditor.Plan plan=new TimerEditor.Plan("BY-123456789ab",null,date,java.time.LocalTime.of(6,30),java.time.LocalTime.of(7,0),true);
        ScheduleBook.Rule on=new ScheduleBook.Rule("123",plan.on.alias,null,ScheduleBook.ISRAEL,plan.on.clock,date,true,true);
        ScheduleBook.Rule off=new ScheduleBook.Rule("124",plan.off.alias,null,ScheduleBook.ISRAEL,plan.off.clock,date,false,true);
        scheduleFixture(PanelTimerTest.fixtureBook(on,off));
        field("scheduleFetched").setLong(a,SystemClock.elapsedRealtime());
        field("scheduleFeedback").set(a,"נשמר ב־Tuya. השינוי אומת ברשימה המשותפת עם Smart Life; ביצוע פיזי לא אומת.");
        tap("תזמונים");capture("saved-schedule-mock",720);expandSchedule("06:30");
        tap("מחיקת הדלקה בלבד");AlertDialog deletion=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        String message=((TextView)deletion.findViewById(android.R.id.message)).getText().toString();
        assertTrue(message.contains("קבוצה"));assertTrue(message.contains("יישארו"));assertTrue(message.contains("123"));
        deletion.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();assertFalse(OfflineMode.busy());
        tap("עריכה");match("עריכת תזמון");assertTrue(match("שמירה ב־Tuya").isEnabled());
        tap("בדיקת הטיוטה");match("הטופס תקין");capture("editor-mock",720);
        tap("שמירה ב־Tuya");AlertDialog dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();assertNotNull(dialog);
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();assertFalse(OfflineMode.busy());
        assertEquals("",prefs().getString("network.audit.v14",""));
    }
    @Test public void editDisruptionDoesNotOpenANewScheduleAndDuplicatesAreProminent()throws Exception{
        start(false);new File(a.getNoBackupFilesDir(),"tuya-project-v1.bin").createNewFile();
        java.time.LocalDate date=java.time.LocalDate.now(ScheduleBook.ISRAEL).plusDays(2);
        ScheduleBook.Rule oldOn=new ScheduleBook.Rule("123","BY-123456789ab-ON",null,ScheduleBook.ISRAEL,java.time.LocalTime.of(6,30),date,true,true);
        ScheduleBook.Rule off=new ScheduleBook.Rule("124","BY-123456789ab-OFF",null,ScheduleBook.ISRAEL,java.time.LocalTime.of(7,30),date,false,true);
        ScheduleBook.Rule orphan=new ScheduleBook.Rule("125","תזמון ישן",null,ScheduleBook.ISRAEL,java.time.LocalTime.of(7,0),date,true,true);
        field("scheduleBook").set(a,new ScheduleBook(java.util.Arrays.asList(oldOn,off,orphan),false));field("scheduleFetched").setLong(a,SystemClock.elapsedRealtime());
        tap("תזמונים");match("שתי הדלקות לפני אותו כיבוי");
        expandSchedule("06:30");absent("עריכה");
        scheduleFixture(PanelTimerTest.fixtureBook(oldOn,off));redraw();
        expandSchedule("06:30");tap("עריכה");match("עריכת תזמון");c.recreate();a=c.get();match("תזמונים");
        match("העריכה נסגרה כשהמסך נטען מחדש. לא נפתח תזמון חדש; פתחו שוב את השורה המקורית לעריכה.");absent("שמירה ב־Tuya");
    }
    @Test public void cleanListPreviewAndSupportedEditOrSmartLife()throws Exception{
        RuntimeEnvironment.setQualifiers("he-rIL-w360dp-h720dp-xhdpi");
        start(false);new File(a.getNoBackupFilesDir(),"tuya-project-v1.bin").createNewFile();
        String mask="1111100";
        ScheduleBook.Rule on=new ScheduleBook.Rule("101","",mask,ScheduleBook.ISRAEL,java.time.LocalTime.of(17,0),null,true,true);
        ScheduleBook.Rule off=new ScheduleBook.Rule("102","BY-123456789ab-OFF",mask,ScheduleBook.ISRAEL,java.time.LocalTime.of(21,0),null,false,true);
        ScheduleBook.Rule legacy=new ScheduleBook.Rule("103","",mask,ScheduleBook.ISRAEL,java.time.LocalTime.of(17,0),null,true,true);
        field("scheduleBook").set(a,new ScheduleBook(java.util.Arrays.asList(off,on),false).withLegacy(new ScheduleBook(java.util.Arrays.asList(legacy),false)));
        field("scheduleFetched").setLong(a,SystemClock.elapsedRealtime());tap("תזמונים");
        capture("schedule-compact-preview",720,1440,64);
        fullyVisible(match("\u206617:00\u2069"));fullyVisible(match("\u206621:00\u2069"));fullyVisible(match("תזמון חדש"));
        absent("תזמונים ישנים · לקריאה בלבד");absent("עריכה");
        expandSchedule("17:00");capture("schedule-limit-preview",720,1440,64);absent("עריכה");
        scheduleFixture(PanelTimerTest.fixtureBook(off));redraw();
        expandSchedule("21:00");assertTrue(match("עריכה").isShown());tap("עריכה");match("עריכת תזמון");
        capture("schedule-edit-preview",720,1440,64);match("כיבוי: \u206621:00\u2069");
        assertEquals("",prefs().getString("network.audit.v14",""));
    }
    @Test public void pairWithOffNotificationsIsVisibleButNeverOffersEdit()throws Exception{
        RuntimeEnvironment.setQualifiers("he-rIL-w320dp-h610dp-xhdpi");RuntimeEnvironment.setFontScale(1.6f);
        start(false);new File(a.getNoBackupFilesDir(),"tuya-project-v1.bin").createNewFile();
        ScheduleBook.Rule on=new ScheduleBook.Rule("111","BY-123456789ab-ON","1000000",ScheduleBook.ISRAEL,java.time.LocalTime.of(16,0),null,true,true);
        ScheduleBook.Rule off=new ScheduleBook.Rule("112","BY-123456789ab-OFF","1000000",ScheduleBook.ISRAEL,java.time.LocalTime.of(17,0),null,false,true,true,true,"114");
        scheduleFixture(PanelTimerTest.fixtureBook(on,off));field("scheduleFetched").setLong(a,SystemClock.elapsedRealtime());
        tap("תזמונים");capture("schedule-pair-large",640,1220,64);
        fullyVisible(match("\u206616:00\u2069"));fullyVisible(match("\u206617:00\u2069  כיבוי · פעיל"));
        expandSchedule("16:00");capture("schedule-pair-notification-large",640,1220,64);absent("עריכה");
        assertTrue(match("למה אי אפשר לערוך?").isShown());
        assertTrue(match(TimerEditor.MIRROR_UNVERIFIED).isShown());
        assertEquals("",prefs().getString("network.audit.v14",""));
    }
    @Test public void exactProjectionShowsOnePairAndOpensThePinnedEditor()throws Exception{
        RuntimeEnvironment.setQualifiers("he-rIL-w360dp-h720dp-xhdpi");
        start(false);new File(a.getNoBackupFilesDir(),"tuya-project-v1.bin").createNewFile();
        scheduleFixture(PanelTimerTest.syntheticMirroredBook(true));
        field("scheduleFetched").setLong(a,SystemClock.elapsedRealtime());
        tap("תזמונים");match(ScheduleDisplayCheck.UNMATCHED);expandSchedule("08:10");absent("עריכה");
        scheduleFixture(PanelTimerTest.syntheticMirroredBook(false));redraw();
        absent(ScheduleDisplayCheck.UNMATCHED);absent(ScheduleDisplayCheck.INCOMPLETE);absent("שתי הדלקות לפני אותו כיבוי");
        capture("verified-mirror-list-mock",720,1440,64);fullyVisible(match("לכיבוי חירום"));
        expandSchedule("08:10");tap("עריכה");match("עריכת תזמון");assertNotNull(field("draftMirrorOff").get(a));
        match("הדלקה: \u206608:10\u2069");match("כיבוי: \u206609:05\u2069");capture("verified-mirror-edit-mock",720,1840,64);
        tap("כיבוי: \u206609:05\u2069");TimePickerDialog picker=(TimePickerDialog)org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        picker.updateTime(9,20);picker.getButton(AlertDialog.BUTTON_POSITIVE).performClick();at(0);
        tap("שמירה ב־Tuya");AlertDialog dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        String msg=((TextView)dialog.findViewById(android.R.id.message)).getText().toString();
        assertTrue(msg.contains("ההדלקה תושבת זמנית"));assertTrue(msg.contains("אם ההדלקה פעילה או מושבתת"));
        assertTrue(msg.contains("09:05")&&msg.contains("09:20"));captureScheduleDialog("save-confirmation",dialog);
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();assertFalse(OfflineMode.busy());
        assertEquals("",prefs().getString("network.audit.v14",""));
    }
    @Test public void pairedRowAndDraftExplainActualLegacyBlockWithoutAWrite()throws Exception{
        RuntimeEnvironment.setQualifiers("he-rIL-w360dp-h720dp-xhdpi");
        start(false);new File(a.getNoBackupFilesDir(),"tuya-project-v1.bin").createNewFile();
        String mask="1000001";
        ScheduleBook.Rule on=new ScheduleBook.Rule("201","BY-123456789ab-ON",mask,ScheduleBook.ISRAEL,java.time.LocalTime.of(16,0),null,true,true);
        ScheduleBook.Rule off=new ScheduleBook.Rule("202","BY-123456789ab-OFF",mask,ScheduleBook.ISRAEL,java.time.LocalTime.of(20,0),null,false,true);
        ScheduleBook.Rule second=new ScheduleBook.Rule("301","",mask,ScheduleBook.ISRAEL,java.time.LocalTime.of(16,0),null,true,true);
        ScheduleBook classic=new ScheduleBook(java.util.Arrays.asList(on,off),false);
        ScheduleBook.LegacyCheck[] checks={ScheduleBook.LegacyCheck.UNREADABLE,ScheduleBook.LegacyCheck.ACTIVE_START};
        String[] cases={"read-failure","active-start"};
        for(int i=0;i<checks.length;i++){
            ScheduleBook.LegacyCheck check=checks[i];
            field("scheduleBook").set(a,classic.withLegacy(i==0?null:new ScheduleBook(java.util.Collections.singletonList(second),false)));
            field("scheduleFetched").setLong(a,SystemClock.elapsedRealtime());
            field("screen").set(a,"schedules");redraw();
            match("למה אי אפשר לערוך?");assertTrue(match(ScheduleDisplayCheck.INCOMPLETE).isShown());
            capture("legacy-"+cases[i],720,1440,64);
            expandSchedule("16:00");match("עריכה לא זמינה כאן");assertTrue(match(TimerEditor.MIRROR_UNVERIFIED).isShown());absent("עריכה");
            capture("edit-"+cases[i],720,1440,64);
            tap("תזמון חדש");((boolean[])field("draftDays").get(a))[2]=true;
            field("draftStart").set(a,java.time.LocalTime.of(11,10));field("draftEnd").set(a,java.time.LocalTime.of(13,40));redraw();
            tap("בדיקת הטיוטה");
            AlertDialog blocked=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();assertNotNull(blocked);
            String reason=((TextView)blocked.findViewById(android.R.id.message)).getText().toString();
            assertTrue(reason.contains(check.addBlocker()));assertTrue(reason.contains("לא נשלחה בקשה לשנות תזמון."));
            blocked.getButton(AlertDialog.BUTTON_POSITIVE).performClick();assertFalse(OfflineMode.busy());
        }
        assertEquals("",prefs().getString("network.audit.v14",""));
    }
    @Test public void overlapDialogNamesExistingWindowAndEarlyCutoffAndKeepsDraft()throws Exception{
        start(false);new File(a.getNoBackupFilesDir(),"tuya-project-v1.bin").createNewFile();
        String workdays="0110000";java.time.ZoneId zone=ScheduleBook.ISRAEL;
        scheduleFixture(PanelTimerTest.fixtureBook(
            new ScheduleBook.Rule("groupOn","BY-123456789ab-ON",workdays,zone,java.time.LocalTime.of(7,0),null,true,true),
            new ScheduleBook.Rule("groupOff","BY-123456789ab-OFF",workdays,zone,java.time.LocalTime.of(10,0),null,false,true)));
        tap("תזמונים");tap("תזמון חדש");((CheckBox)match("שני")).setChecked(true);
        field("draftStart").set(a,java.time.LocalTime.of(9,0));field("draftEnd").set(a,java.time.LocalTime.of(11,0));redraw();
        tap("שמירה ב־Tuya");AlertDialog dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        String msg=((TextView)dialog.findViewById(android.R.id.message)).getText().toString();
        assertTrue(msg.contains("תזמון קיים ביום שני"));assertTrue(msg.contains("07:00")&&msg.contains("10:00"));
        assertTrue(msg.contains("עלול לקטוע את החימום של התזמון החדש"));assertTrue(msg.contains("לא נשלחה בקשה"));
        captureScheduleDialog("overlap-blocked",dialog);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();at(0);match("שמירה ב־Tuya");
        assertFalse(OfflineMode.busy());assertEquals("",prefs().getString("network.audit.v14",""));
    }
    @Test public void enableConfirmationIncludesSameMinuteWarningFromExistingPair()throws Exception{
        start(false);new File(a.getNoBackupFilesDir(),"tuya-project-v1.bin").createNewFile();
        String days="0110000";java.time.ZoneId zone=ScheduleBook.ISRAEL;
        scheduleFixture(PanelTimerTest.fixtureBook(
            new ScheduleBook.Rule("onOne","BY-123456789ab-ON",days,zone,java.time.LocalTime.of(7,0),null,true,true),
            new ScheduleBook.Rule("offOne","BY-123456789ab-OFF",days,zone,java.time.LocalTime.of(10,0),null,false,true),
            new ScheduleBook.Rule("onTwo","BY-223456789ab-ON",days,zone,java.time.LocalTime.of(10,0),null,true,false),
            new ScheduleBook.Rule("offTwo","BY-223456789ab-OFF",days,zone,java.time.LocalTime.of(11,0),null,false,true)));
        tap("תזמונים");tap("מושבת");AlertDialog dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        String msg=((TextView)dialog.findViewById(android.R.id.message)).getText().toString();
        assertTrue(msg,msg.contains("לאותה שעה"));assertTrue(msg,msg.contains("אין ודאות באיזה סדר"));
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();at(0);assertEquals("",prefs().getString("network.audit.v14",""));
    }
    @Test public void mismatchedCutoffStillShowsExactOnOnlyPauseAndNoEdit()throws Exception{
        start(false);new File(a.getNoBackupFilesDir(),"tuya-project-v1.bin").createNewFile();
        java.time.ZoneId zone=ScheduleBook.ISRAEL;
        scheduleFixture(PanelTimerTest.fixtureBook(
            new ScheduleBook.Rule("groupOn","BY-123456789ab-ON","0110000",zone,java.time.LocalTime.of(7,0),null,true,true),
            new ScheduleBook.Rule("groupOff","BY-123456789ab-OFF","0000010",zone,java.time.LocalTime.of(10,0),null,false,true)));
        tap("תזמונים");expandSchedule("07:00");absent("עריכה");tap("השבתת הדלקה בלבד");
        AlertDialog dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        String msg=((TextView)dialog.findViewById(android.R.id.message)).getText().toString();
        assertTrue(msg.contains("לא נשלח שינוי לאף שורת כיבוי"));assertTrue(msg.contains("לא מכבה את הדוד עכשיו"));
        assertTrue(msg.contains("לא נמצא כיבוי שתואם"));captureScheduleDialog("stop-only-mismatch",dialog);
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();at(0);assertEquals("",prefs().getString("network.audit.v14",""));
    }
    @Test public void unresolvedIntentShowsReadOnlyRecoveryButNoNewConfirmation()throws Exception{
        start(false);new File(a.getNoBackupFilesDir(),"tuya-project-v1.bin").createNewFile();
        ScheduleBook empty=PanelTimerTest.fixtureBook();scheduleFixture(empty);
        ScheduleHistory h=new ScheduleHistory(a.getNoBackupFilesDir());ScheduleEvidence e=ScheduleEvidence.read(h);
        e.pending=new ScheduleEvidence.Pending(empty,null,new TimerEditor.Spec("test-off","0110000",null,java.time.LocalTime.of(10,0),false),null,false,System.currentTimeMillis());e.save(h);
        tap("תזמונים");match("בדיקת השינוי הקודם");match(ScheduleEvidence.PENDING_MESSAGE);
        tap("עזרה בשינוי שלא אומת");AlertDialog help=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        String instructions=((TextView)help.findViewById(android.R.id.message)).getText().toString();
        assertTrue(instructions.contains("Smart Life")&&instructions.contains("אל תמחקו")&&instructions.contains("מתג הפיזי"));
        assertTrue(instructions.contains("יצירת כיבוי")&&instructions.contains("10:00"));
        assertFalse(instructions.contains("test-off"));captureScheduleDialog("pending-help",help);
        help.getButton(AlertDialog.BUTTON_POSITIVE).performClick();at(0);
        android.content.ClipboardManager clipboard=(android.content.ClipboardManager)a.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
        String copied=clipboard.getPrimaryClip().getItemAt(0).getText().toString();
        assertTrue(copied.contains("יצירת כיבוי")&&copied.contains("10:00"));assertFalse(copied.contains("test-off"));
        assertNotNull(ScheduleEvidence.read(h).pending);match("לכיבוי חירום");
        tap("תזמון חדש");((CheckBox)match("שני")).setChecked(true);field("draftStart").set(a,java.time.LocalTime.of(7,0));field("draftEnd").set(a,java.time.LocalTime.of(9,0));redraw();
        tap("שמירה ב־Tuya");AlertDialog dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        String msg=((TextView)dialog.findViewById(android.R.id.message)).getText().toString();
        assertTrue(msg.contains(ScheduleEvidence.PENDING_MESSAGE));assertTrue(msg.contains("לא נשלחה בקשה לשנות תזמון"));
        captureScheduleDialog("pending-attempt",dialog);
        assertFalse(OfflineMode.busy());assertEquals("",prefs().getString("network.audit.v14",""));
    }
    @Test public void lostFinalAckFailureDialogHasBothStatesAndAPathToEmergencyOff()throws Exception{
        start(false);scheduleFixture(PanelTimerTest.syntheticMirroredBook(false));tap("תזמונים");
        var method=MainActivity.class.getDeclaredMethod("scheduleFailureDialog",String.class);method.setAccessible(true);
        method.invoke(a,TimerEditor.mutationFailure(new IOException("Synthetic lost final acknowledgement"),true));
        AlertDialog dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        String msg=((TextView)dialog.findViewById(android.R.id.message)).getText().toString();
        assertTrue(msg.contains("פעילה או מושבתת"));assertTrue(msg.contains("שתי השורות"));assertTrue(msg.contains("מתג הפיזי"));
        assertTrue(msg.contains("לחיצה ארוכה"));assertTrue(msg.contains("ביצוע פיזי לא אומת"));assertTrue(msg.contains("אינו מבטל הדלקות עתידיות"));
        captureScheduleDialog("lost-final-ack",dialog);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();at(0);match("כבה עכשיו");
        assertEquals("",prefs().getString("network.audit.v14",""));
    }
    @Test public void migrationPreservesExistingModeIntentAndDefaultsToOfflineForFreshInstall(){
        SharedPreferences p=prefs();OfflineMode.migrate(p,true);assertFalse(OfflineMode.isDemo(p));
        p.edit().clear().putString("homeView","home").apply();OfflineMode.migrate(p,true);assertTrue(OfflineMode.isDemo(p));
        p.edit().clear().apply();OfflineMode.migrate(p,false);assertTrue(OfflineMode.isDemo(p));
    }
}
