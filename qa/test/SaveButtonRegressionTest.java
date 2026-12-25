package il.boiler.demo;

import android.app.*;
import android.graphics.*;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowAlertDialog;
import java.io.*;
import java.time.*;
import java.lang.reflect.*;
import java.util.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(manifest=Config.NONE,sdk=34,qualifiers="he-rIL-w320dp-h640dp-xhdpi") @GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SaveButtonRegressionTest {
    private MainActivity a;
    @Before public void start()throws Exception{
        ContextSetup.setup();
        var controller=Robolectric.buildActivity(MainActivity.class);a=controller.get();
        a.setTheme(android.R.style.Theme_Material_Light_NoActionBar);controller.setup();
        new File(a.getNoBackupFilesDir(),"tuya-project-v1.bin").createNewFile(); // Never usable for network.
        field("scheduleBook").set(a,PanelTimerTest.fixtureBook());
        new ScheduleEvidence().save(new ScheduleHistory(a.getNoBackupFilesDir()));
        field("scheduleFetched").setLong(a,android.os.SystemClock.elapsedRealtime());
        tap("תזמונים");tap("תזמון חדש");
    }
    private static class ContextSetup {
        static void setup(){
            RuntimeEnvironment.getApplication().getApplicationInfo().flags|=android.content.pm.ApplicationInfo.FLAG_SUPPORTS_RTL;
            RuntimeEnvironment.getApplication().getSharedPreferences("demo",0).edit().putBoolean(OfflineMode.KEY,false).apply();
        }
    }
    private Field field(String name)throws Exception{Field f=MainActivity.class.getDeclaredField(name);f.setAccessible(true);return f;}
    private View root(){return a.findViewById(android.R.id.content);}
    private View find(View view,Class<?> kind,String text){
        if(kind.isInstance(view)&&(text==null||text.contentEquals(((TextView)view).getText())))return view;
        if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++){View found=find(group.getChildAt(i),kind,text);if(found!=null)return found;}}
        return null;
    }
    private void tap(String text){View target=find(root(),TextView.class,text);assertNotNull(text,target);assertTrue(text,target.performClick());}
    private void scrollDown(){
        View root=root();int w=View.MeasureSpec.makeMeasureSpec(640,View.MeasureSpec.EXACTLY), h=View.MeasureSpec.makeMeasureSpec(740,View.MeasureSpec.EXACTLY);
        root.measure(w,h);root.layout(0,0,640,740);
        ScrollView scroll=(ScrollView)find(root,ScrollView.class,null);scroll.scrollTo(0,1300);assertTrue(scroll.getScrollY()>0);
    }
    private String dialogMessage(){
        AlertDialog dialog=ShadowAlertDialog.getLatestAlertDialog();assertNotNull("Save must explain the failure without scrolling",dialog);assertTrue(dialog.isShowing());
        return ((TextView)dialog.findViewById(android.R.id.message)).getText().toString();
    }
    private AlertDialog alert(){AlertDialog dialog=ShadowAlertDialog.getLatestAlertDialog();assertNotNull(dialog);return dialog;}
    private void time(String label,int hour,int minute){
        tap(label+": בחירת שעה");TimePickerDialog picker=(TimePickerDialog)alert();
        picker.updateTime(hour,minute);assertTrue(picker.getButton(AlertDialog.BUTTON_POSITIVE).performClick());Shadows.shadowOf(Looper.getMainLooper()).idle();
    }
    private void date(LocalDate date){
        tap("תאריך: בחירה");DatePickerDialog picker=(DatePickerDialog)alert();
        picker.updateDate(date.getYear(),date.getMonthValue()-1,date.getDayOfMonth());
        assertTrue(picker.getButton(AlertDialog.BUTTON_POSITIVE).performClick());Shadows.shadowOf(Looper.getMainLooper()).idle();
    }
    private void captureDialog()throws IOException{
        File output=ScreenTest.screenshotOutput("boiler-save-feedback.png");if(output==null)return;
        View dialog=alert().getWindow().getDecorView();int w=600,h=450;
        dialog.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.AT_MOST));
        h=Math.min(h,dialog.getMeasuredHeight());dialog.layout(0,0,w,h);
        Bitmap bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(bitmap);canvas.drawColor(0xfff5f1eb);dialog.draw(canvas);
        try(FileOutputStream out=new FileOutputStream(output)){assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,out));}
    }
    @Test public void weeklySaveFromScrolledViewportExplainsMissingDay()throws Exception{
        scrollDown();View old=find(root(),ScrollView.class,null);tap("שמירה ב־Tuya");
        assertTrue(dialogMessage().contains("בחרו לפחות יום אחד."));
        assertSame(old,find(root(),ScrollView.class,null));assertTrue(((ScrollView)find(root(),ScrollView.class,null)).getScrollY()>0);
        captureDialog();
    }
    @Test public void oneOffSaveFromScrolledViewportExplainsMissingDate(){
        ((Switch)find(root(),Switch.class,"חד־פעמי")).setChecked(true);
        scrollDown();tap("שמירה ב־Tuya");assertTrue(dialogMessage().contains("בחרו תאריך."));
    }
    @Test public void validWeeklyPairOpensConfirmationFromPickers(){
        ((CheckBox)find(root(),CheckBox.class,"ראשון")).setChecked(true);
        ((CheckBox)find(root(),CheckBox.class,"רביעי")).setChecked(true);time("הדלקה",7,15);time("כיבוי",7,30);
        tap("שמירה ב־Tuya");String msg=dialogMessage();assertTrue(msg,msg.contains("ראשון, רביעי"));
        assertTrue(msg,msg.contains("07:15"));assertTrue(msg,msg.contains("07:30"));assertTrue(msg,msg.contains(TimerEditor.RISK));
        alert().getButton(AlertDialog.BUTTON_NEGATIVE).performClick();assertFalse(OfflineMode.busy());
    }
    @Test public void validOneOffPairOpensConfirmationFromPickers(){
        ((Switch)find(root(),Switch.class,"חד־פעמי")).setChecked(true);
        LocalDate day=LocalDate.now(ScheduleBook.ISRAEL).plusDays(2);date(day);time("הדלקה",8,15);time("כיבוי",8,30);
        tap("שמירה ב־Tuya");String msg=dialogMessage();String formatted=day.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.uuuu",Locale.US));
        assertTrue(msg,msg.contains(formatted));assertTrue(msg,msg.contains("08:15"));assertTrue(msg,msg.contains("08:30"));
        alert().getButton(AlertDialog.BUTTON_NEGATIVE).performClick();assertFalse(OfflineMode.busy());
    }
    @Test public void saveExplainsMissingConnectionInsteadOfDisabledButton(){
        assertTrue(new File(a.getNoBackupFilesDir(),"tuya-project-v1.bin").delete());tap("שמירה ב־Tuya");
        assertTrue(dialogMessage().contains("לא נשמרו פרטי חיבור"));assertFalse(OfflineMode.busy());
    }
    @Test public void saveExplainsPendingOperation(){
        assertTrue(OfflineMode.beginRead(a.getSharedPreferences("demo",0)));
        try{tap("שמירה ב־Tuya");assertTrue(dialogMessage().contains("פעולה קודמת עדיין מתבצעת"));}
        finally{OfflineMode.endRead();}
    }
}
