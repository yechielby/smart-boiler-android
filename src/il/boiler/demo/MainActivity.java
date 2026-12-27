package il.boiler.demo;

import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.time.*;
import java.util.*;

public final class MainActivity extends UiActivity {
    private static final String WATCH="watch.v14", ALARM="alarm.v14", MINUTES="minutes.v14";
    private static final String ATTEMPT="attempt.v14", ATTEMPT_WALL="attempt.wall.v14";
    private static final String AUDIT="network.audit.v14", ACK="control.note.v14", TOGETHER="start.together.v33";
    private static final String DISPLAY_TYPE="display.type", DISPLAY_NAME="display.name", DISPLAY_ICON="display.icon";
    private static final long POLL_MS=10000L;
    private static final Locale HE=Locale.forLanguageTag("he-IL");
    private static final Set<String> SECTIONS=new HashSet<>(Arrays.asList("cloud","settings","cloudKeys","cloudAudit","schedules","scheduleLogs","scheduleDraft","deviceIdentity"));
    final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable pulse=new Runnable(){public void run(){updateCloudLabels();updateModeSwitch();pollIfDue();handler.postDelayed(this,250);}};
    SharedPreferences prefs;
    String screen="cloud";
    LinearLayout body;
    private ScrollView pageScroll;
    boolean resumed;
    private boolean draftShown;
    PhoneKeys phoneKeys;
    TuyaClient cloudClient=new TuyaClient(this::recordAudit);
    final java.util.concurrent.ExecutorService cloudWorker=java.util.concurrent.Executors.newSingleThreadExecutor();
    TuyaClient.Snapshot snapshot;
    boolean cloudBusy, secretBusy;
    private long fetchedElapsed, lastCloudAttempt=-5000, nextPoll;
    private int failedPolls;
    private boolean controlReady;
    private String progress="", actionNote="";
    private DemoControl practice=new DemoControl();
    private ToneGenerator tone;
    private int cloudTicket;
    private String cloudError="";
    private TextView relayLabel,cloudAgeLabel,cloudTimerLabel,clockDigits,operationLabel,waitBanner;
    private Button shutdownCaution;
    private final Runnable dismissWait=()->{
        if(waitBanner!=null){waitBanner.setVisibility(View.GONE);View title=((FrameLayout)waitBanner.getParent()).getChildAt(0);title.setAlpha(1);title.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);}
    };
    private static final String CUTOFF_DETAIL="אין הבטחת כיבוי. סוף הספירה אינו אישור לכיבוי. המעקב פועל כשהאפליקציה פתוחה ומחוברת. במקרה של ספק כבו במתג הפיזי. Smart Life היא אפשרות שליטה נוספת, לא גיבוי לתקלה ברשת.";
    private final List<Button> controlButtons=new ArrayList<>();
    private Button refreshButton;
    private Button startButton,durationButton;
    private TextView dialHeading,dialMode,selectionCaption,clockCaption;
    private LinearLayout statusCard;
    private FrameLayout selectionFrame,clockFrame;
    private int identityType,identitySelectedIcon;
    private boolean timerVisible,identityShowTypes=true;
    private String identityDraft;
    private TextView durationHint;
    private LinearLayout durationPanel;
    private final DurationDial durationDial=new DurationDial();
    private static final int[] PRESETS={30,60,90,120};
    private final List<Button> presets=new ArrayList<>();
    private int paintedDuration=-1;
    final ScheduleScreens schedules=new ScheduleScreens(this);
    private ClockRing clockRing,selectionRing;
    private LinearLayout clockRow;
    private TextView selectionDigits;
    private float clockBaseSize,clockMaxWidth;
    private EditText keyClient,keySecret,keyDevice;
    private TextView keyError,modeWait;
    private Switch demoSwitch;
    @Override protected void attachBaseContext(Context base){Configuration cfg=new Configuration(base.getResources().getConfiguration());cfg.setLocale(HE);super.attachBaseContext(base.createConfigurationContext(cfg));}
    @Override public void onCreate(Bundle saved){super.onCreate(saved);
        getWindow().setStatusBarColor(GROUND);getWindow().setNavigationBarColor(GROUND);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        prefs=getSharedPreferences("demo",0);phoneKeys=new PhoneKeys(this);OfflineMode.migrate(prefs,phoneKeys.exists());
        new java.io.File(getNoBackupFilesDir(),"schedule-identity-v31.txt").delete(); // Left by 0.31 and 0.32.
        if(saved!=null&&SECTIONS.contains(saved.getString("screen")))screen=saved.getString("screen");
        if(saved!=null&&"scheduleDraft".equals(screen)&&saved.getBoolean("draft.editing")){
            screen="schedules";schedules.editingInterrupted();
        }
        if(saved!=null)durationDial.set(saved.getInt("duration.minutes",DurationDial.DEFAULT));
        if(saved!=null&&"deviceIdentity".equals(screen)){
            identityType=DeviceIdentity.type(saved.getInt("identity.type",displayType()));
            identitySelectedIcon=DeviceIdentity.icon(saved.getInt("identity.icon",prefs.getInt(DISPLAY_ICON,18)));
            identityDraft=saved.getString("identity.draft",displayName());
            identityShowTypes=saved.getBoolean("identity.types",true);
        }
        if(saved!=null&&demoMode())practice.restore(saved.getLong("practice.end"),saved.getLong("practice.duration"),saved.getLong("practice.changed",-1));
        render();
    }
    @Override protected void onSaveInstanceState(Bundle b){
        b.putString("screen",screen);b.putBoolean("draft.editing",schedules.editing());b.putInt("duration.minutes",durationDial.value());
        if("deviceIdentity".equals(screen)){b.putInt("identity.type",identityType);b.putInt("identity.icon",identitySelectedIcon);b.putString("identity.draft",identityDraft);b.putBoolean("identity.types",identityShowTypes);}
        if(demoMode()){b.putLong("practice.end",practice.deadline());b.putLong("practice.duration",practice.duration());b.putLong("practice.changed",practice.changedAt());}
        super.onSaveInstanceState(b);
    }
    @Override protected void onResume(){super.onResume();resumed=true;if("cloud".equals(screen)||prefs.getBoolean(WATCH,false))refreshCloud();else schedules.opened(screen);if(!demoMode()&&!prefs.getString(ALARM,"").isEmpty())soundAlarm();handler.post(pulse);}
    @Override protected void onPause(){resumed=false;handler.removeCallbacks(pulse);handler.removeCallbacks(dismissWait);dismissWait.run();super.onPause();}
    @Override protected void onDestroy(){cloudWorker.shutdown();if(tone!=null){tone.release();tone=null;}super.onDestroy();}
    @Override public void onBackPressed(){if(secretBusy)return;if("cloud".equals(screen))super.onBackPressed();else go(parentScreen());}
    boolean demoMode(){return OfflineMode.isDemo(prefs);}
    private String parentScreen(){
        if("settings".equals(screen)||"schedules".equals(screen))return "cloud";
        if("scheduleLogs".equals(screen)||"scheduleDraft".equals(screen))return "schedules";
        return "settings";
    }
    void go(String target){
        if(secretBusy)return;clearKeyInputs();screen=target;render();
        if("cloud".equals(screen))refreshCloud();
        schedules.opened(screen);
    }
    void render(){
        final int draftScroll="scheduleDraft".equals(screen)&&draftShown&&pageScroll!=null?pageScroll.getScrollY():0;
        handler.removeCallbacks(dismissWait);waitBanner=null;shutdownCaution=null;
        relayLabel=cloudAgeLabel=cloudTimerLabel=clockDigits=operationLabel=null;clockRing=selectionRing=null;clockRow=null;selectionDigits=null;controlButtons.clear();presets.clear();startButton=durationButton=null;refreshButton=null;durationHint=null;durationPanel=statusCard=null;selectionFrame=clockFrame=null;dialHeading=dialMode=selectionCaption=clockCaption=null;paintedDuration=-1;draftShown="scheduleDraft".equals(screen);keyClient=keySecret=keyDevice=null;keyError=null;demoSwitch=null;modeWait=null;
        if("cloudKeys".equals(screen))getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
        boolean home="cloud".equals(screen);
        LinearLayout shell=col();shell.setBackgroundColor(GROUND);
        if(demoMode()){
            TextView badge=label("מצב הדגמה",15,BROWN,true,true);badge.setBackground(bg(AMBER,20,0));badge.setPadding(d(10),d(home?2:6),d(10),d(home?2:6));
            LinearLayout.LayoutParams pin=new LinearLayout.LayoutParams(-1,-2);pin.setMargins(d(home?14:22),d(home?6:13),d(home?14:22),0);shell.addView(badge,pin);
        }
        ScrollView scroll=new ScrollView(this);pageScroll=scroll;scroll.setVerticalScrollBarEnabled(false);scroll.setFillViewport(true);scroll.setBackgroundColor(GROUND);scroll.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        body=col();body.setPadding(d(home?14:22),d(home?8:18),d(home?14:22),d(home?10:22));scroll.addView(body,new ScrollView.LayoutParams(-1,-2));shell.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));setContentView(shell);
        String alarm=demoMode()?"":prefs.getString(ALARM,"");
        if(!alarm.isEmpty()){
            LinearLayout alert=box(0xffffe3df,RED,12);body.addView(alert);
            TextView title=label("התראת דוד",22,RED,true,false);title.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_ASSERTIVE);alert.addView(title);
            TextView detail=label(alarm,17,RED,true,false);detail.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_ASSERTIVE);alert.addView(detail);
            addButton(alert,"הבנתי",WHITE,RED,RED,48,()->{prefs.edit().remove(ALARM).apply();render();});gap(body,12);
        }
        switch(screen){case "cloudKeys":cloudKeysPage();break;case "cloudAudit":cloudAuditPage();break;case "settings":settingsPage();break;case "deviceIdentity":identityPage();break;
            case "schedules":schedules.listPage();break;case "scheduleLogs":schedules.logsPage();break;case "scheduleDraft":schedules.draftPage();break;
            default:cloudPage();}
        if(draftScroll>0)scroll.post(()->{if(pageScroll==scroll)scroll.scrollTo(0,draftScroll);});
    }
    private void top(String title,String intro){heading(body,title,34);gap(body,5);body.addView(label(intro,18,MUTED,false,false));gap(body,14);}
    void back(String name){gap(body,18);addButton(body,name,WHITE,GREEN,LINE,56,()->go(parentScreen()));}
    private void settingsPage(){
        heading(body,"הגדרות",34);gap(body,14);
        addButton(body,"סוג המכשיר",WHITE,GREEN,LINE,54,this::openIdentity);gap(body,12);
        LinearLayout mode=box(WHITE,LINE,15);body.addView(mode);
        demoSwitch=new Switch(this);demoSwitch.setText("מצב הדגמה");demoSwitch.setTextSize(22);demoSwitch.setMinHeight(d(62));
        demoSwitch.setTextColor(INK);demoSwitch.setChecked(demoMode());mode.addView(demoSwitch);
        mode.addView(label("כל הלחצנים פועלים בהדמיה בטלפון בלבד. אין חיבור ל־Tuya.",17,MUTED,false,false));
        modeWait=label("המתינו לסיום הפעולה כדי להחליף מצב.",16,BROWN,false,false);mode.addView(modeWait);updateModeSwitch();
        demoSwitch.setOnCheckedChangeListener((v,on)->setDemoMode(on));gap(body,12);
        LinearLayout delay=box(WHITE,LINE,15);body.addView(delay);
        delay.addView(label("המתנה בין הדלקה לכיבוי",20,INK,true,false));
        delay.addView(label("לפחות דקה אחת, עד 15 דקות. חל על הפעלה וכיבוי רגילים, גם אחרי כיבוי דחוף.",16,MUTED,false,false));
        TextView minuteLabel=label(cooldownMinutes()+" דקות",18,GREEN,true,true);delay.addView(minuteLabel);
        SeekBar bar=new SeekBar(this);bar.setMin(1);bar.setMax(15);bar.setProgress(cooldownMinutes());
        bar.setContentDescription("זמן המתנה בדקות");bar.setMinHeight(d(50));bar.setEnabled(!cloudBusy);delay.addView(bar);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar v,int n,boolean user){if(user&&!cloudBusy){prefs.edit().putInt(MINUTES,n).apply();minuteLabel.setText(n+" דקות");}}
            public void onStartTrackingTouch(SeekBar v){} public void onStopTrackingTouch(SeekBar v){}
        });gap(body,12);
        addButton(body,"הגדרות חיבור",WHITE,GREEN,LINE,58,()->go("cloudKeys"));gap(body,8);
        addButton(body,"בדיקת החיבור",WHITE,GREEN,LINE,58,()->go("cloudAudit"));gap(body,8);
        back("חזרה למצב המתג");
    }
    private void updateModeSwitch(){
        if(demoSwitch==null)return;boolean busy=OfflineMode.busy()||secretBusy;demoSwitch.setEnabled(!busy);modeWait.setVisibility(busy?View.VISIBLE:View.GONE);
    }
    private void setDemoMode(boolean on){
        if(on&&prefs.getBoolean(WATCH,false)){
            demoSwitch.setOnCheckedChangeListener(null);demoSwitch.setChecked(false);
            demoSwitch.setOnCheckedChangeListener((v,checked)->setDemoMode(checked));
            new AlertDialog.Builder(this).setTitle("להפסיק מעקב ולעבור להדגמה?")
                .setMessage("מצב ההדגמה מפסיק את המעקב וההתראות מהאפליקציה. הוא לא מכבה את הדוד ולא מבטל טיימר במתג.")
                .setPositiveButton("מעבר להדגמה",(d,w)->applyDemoMode(true)).setNegativeButton("המשך מעקב",null).show();
            return;
        }
        applyDemoMode(on);
    }
    private void applyDemoMode(boolean on){
        if(secretBusy||!OfflineMode.setDemo(prefs,on)){render();return;}
        ++cloudTicket;practice=new DemoControl();schedules.reset();cloudBusy=false;cloudError="";progress="";actionNote="";snapshot=null;lastCloudAttempt=-5000;nextPoll=0;render();
        if(!on&&prefs.getBoolean(WATCH,false))refreshCloud();
    }
    private void cloudPage(){
        int type=displayType(),icon=DeviceIdentity.iconFor(type,prefs.getInt(DISPLAY_ICON,DeviceIdentity.TYPE_ICONS[DeviceIdentity.OTHER]));
        LinearLayout head=row();head.setGravity(Gravity.CENTER_VERTICAL);body.addView(head);
        ImageButton settings=iconButton("gear","הגדרות",()->go("settings"));
        ImageView symbol=identityIcon(DeviceIdentity.ICONS[icon],true);symbol.setBackground(bg(SOFT,12,LINE));symbol.setPadding(d(9),d(9),d(9),d(9));
        head.addView(symbol,new LinearLayout.LayoutParams(d(42),d(42)));
        LinearLayout names=col();LinearLayout.LayoutParams titleParams=new LinearLayout.LayoutParams(0,-2,1);titleParams.setMarginStart(d(10));head.addView(names,titleParams);
        heading(names,DeviceIdentity.title(type,displayName()),29);
        names.addView(label(demoMode()?"תרגול מקומי · לא שולט בדוד":"מצב המתג כפי שדווח ל־Tuya",14,MUTED,false,false));
        LinearLayout.LayoutParams gearParams=new LinearLayout.LayoutParams(d(48),d(48));gearParams.setMarginStart(d(8));head.addView(settings,gearParams);gap(body,5);
        boolean configured=phoneKeys.exists();
        statusCard=row();statusCard.setGravity(Gravity.CENTER_VERTICAL);statusCard.setPadding(d(10),d(4),d(6),d(4));body.addView(statusCard,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout descriptions=col();LinearLayout.LayoutParams details=new LinearLayout.LayoutParams(0,-2,1);details.setMarginEnd(d(7));statusCard.addView(descriptions,details);
        relayLabel=label("",17,INK,true,false);relayLabel.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);descriptions.addView(relayLabel);
        cloudAgeLabel=label("",13,MUTED,false,false);descriptions.addView(cloudAgeLabel);
        if(demoMode()||configured){
            refreshButton=button("רענן",14,WHITE,GREEN,LINE,48,()->{if(demoMode())requestControl(BoilerControl.Action.READ);else refreshCloud();});
            refreshButton.setContentDescription("רענון מצב המכשיר");
            refreshButton.setCompoundDrawablesRelativeWithIntrinsicBounds(new DeviceIcons("refresh",d(19)),null,null,null);
            refreshButton.setCompoundDrawablePadding(d(4));refreshButton.setPadding(d(8),d(8),d(8),d(8));
            statusCard.addView(refreshButton,new LinearLayout.LayoutParams(-2,-2));
        }
        android.content.res.Configuration cfg=getResources().getConfiguration();
        int width=cfg.screenWidthDp;boolean compact=width<350||cfg.screenHeightDp<680||cfg.fontScale>1.25f;
        shutdownCaution=button("!  כיבוי לא מובטח",14,AMBER,BROWN,0,48,this::showShutdownDetails);
        // Leave space between the painted cards without shrinking the warning's touch target.
        shutdownCaution.setBackground(new android.graphics.drawable.InsetDrawable(shutdownCaution.getBackground(),0,d(7),0,d(3)));
        shutdownCaution.setPadding(d(10),d(10),d(10),d(6));
        shutdownCaution.setContentDescription("כיבוי לא מובטח. פרטי אזהרת הכיבוי");
        body.addView(shutdownCaution,new LinearLayout.LayoutParams(-1,-2));
        gap(body,5);
        LinearLayout actionArea=col();
        buildHomeActions(actionArea);
        LinearLayout card=box(WHITE,LINE,compact?6:10);body.addView(card);
        FrameLayout titleZone=new FrameLayout(this);card.addView(titleZone,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout titleRow=row();titleRow.setGravity(Gravity.CENTER_VERTICAL);titleRow.setMinimumHeight(d(32));titleZone.addView(titleRow,new FrameLayout.LayoutParams(-1,-2));
        dialHeading=label("משך חימום",16,INK,true,false);titleRow.addView(dialHeading,new LinearLayout.LayoutParams(0,-2,1));
        dialMode=label("בחירה בלבד",12,GREEN,true,true);dialMode.setPadding(d(8),d(3),d(8),d(3));titleRow.addView(dialMode,new LinearLayout.LayoutParams(-2,-2));
        int dialSize=Math.min(compact?(cfg.fontScale>1.25f?184:174):238,Math.max(150,width-58));
        FrameLayout dialZone=new FrameLayout(this);card.addView(dialZone,new LinearLayout.LayoutParams(-1,d(dialSize)));
        FrameLayout dial=new FrameLayout(this);dialZone.addView(dial,new FrameLayout.LayoutParams(d(dialSize),d(dialSize),Gravity.CENTER));
        String centerName=DeviceIdentity.dialTitle(type,displayName());
        selectionFrame=addDialFace(dial,dialSize,centerName,true);
        clockFrame=addDialFace(dial,dialSize,centerName,false);
        waitBanner=label("",13,WHITE,true,true);waitBanner.setGravity(Gravity.CENTER);waitBanner.setBackground(bg(GREEN,14,0));waitBanner.setPadding(d(8),d(2),d(8),d(2));
        waitBanner.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);waitBanner.setVisibility(View.GONE);
        FrameLayout.LayoutParams waitParams=new FrameLayout.LayoutParams(-1,-1,Gravity.TOP|Gravity.CENTER_HORIZONTAL);
        waitParams.setMargins(0,0,0,0);titleZone.addView(waitBanner,waitParams);
        durationPanel=col();card.addView(durationPanel);
        durationHint=label("",13,MUTED,false,true);durationPanel.addView(durationHint);
        LinearLayout presetRow=null;
        for(int i=0;i<PRESETS.length;i++){
            if(i==0||i==2&&(width<300||cfg.fontScale>1.4f)){presetRow=row();durationPanel.addView(presetRow);}
            int minutes=PRESETS[i];Button p=button(Integer.toString(minutes),18,WHITE,GREEN,LINE,48,()->selectDuration(minutes));
            p.setContentDescription("בחירת "+durationText(minutes));
            p.setAccessibilityDelegate(new View.AccessibilityDelegate(){
                @Override public void onInitializeAccessibilityNodeInfo(View host,android.view.accessibility.AccessibilityNodeInfo info){
                    super.onInitializeAccessibilityNodeInfo(host,info);info.setClassName(RadioButton.class.getName());info.setCheckable(true);info.setChecked(p.isSelected());
                }
            });
            addAction(presetRow,p,1);presets.add(p);
        }
        durationButton=button("הזנה מדויקת",13,WHITE,GREEN,0,44,this::chooseExactDuration);durationPanel.addView(durationButton,new LinearLayout.LayoutParams(-1,-2));
        cloudTimerLabel=label("",12,MUTED,false,true);card.addView(cloudTimerLabel);
        // The buttons always follow the dial. Where they could fall below the fold, they stay pinned under the scrolling page.
        boolean pinned=width<350||cfg.screenHeightDp<(cfg.fontScale>1.35f?800:680);
        if(pinned){
            actionArea.setPadding(d(14),d(5),d(14),0);
            ((LinearLayout)pageScroll.getParent()).addView(actionArea,new LinearLayout.LayoutParams(-1,-2));
        }else{gap(body,5);body.addView(actionArea);}
        if(!demoMode()&&configured&&!controlReady)body.addView(label("לחצני השליטה זמינים רק למתג שהותאם לאפליקציה.",14,MUTED,false,true));
        if(!demoMode()&&!configured){gap(body,4);addButton(body,"הגדרות חיבור",WHITE,GREEN,LINE,48,()->go("cloudKeys"));}
        gap(body,5);
        Button timing=button("תזמונים",17,WHITE,GREEN,LINE,48,()->go("schedules"));
        timing.setCompoundDrawablesRelativeWithIntrinsicBounds(new DeviceIcons("clock",d(22)),null,null,null);
        timing.setCompoundDrawablePadding(d(8));body.addView(timing,new LinearLayout.LayoutParams(-1,-2));
        operationLabel=label("",14,INK,true,false);operationLabel.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);body.addView(operationLabel);
        updateCloudLabels();updateControlButtons();
    }
    private void buildHomeActions(LinearLayout area){
        LinearLayout actions=row();area.addView(actions);
        startButton=button(startText(),15,GREEN,WHITE,0,48,this::startSelected);addAction(actions,startButton,1.45f);
        clockRow=row();addAction(actions,clockRow,1.65f);
        addAction(clockRow,dialButton("+","הוסף 5 דקות",BoilerControl.Action.EXTEND),1);
        addAction(clockRow,dialButton("−","הורד 5 דקות",BoilerControl.Action.SHORTEN),1);
        Button off=button("כבה עכשיו",15,WHITE,RED,LINE,48,()->requestControl(BoilerControl.Action.OFF));addAction(actions,off,1);controlButtons.add(off);
        off.setOnLongClickListener(v->{requestControl(BoilerControl.Action.EMERGENCY);return true;});
        off.setAccessibilityDelegate(new View.AccessibilityDelegate(){
            @Override public void onInitializeAccessibilityNodeInfo(View host,android.view.accessibility.AccessibilityNodeInfo info){
                super.onInitializeAccessibilityNodeInfo(host,info);
                if(host.isEnabled())info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(
                    android.view.accessibility.AccessibilityNodeInfo.ACTION_LONG_CLICK,"שליחת כיבוי דחוף"));
            }
        });
        area.addView(label("לחיצה ארוכה: כיבוי בלי להמתין.",12,MUTED,false,true));gap(area,4);
    }
    private void showShutdownDetails(){
        new AlertDialog.Builder(this).setTitle("כיבוי לא מובטח").setMessage(CUTOFF_DETAIL)
            .setPositiveButton("הבנתי",null).show();
    }
    private void showWaitNotice(long seconds){
        if(waitBanner==null||seconds<=0||!resumed||!"cloud".equals(screen))return;
        handler.removeCallbacks(dismissWait);
        String message=seconds==1?"יש להמתין עוד שנייה":"יש להמתין עוד "+seconds+" שניות";
        View zone=(View)waitBanner.getParent();android.graphics.Rect visible=new android.graphics.Rect();
        if(!zone.getLocalVisibleRect(visible)||visible.top!=0||visible.height()<zone.getHeight()){
            waitBanner.setVisibility(View.GONE);Toast.makeText(this,message,Toast.LENGTH_LONG).show();return;
        }
        View title=((FrameLayout)zone).getChildAt(0);title.setAlpha(0);title.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        waitBanner.setText(message);waitBanner.setVisibility(View.VISIBLE);
        int timeout=4000;
        android.view.accessibility.AccessibilityManager manager=(android.view.accessibility.AccessibilityManager)getSystemService(ACCESSIBILITY_SERVICE);
        if(Build.VERSION.SDK_INT>=29&&manager!=null)timeout=manager.getRecommendedTimeoutMillis(timeout,android.view.accessibility.AccessibilityManager.FLAG_CONTENT_TEXT);
        handler.postDelayed(dismissWait,timeout);
    }
    private FrameLayout addDialFace(FrameLayout stack,int size,String name,boolean picker){
        FrameLayout face=new FrameLayout(this);stack.addView(face,new FrameLayout.LayoutParams(-1,-1));
        ClockRing ring=new ClockRing(this,picker,durationDial,new ClockRing.Picker(){
            public boolean canPick(){return canPickDuration();}
            public void changed(){updateDurationControls();}
            public void chooseExact(){chooseExactDuration();}
        });face.addView(ring,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout centered=col();centered.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams center=new FrameLayout.LayoutParams(d(size*.60f),-2,Gravity.CENTER);if(size<200)center.bottomMargin=d(2);else center.topMargin=d(5);face.addView(centered,center);
        TextView title=label(name,16,INK,true,true);title.setMaxLines(1);title.setEllipsize(android.text.TextUtils.TruncateAt.END);centered.addView(title,new LinearLayout.LayoutParams(-1,-2));
        TextView digits=label(picker?"0":"לא ידוע",picker?42:35,picker?GREEN:RUN,true,true);
        digits.setTextDirection(View.TEXT_DIRECTION_LTR);digits.setMaxLines(1);digits.setIncludeFontPadding(false);
        digits.setTypeface(Typeface.create("sans-serif-condensed",Typeface.BOLD));
        float base=Math.min(picker?42f:35f,(size*.59f)/(picker?3.4f:4.15f)/Math.max(1f,getResources().getConfiguration().fontScale));
        digits.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP,base);centered.addView(digits,new LinearLayout.LayoutParams(-1,-2));
        TextView hint=label(picker?"לא נבחר משך":"זמן משוער שנותר",12,MUTED,true,true);hint.setMaxLines(2);
        if(size<200){hint.setIncludeFontPadding(false);hint.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP,Math.min(12f,12f/Math.max(1f,getResources().getConfiguration().fontScale)));}
        centered.addView(hint,new LinearLayout.LayoutParams(-1,-2));
        if(picker){selectionRing=ring;selectionDigits=digits;selectionCaption=hint;digits.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);hint.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);}
        else{clockRing=ring;clockDigits=digits;clockCaption=hint;clockBaseSize=digits.getTextSize();clockMaxWidth=d(size*.59f);}
        return face;
    }
    private void addAction(LinearLayout row,View child,float weight){
        boolean horizontal=row.getOrientation()==LinearLayout.HORIZONTAL;
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(horizontal?0:-1,-2,horizontal?weight:0);
        if(horizontal){params.setMarginStart(d(2));params.setMarginEnd(d(2));}else params.bottomMargin=d(4);
        row.addView(child,params);
    }
    private int displayType(){return DeviceIdentity.type(prefs.getInt(DISPLAY_TYPE,0));}
    private String displayName(){return DeviceIdentity.name(prefs.getString(DISPLAY_NAME,""));}
    private ImageButton iconButton(String id,String name,Runnable action){
        ImageButton button=new ImageButton(this);button.setImageDrawable(new DeviceIcons(id,d(24)));button.setScaleType(ImageView.ScaleType.CENTER);
        button.setContentDescription(name);button.setOnClickListener(v->action.run());
        button.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x23000000),bg(WHITE,11,LINE),null));
        return button;
    }
    private ImageView identityIcon(String id,boolean decorative){
        ImageView image=new ImageView(this);image.setImageDrawable(new DeviceIcons(id,d(24)));image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        if(decorative)image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return image;
    }
    private void openIdentity(){
        identityType=displayType();identitySelectedIcon=DeviceIdentity.icon(prefs.getInt(DISPLAY_ICON,18));identityDraft=displayName();identityShowTypes=true;go("deviceIdentity");
    }
    private void identityPage(){
        boolean custom=identityType==DeviceIdentity.OTHER&&!identityShowTypes;
        heading(body,custom?"שם ואייקון משלכם":"סוג המכשיר",30);gap(body,5);
        body.addView(label(custom?"אחר · התאמת תצוגה":"איך תרצו שהמכשיר יופיע באפליקציה?",15,MUTED,false,false));gap(body,10);
        LinearLayout note=box(SOFT,LINE,10);body.addView(note);
        note.addView(label("שינוי תצוגה בלבד",16,INK,true,false));
        note.addView(label("לא מחבר מכשיר חדש ולא משנה את פעולת המתג.",13,MUTED,false,false));gap(body,9);
        LinearLayout card=box(WHITE,LINE,11);body.addView(card);
        if(!custom){
        heading(card,"בחרו סוג לתצוגה",16);gap(card,5);
        LinearLayout types=col();card.addView(types);
        List<LinearLayout> typeRows=new ArrayList<>();List<TextView> marks=new ArrayList<>();
        for(int idx=0;idx<DeviceIdentity.TYPES.length;idx++){
            final int choice=idx;
            LinearLayout entry=row();entry.setGravity(Gravity.CENTER_VERTICAL);entry.setMinimumHeight(d(48));entry.setPadding(d(8),d(4),d(8),d(4));entry.setFocusable(true);
            LinearLayout.LayoutParams ep=new LinearLayout.LayoutParams(-1,-2);ep.bottomMargin=d(4);types.addView(entry,ep);
            ImageView img=identityIcon(DeviceIdentity.ICONS[DeviceIdentity.TYPE_ICONS[idx]],true);entry.addView(img,new LinearLayout.LayoutParams(d(24),d(24)));
            TextView typeName=label(DeviceIdentity.TYPES[idx],15,INK,true,false);typeName.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(0,-2,1);tp.setMarginStart(d(8));entry.addView(typeName,tp);
            TextView marked=label("",12,GREEN,true,true);marked.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);entry.addView(marked);
            entry.setContentDescription(DeviceIdentity.TYPES[idx]);entry.setAccessibilityDelegate(choiceAccessibility());
            entry.setOnClickListener(v->{identityType=choice;identityShowTypes=choice!=DeviceIdentity.OTHER;render();});typeRows.add(entry);marks.add(marked);
        }
        for(int i=0;i<typeRows.size();i++){
            boolean on=identityType==i;LinearLayout entry=typeRows.get(i);entry.setSelected(on);
            entry.setBackground(bg(on?SOFT:WHITE,12,on?0xff86af9f:LINE));marks.get(i).setText(on?"נבחר":"○");
        }
        }
        gap(card,6);
        TextView nameLabel=label("שם לתצוגה",16,INK,true,false);card.addView(nameLabel);
        EditText name=new EditText(this);name.setId(View.generateViewId());nameLabel.setLabelFor(name.getId());name.setTextSize(17);name.setSingleLine();name.setHorizontallyScrolling(false);name.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);name.setTextColor(INK);name.setHintTextColor(MUTED);name.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);name.setMinHeight(d(48));name.setPadding(d(10),d(4),d(10),d(4));name.setBackground(bg(WHITE,11,LINE));
        name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(40)});
        name.setHint(identityType==DeviceIdentity.OTHER?"לדוגמה: משאבת השקיה":DeviceIdentity.title(identityType,""));
        name.setText(identityDraft);card.addView(name,new LinearLayout.LayoutParams(-1,-2));
        if(custom){
            gap(card,9);heading(card,"גלריית אייקונים",16);gap(card,4);
            int columns=getResources().getConfiguration().screenWidthDp<360?4:5;
            LinearLayout tiles=null;List<ImageView> choices=new ArrayList<>();
            for(int i=0;i<DeviceIdentity.ICONS.length;i++){
                if(i%columns==0){tiles=row();card.addView(tiles);}
                final int selected=i;ImageView tile=identityIcon(DeviceIdentity.ICONS[i],false);
                tile.setPadding(d(10),d(8),d(10),d(8));tile.setMinimumHeight(d(48));tile.setFocusable(true);
                tile.setContentDescription(DeviceIdentity.LABELS[i]);tile.setAccessibilityDelegate(choiceAccessibility());
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,d(48),1);lp.setMargins(d(2),d(2),d(2),d(2));tiles.addView(tile,lp);choices.add(tile);
                tile.setOnClickListener(v->{identitySelectedIcon=selected;int scroll=pageScroll.getScrollY();render();pageScroll.post(()->pageScroll.scrollTo(0,scroll));});
            }
            for(int i=0;i<choices.size();i++){boolean on=identitySelectedIcon==i;ImageView tile=choices.get(i);tile.setSelected(on);tile.setBackground(bg(on?SOFT:WHITE,11,on?0xff218066:LINE));}
        }
        gap(card,8);heading(card,"תצוגה מקדימה",13);gap(card,3);
        LinearLayout preview=row();preview.setGravity(Gravity.CENTER_VERTICAL);card.addView(preview);
        ImageView picture=identityIcon(DeviceIdentity.ICONS[DeviceIdentity.iconFor(identityType,identitySelectedIcon)],true);
        picture.setBackground(bg(SOFT,9,LINE));picture.setPadding(d(6),d(6),d(6),d(6));preview.addView(picture,new LinearLayout.LayoutParams(d(34),d(34)));
        TextView previewName=label(DeviceIdentity.title(identityType,identityDraft),16,INK,true,false);
        LinearLayout.LayoutParams previewParams=new LinearLayout.LayoutParams(0,-2,1);previewParams.setMarginStart(d(8));preview.addView(previewName,previewParams);
        name.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){identityDraft=s.toString();previewName.setText(DeviceIdentity.title(identityType,identityDraft));}
            public void afterTextChanged(android.text.Editable value){}
        });
        gap(body,9);addButton(body,"שמירת תצוגה",GREEN,WHITE,0,52,()->{
            String clean=DeviceIdentity.name(identityDraft);
            if(identityType==DeviceIdentity.OTHER&&clean.isEmpty()){name.requestFocus();name.setError("הזינו שם לתצוגה.");return;}
            prefs.edit().putInt(DISPLAY_TYPE,identityType).putString(DISPLAY_NAME,clean).putInt(DISPLAY_ICON,identitySelectedIcon).apply();
            go("settings");
        });
        if(custom){gap(body,8);addButton(body,"חזרה לסוגי מכשירים",WHITE,GREEN,LINE,52,()->{identityShowTypes=true;render();});}
        else back("חזרה להגדרות");
        body.setFocusableInTouchMode(true);body.requestFocus();getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
    }
    private View.AccessibilityDelegate choiceAccessibility(){
        return new View.AccessibilityDelegate(){
            @Override public void onInitializeAccessibilityNodeInfo(View host,android.view.accessibility.AccessibilityNodeInfo info){
                super.onInitializeAccessibilityNodeInfo(host,info);info.setClassName(RadioButton.class.getName());info.setCheckable(true);info.setChecked(host.isSelected());
            }
        };
    }
    private void updateControlButtons(){
        boolean enabled=demoMode()||controlReady&&!cloudBusy&&!secretBusy;
        for(Button b:controlButtons){b.setEnabled(enabled);b.setAlpha(enabled?1f:.55f);}
        updateDurationControls();
        if(refreshButton!=null)setControlEnabled(refreshButton,!cloudBusy);
    }
    private boolean runningForDuration(){
        return demoMode()?practice.remaining(SystemClock.elapsedRealtime())>0:snapshot!=null&&Boolean.TRUE.equals(snapshot.relay);
    }
    private boolean canPickDuration(){return !runningForDuration()&&(demoMode()||!cloudBusy&&!secretBusy);}
    static String durationText(int minutes){return minutes==1?"דקה אחת":minutes+" דקות";}
    private String startText(){return durationDial.value()==0?"בחרו משך לפני הדלקה":durationDial.value()==1?"הדלק לדקה אחת":"הדלק ל־"+durationText(durationDial.value());}
    private void updateDurationControls(){
        if(startButton==null||durationButton==null)return;
        boolean running=runningForDuration(),pick=!running&&(demoMode()||!cloudBusy&&!secretBusy);int value=durationDial.value();
        int show=running?View.GONE:View.VISIBLE;
        boolean modeChanged=clockFrame.getVisibility()!=(running?View.VISIBLE:View.GONE)||dialMode.getTag()==null;
        durationPanel.setVisibility(show);startButton.setVisibility(show);selectionFrame.setVisibility(show);
        clockFrame.setVisibility(running?View.VISIBLE:View.GONE);clockRow.setVisibility(running?View.VISIBLE:View.GONE);
        if(modeChanged){
            dialMode.setTag(Boolean.valueOf(running));
            statusCard.setBackground(bg(running?WARM:0xffeaeae3,13,0));
            dialMode.setBackground(bg(running?WARM:SOFT,12,0));dialMode.setTextColor(running?RUN:GREEN);
            
        }
        textIfChanged(dialHeading,running?(timerVisible?"זמן חימום שנותר":"מצב המתג"):"משך חימום");
        textIfChanged(dialMode,running?(timerVisible?"ספירה פעילה":"ספירה לא זמינה"):"בחירה בלבד");
        setControlEnabled(startButton,value>0&&pick&&(demoMode()||phoneKeys.exists()&&controlReady));
        setControlEnabled(durationButton,pick);
        textIfChanged(startButton,startText());
        textIfChanged(selectionDigits,Integer.toString(value));
        textIfChanged(selectionCaption,value==0?"לא נבחר משך":value==DurationDial.DIAL_MAX?"שעתיים נבחרו":value>DurationDial.DIAL_MAX?"מעל טווח החוגה":"דקות נבחרו");
        String hint=value==0?"גררו את הידית או בחרו מספר דקות.":value>DurationDial.DIAL_MAX?"משך מדויק מחוץ לחוגה. הבחירה לא מפעילה את הדוד.":"בחירת דקות לא מפעילה את הדוד.";
        textIfChanged(durationHint,hint);
        for(int i=0;i<presets.size();i++){
            Button p=presets.get(i);setControlEnabled(p,pick);
            if(paintedDuration!=value){boolean chosen=value==PRESETS[i];p.setSelected(chosen);p.setTextColor(chosen?WHITE:GREEN);p.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x23000000),bg(chosen?GREEN:0xfff2f7f3,13,chosen?0:LINE),null));}
        }
        paintedDuration=value;
        if(selectionRing!=null)selectionRing.selection(pick,DurationDial.degrees(value),value);
    }
    private static void setControlEnabled(View v,boolean enabled){
        if(v.isEnabled()!=enabled)v.setEnabled(enabled);
        float opacity=enabled?1f:.55f;if(v.getAlpha()!=opacity)v.setAlpha(opacity);
    }
    private void selectDuration(int minutes){
        if(canPickDuration()&&durationDial.set(minutes))updateDurationControls();
    }
    private void chooseExactDuration(){
        if(!canPickDuration())return;
        LinearLayout fields=col();fields.setPadding(d(24),d(5),d(24),0);
        EditText input=new EditText(this);input.setSingleLine();input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(4)});
        TextView units=label("דקות (1 עד 1440)",17,INK,false,false);input.setId(View.generateViewId());units.setLabelFor(input.getId());
        input.setText(durationDial.value()==0?"":Integer.toString(durationDial.value()));input.setSelectAllOnFocus(true);input.setTextDirection(View.TEXT_DIRECTION_LTR);
        fields.addView(units);fields.addView(input);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("בחירת משך חימום").setView(fields)
            .setNegativeButton("ביטול",null).setPositiveButton("בחירה",null).create();
        dialog.show();dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            int value;
            try{value=Integer.parseInt(input.getText().toString().trim());}catch(NumberFormatException e){value=0;}
            if(!DurationDial.valid(value)){input.setError("הזינו בין 1 ל־1440 דקות.");return;}
            if(!canPickDuration()){input.setError("בחירת משך זמינה כשהמתג אינו מדווח כדולק והאפליקציה פנויה.");return;}
            selectDuration(value);dialog.dismiss();
        });
    }
    private void startSelected(){
        if(!canPickDuration())return;
        final int minutes=durationDial.value();if(!DurationDial.valid(minutes))return;
        final long selectedSeconds=60L*minutes;
        if(minutes>120&&!demoMode()){
            new AlertDialog.Builder(this).setTitle("להדליק ל־"+durationText(minutes)+"?")
                .setMessage("נבחר זמן ארוך יותר מהבחירות המהירות. אין הבטחת כיבוי; ודאו שאפשר לכבות במתג הפיזי.")
                .setNegativeButton("ביטול",null).setPositiveButton("הדלק",(d,w)->requestControl(BoilerControl.Action.ON,selectedSeconds)).show();
        }else requestControl(BoilerControl.Action.ON,selectedSeconds);
    }
    private Button dialButton(String glyph,String description,BoilerControl.Action action){
        Button b=button(glyph,24,WHITE,GREEN,LINE,48,()->requestControl(action));
        b.setPadding(0,0,0,0);b.setGravity(Gravity.CENTER);b.setContentDescription(description);controlButtons.add(b);return b;
    }
    private void requestControl(BoilerControl.Action action){requestControl(action,BoilerControl.START);}
    private void requestControl(BoilerControl.Action action,long selectedSeconds){
        handler.removeCallbacks(dismissWait);dismissWait.run();
        if(demoMode()){
            boolean confirm=practice.apply(action,SystemClock.elapsedRealtime(),cooldownMinutes()*60000L,selectedSeconds);
            updateCloudLabels();
            showWaitNotice(practice.waitSeconds());
            if(confirm)confirmShortenOff(true);
            return;
        }
        if((action==BoilerControl.Action.ON||action==BoilerControl.Action.EXTEND||action==BoilerControl.Action.SHORTEN)&&!prefs.getBoolean(ACK,false)){
            new AlertDialog.Builder(this).setTitle("לפני הדלקה או שינוי טיימר")
                .setMessage("אין כיבוי מובטח. ההדלקה והספירה נשלחות יחד, והאפליקציה בודקת ששתיהן נקלטו. אם הבדיקה נקטעת, הדוד עלול להישאר דולק. טיימר שנקלט בזמן שהמתג כבוי עלול דווקא להדליק אותו בסוף הספירה. אל תשנו את מצב המתג ממקום אחר בזמן פקודה. המעקב פועל רק כשהאפליקציה פתוחה ומחוברת. ודאו שאפשר לכבות במתג הפיזי.")
                .setPositiveButton("הבנתי, המשך",(d,w)->{prefs.edit().putBoolean(ACK,true).apply();runCloud(action,selectedSeconds);})
                .setNegativeButton("ביטול",null).show();
        }else runCloud(action,selectedSeconds);
    }
    private void confirmShortenOff(boolean demo){
        new AlertDialog.Builder(this).setTitle(demo?"לכבות בהדמיה?":"לכבות את הדוד עכשיו?")
            .setMessage(demo?"אחרי הפחתת 5 דקות תישאר פחות מדקה. אפשר לכבות בהדמיה או להשאיר את הטיימר בלי שינוי."
                :"אחרי הפחתת 5 דקות תישאר פחות מדקה. אפשר לבקש כיבוי עכשיו או להשאיר את הטיימר בלי שינוי. הכיבוי כפוף לזמן ההמתנה.")
            .setPositiveButton(demo?"כבה בהדמיה":"בקש כיבוי",(d,w)->{if(demo==demoMode())requestControl(BoilerControl.Action.SHORTEN_OFF);})
            .setNegativeButton("השאר טיימר",null).show();
    }
    private static void textIfChanged(TextView v,String s){if(v!=null&&!s.contentEquals(v.getText()))v.setText(s);}
    private void updateCloudLabels(){
        if(relayLabel==null)return;
        String unknown=displayType()==0&&displayName().isEmpty()?"מצב הדוד לא ידוע":"מצב המכשיר לא ידוע";
        String relayText=unknown,age="",timer="",clock="לא ידוע",dialDescription=unknown;float remainingMinutes=-1;long seconds=-1;boolean knownOff=false;
        if(demoMode()){
            long remaining=practice.remaining(SystemClock.elapsedRealtime());
            knownOff=remaining<=0;
            age="אין חיבור ל־Tuya במצב הדגמה.";
            relayText=remaining>0?"בהדמיה: המתג דולק":"בהדמיה: המתג כבוי";
            if(remaining>0){clock=digits((remaining+999)/1000);dialDescription=null;remainingMinutes=remaining/60000f;seconds=(remaining+999)/1000;timer="ספירה מקומית";}
            else {clock="כבוי";dialDescription="בהדמיה: כבוי";}
        }
        else if(!phoneKeys.exists()&&snapshot==null){relayText="טרם הוגדר חיבור";}
        else if(snapshot==null){if(cloudBusy){relayText="קורא מצב…";}else age=cloudError;}
        else {
            long elapsed=Math.max(0,SystemClock.elapsedRealtime()-fetchedElapsed);
            boolean timestampOk=snapshot.hasRelay();
            boolean resolved=timestampOk&&cloudError.isEmpty();
            boolean timerFresh=resolved&&elapsed<=35000&&snapshot.timerMillis>0&&Boolean.TRUE.equals(snapshot.relay);
            boolean fresh=resolved&&!cloudBusy&&(snapshot.serviceTime-snapshot.relayTime+elapsed<=300000||timerFresh);
            if(fresh){
                knownOff=Boolean.FALSE.equals(snapshot.relay);
                clock=Boolean.TRUE.equals(snapshot.relay)?"דולק":"כבוי";
                relayText="דווח: המתג "+clock;dialDescription="לפי דיווח המתג: "+clock;
            }
            if(timestampOk){
                String last=Boolean.TRUE.equals(snapshot.relay)?"דולק":"כבוי";
                age=(fresh?"זמן דיווח: ":"דיווח אחרון: "+last+", ")+bidi(iso("dd.MM HH:mm:ss",snapshot.relayTime));
                age+="\nרענון: "+bidi(iso("HH:mm:ss",snapshot.serviceTime));
            }else if(cloudError.isEmpty())age="זמן הדיווח של המתג אינו זמין.";
            if(!cloudBusy&&!cloudError.isEmpty())age+=(age.isEmpty()?"":"\n")+cloudError;
            if(timerFresh&&!cloudBusy){
                long remainingMs=Math.max(0,snapshot.timerMillis-elapsed);
                clock=digits((remainingMs+999)/1000);dialDescription=null;remainingMinutes=remainingMs/60000f;seconds=(remainingMs+999)/1000;
                timer=remainingMs>0?"הערכת ספירה מהדיווח: "+clock:"הספירה המשוערת הסתיימה. הכיבוי לא אומת.";
            }
        }
        if(seconds>=0)clock=String.format(Locale.US,"%02d:%02d:%02d",seconds/3600,seconds/60%60,seconds%60);
        if(clockDigits!=null&&!clock.contentEquals(clockDigits.getText())){
            float pixelsAtBase=clockDigits.getPaint().measureText(clock)*clockBaseSize/clockDigits.getTextSize();
            clockDigits.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,clockBaseSize*Math.min(1f,clockMaxWidth/Math.max(1f,pixelsAtBase)));
            clockDigits.setText(clock);
        }
        if(clockRing!=null)clockRing.remaining(remainingMinutes);
        textIfChanged(clockCaption,remainingMinutes>120?"מעל טווח החוגה":remainingMinutes>=0?"זמן משוער שנותר":"אין זמן מאומת");
        timerVisible=remainingMinutes>0;
        if(shutdownCaution!=null)shutdownCaution.setVisibility(knownOff?View.GONE:View.VISIBLE);
        if(clockDigits!=null&&!Objects.equals(clockDigits.getContentDescription(),dialDescription))clockDigits.setContentDescription(dialDescription);
        textIfChanged(relayLabel,relayText);textIfChanged(cloudAgeLabel,age);textIfChanged(cloudTimerLabel,timer);
        cloudAgeLabel.setVisibility(age.isEmpty()?View.GONE:View.VISIBLE);
        cloudTimerLabel.setVisibility(timer.isEmpty()?View.GONE:View.VISIBLE);
        if(operationLabel!=null){String line=demoMode()?(practice.waitSeconds()>0?"":practice.note()):cloudBusy?progress:actionNote;textIfChanged(operationLabel,line);operationLabel.setVisibility(line.isEmpty()?View.GONE:View.VISIBLE);}
        updateDurationControls();
    }
    /** True or false after a real start showed whether the switch takes ON and its countdown together; null before. */
    Boolean startsTogether(){return prefs.contains(TOGETHER)?(Boolean)prefs.getBoolean(TOGETHER,false):null;}
    int cooldownMinutes(){return Math.max(1,Math.min(15,prefs.getInt(MINUTES,4)));}
    private BoilerControl.State controlState(){
        return new BoilerControl.State(){
            public boolean watching(){return prefs.getBoolean(WATCH,false);}
            public void watch(boolean active)throws java.io.IOException{
                if(watching()!=active&&!prefs.edit().putBoolean(WATCH,active).commit())throw new java.io.IOException("Could not store watchdog state");
            }
            public long interval(){return cooldownMinutes()*60000L;}
            public long waitFromAttempt(){
                long at=prefs.getLong(ATTEMPT,-1),wall=prefs.getLong(ATTEMPT_WALL,-1);
                if(at<0||wall<0)return 0;
                long elapsed=SystemClock.elapsedRealtime()-at,wallAge=System.currentTimeMillis()-wall;
                long age=elapsed>=0&&Math.abs(wallAge-elapsed)<=120000?elapsed:Math.max(0,wallAge);
                return Math.max(0,interval()-age);
            }
            public void startsTogether(boolean confirmed){prefs.edit().putBoolean(TOGETHER,confirmed).apply();}
            public void recordAttempt()throws java.io.IOException{
                if(!prefs.edit().putLong(ATTEMPT,SystemClock.elapsedRealtime()).putLong(ATTEMPT_WALL,System.currentTimeMillis()).commit())
                    throw new java.io.IOException("Could not store cooldown");
            }
        };
    }
    private void pollIfDue(){
        if(resumed&&!demoMode()&&prefs.getBoolean(WATCH,false)&&SystemClock.elapsedRealtime()>=nextPoll)refreshCloud();
    }
    private void refreshCloud(){runCloud(BoilerControl.Action.READ);}
    private void runCloud(BoilerControl.Action action){runCloud(action,BoilerControl.START);}
    private void runCloud(BoilerControl.Action action,long selectedSeconds){
        if(demoMode()||!phoneKeys.exists()||!resumed)return;
        if(cloudBusy||secretBusy||OfflineMode.busy()){
            if(action!=BoilerControl.Action.READ)Toast.makeText(this,"פעולה קודמת עדיין מתבצעת. הפקודה לא נשלחה.",Toast.LENGTH_LONG).show();
            return;
        }
        if(action!=BoilerControl.Action.READ&&!controlReady)return;
        long now=SystemClock.elapsedRealtime();
        if((action==BoilerControl.Action.READ&&now-lastCloudAttempt<5000)||!OfflineMode.beginRead(prefs))return;
        lastCloudAttempt=now;cloudBusy=true;int ticket=++cloudTicket;progress=action==BoilerControl.Action.READ?"":"מתחבר ל־Tuya…";
        if("cloud".equals(screen)){updateCloudLabels();updateControlButtons();}
        cloudWorker.execute(()->{
            TuyaClient.Snapshot result=null;String error="",message="";boolean alarm=false,deviceMatches=false,shortenConfirm=false;long waitSeconds=0;TuyaClient.Keys keys=null;
            try{
                keys=phoneKeys.load();deviceMatches=TuyaClient.allowsDeviceControl(keys.device);
                if(deviceMatches){
                    BoilerControl command=new BoilerControl(cloudClient.open(keys),controlState(),line->handler.post(()->{
                        if(!isDestroyed()&&ticket==cloudTicket){progress=line;updateCloudLabels();}
                    }),()->Thread.sleep(350));
                    BoilerControl.Result outcome=command.execute(action,selectedSeconds);
                    result=outcome.report;message=outcome.message;alarm=outcome.alarm;shortenConfirm=outcome.confirmShortenOff;waitSeconds=outcome.waitSeconds;
                    if(result==null||!result.hasRelay()||alarm)error=result==null?"לא התקבל דיווח תקין.":alarm?"לא ניתן להסתמך על המצב הקודם.":"לא התקבל מצב תקין של המתג.";
                }else if(action==BoilerControl.Action.READ){result=cloudClient.read(keys);}
                if(result!=null&&!result.hasRelay()&&error.isEmpty())error="Tuya לא החזירה דיווח תקין של המתג.";
            }catch(TuyaClient.TuyaError e){error="Tuya לא אישרה את הבקשה"+(e.code>0?" (קוד "+e.code+")":"")+". בדקו את פרטי החיבור ואת הרשאות הפרויקט.";}
            catch(Exception ignored){error="לא התקבל עדכון. בדקו את החיבור ונסו שוב.";}
            finally{if(keys!=null)keys.clear();}
            if(!error.isEmpty()&&!alarm&&prefs.getBoolean(WATCH,false)){alarm=true;message=error+"\n"+BoilerControl.PHYSICAL;}
            String oldAlarm=prefs.getString(ALARM,"");
            if(alarm&&!message.equals(oldAlarm))prefs.edit().putString(ALARM,message).commit();
            long observed=SystemClock.elapsedRealtime();OfflineMode.endRead();
            final TuyaClient.Snapshot received=result;final String failure=error,notice=message;
            final boolean newAlarm=alarm&&!message.equals(oldAlarm),compatible=deviceMatches,alarming=alarm,askShorten=shortenConfirm;
            final long waitNotice=waitSeconds;
            handler.post(()->{
                if(isDestroyed()||demoMode()||ticket!=cloudTicket)return;
                boolean changedDevice=controlReady!=compatible;
                cloudBusy=false;controlReady=compatible;cloudError=failure;progress="";
                if(action!=BoilerControl.Action.READ||!notice.isEmpty()&&!alarming)actionNote=alarming||waitNotice>0?"":notice;
                if(received!=null&&received.hasRelay()){snapshot=received;fetchedElapsed=observed;}
                failedPolls=failure.isEmpty()?0:Math.min(failedPolls+1,3);
                nextPoll=observed+POLL_MS*(1L<<failedPolls);
                if(newAlarm&&resumed)soundAlarm();
                if(newAlarm||changedDevice&&"cloud".equals(screen)||"cloudAudit".equals(screen))render();
                else {updateCloudLabels();updateControlButtons();updateModeSwitch();}
                if(!alarming)showWaitNotice(waitNotice);
                if(askShorten&&resumed&&"cloud".equals(screen))confirmShortenOff(false);
            });
        });
    }
    private void soundAlarm(){
        try{
            if(tone==null)tone=new ToneGenerator(AudioManager.STREAM_ALARM,100);
            tone.startTone(ToneGenerator.TONE_CDMA_EMERGENCY_RINGBACK,1700);
        }catch(RuntimeException ignored){/* The visible alert remains. Android volume and DND apply. */}
    }
    private void recordAudit(String route,boolean ok){
        String entry=iso("dd.MM HH:mm:ss",System.currentTimeMillis())+" · "+route+" · "+(ok?"Tuya OK":"לא אושר");
        String prior=prefs.getString(AUDIT,"");String[] lines=prior.split("\n",-1);StringBuilder combined=new StringBuilder(entry);
        for(int i=0;i<Math.min(15,lines.length);i++)if(!lines[i].isEmpty())combined.append('\n').append(lines[i]);
        prefs.edit().putString(AUDIT,combined.toString()).apply();
    }
    private EditText credentialField(String title,boolean masked){
        TextView fieldLabel=label(title,18,INK,true,false);body.addView(fieldLabel);
        EditText e=new EditText(this);e.setId(View.generateViewId());fieldLabel.setLabelFor(e.getId());
        e.setSaveEnabled(false);e.setFreezesText(false);e.setTextDirection(View.TEXT_DIRECTION_LTR);e.setGravity(Gravity.LEFT|Gravity.CENTER_VERTICAL);
        e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        e.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        e.setInputType(android.text.InputType.TYPE_CLASS_TEXT|(masked?android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD:android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(132)});
        e.setTextSize(18);e.setTextColor(INK);e.setTypeface(Typeface.MONOSPACE);
        e.setPadding(d(12),d(9),d(12),d(9));e.setBackground(bg(WHITE,12,LINE));e.setMinHeight(d(51));e.setSingleLine(true);if(masked)e.setTransformationMethod(android.text.method.PasswordTransformationMethod.getInstance());body.addView(e,new LinearLayout.LayoutParams(-1,-2));gap(body,8);return e;
    }
    private void clearKeyInputs(){for(EditText e:new EditText[]{keyClient,keySecret,keyDevice})if(e!=null)e.getText().clear();}
    private void cloudKeysPage(){
        top("הגדרות חיבור","מזינים מהפרויקט שלכם ב־Tuya. המפתחות נשמרים מוצפנים בטלפון ולא נשלחים אלינו.");
        body.setFocusableInTouchMode(true);body.requestFocus();
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN|WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        if(phoneKeys.exists()){
            info("המפתחות שמורים בטלפון","להחלפה, מלאו שוב את שלושת השדות. הערכים הקיימים לא מוצגים.");
        }
        keyClient=credentialField("Access ID / Client ID",false);
        keySecret=credentialField("Access Secret / Client Secret",true);
        keyDevice=credentialField("Device ID",false);
        keyError=label("",17,RED,true,false);keyError.setVisibility(View.GONE);body.addView(keyError);
        keyError.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence v,int a,int b,int c){}public void onTextChanged(CharSequence v,int a,int b,int c){if(keyError!=null)keyError.setVisibility(v.length()==0?View.GONE:View.VISIBLE);}public void afterTextChanged(android.text.Editable v){}});
        gap(body,4);addButton(body,demoMode()?"שמירה בטלפון":"שמירה ובדיקת קריאה",GREEN,WHITE,0,59,this::saveKeys);
        gap(body,8);body.addView(label("רק לפרויקט שבו המתג הזה הוא המכשיר היחיד. אל תשתפו את המפתחות. כפתורי השליטה פועלים רק עם המזהה של המתג שהותאם לאפליקציה.",17,MUTED,false,false));
        if(phoneKeys.exists()){
            gap(body,10);addButton(body,"מחיקת המפתחות מהטלפון",WHITE,RED,LINE,56,()->new AlertDialog.Builder(this)
                .setTitle("למחוק את המפתחות מהטלפון?").setMessage("המחיקה לא מבטלת את המפתחות בפרויקט של Tuya.")
                .setPositiveButton("מחק",(dialog,w)->removeKeys()).setNegativeButton("ביטול",null).show());
        }
        back("חזרה להגדרות");
    }
    private void saveKeys(){
        if(secretBusy||cloudBusy||OfflineMode.busy()||prefs.getBoolean(WATCH,false)){if(keyError!=null)keyError.setText("אי אפשר להחליף פרטי חיבור בזמן פעולה או מעקב. ודאו שהדוד כבוי ואין טיימר פעיל.");return;}
        String client=keyClient.getText().toString().trim(),device=keyDevice.getText().toString().trim();
        android.text.Editable input=keySecret.getText();int lo=0,hi=input.length();
        while(lo<hi&&Character.isWhitespace(input.charAt(lo)))lo++;
        while(hi>lo&&Character.isWhitespace(input.charAt(hi-1)))hi--;
        byte[] secret=new byte[hi-lo];for(int i=0;i<secret.length;i++){char ch=input.charAt(lo+i);secret[i]=ch<128?(byte)ch:0;}
        TuyaClient.Keys keys=new TuyaClient.Keys(client,secret,device);
        if(!TuyaClient.valid(keys)){keys.clear();keyError.setText("בדקו שכל שלושת השדות הועתקו מהקונסולה, בלי רווחים או סימנים נוספים.");return;}
        clearKeyInputs();secretBusy=true;keyError.setText("שומר בטלפון…");
        cloudWorker.execute(()->{
            boolean ok=false;try{phoneKeys.save(keys);ok=true;}catch(Exception ignored){}finally{keys.clear();}
            final boolean saved=ok;handler.post(()->{
                if(isDestroyed())return;secretBusy=false;
                if(saved){schedules.reset();snapshot=null;controlReady=false;cloudError="";lastCloudAttempt=-5000;go("cloud");}
                else if(keyError!=null)keyError.setText("לא הצלחנו לשמור בצורה מוצפנת. המפתחות החדשים לא נשמרו.");
            });
        });
    }
    private void removeKeys(){
        if(secretBusy||cloudBusy||OfflineMode.busy()||prefs.getBoolean(WATCH,false)){if(keyError!=null)keyError.setText("אי אפשר להחליף פרטי חיבור בזמן פעולה או מעקב. ודאו שהדוד כבוי ואין טיימר פעיל.");return;}
        secretBusy=true;clearKeyInputs();
        cloudWorker.execute(()->{
            boolean ok=false;try{phoneKeys.remove();ok=true;}catch(Exception ignored){}
            final boolean removed=ok;handler.post(()->{
                if(isDestroyed())return;secretBusy=false;
                if(removed){schedules.reset();snapshot=null;controlReady=false;cloudError="";go("cloud");}
                else if(keyError!=null)keyError.setText("לא הצלחנו לוודא מחיקה. אפשר למחוק גם דרך הגדרות Android של האפליקציה.");
            });
        });
    }
    private void cloudAuditPage(){
        top("בדיקת החיבור","אפשר לראות לאיזה שרת האפליקציה פונה, בלי לחשוף מפתחות.");
        info("היעד היחיד",TuyaClient.HOST+" · HTTPS בלבד. אין שרת שלנו, פרסומות או מעקב.");
        info("מה נשלח?","כשההדגמה כבויה, האפליקציה מבקשת אסימון וקוראת דיווחים. הפעולות במתג שולחות רק ערכי הפעלה, כיבוי או טיימר. מסך התזמונים קורא את הרשימה והיומן. הוא משנה תזמונים רק אחרי אישור מפורש במסך. במצב הדגמה אין בקשות או מעקב.");
        String log=prefs.getString(AUDIT,"");
        info("בקשות אחרונות מהטלפון",log.isEmpty()?"טרם נשלחו בקשות.":log);
        info("בדיקה עצמאית","בכלי ניטור מקומי כמו PCAPdroid, סננו לאפליקציה הזאת. רעננו מצב וחפשו את היעד שלמעלה. בלי פענוח HTTPS ובלי תעודה. הניטור מראה יעדים, לא את תוכן הבקשה.");
        back("חזרה להגדרות");
    }
    private void info(String title,String text){infoAt(body,title,text);}
    private static String iso(String p,long at){return new SimpleDateFormat(p,Locale.US).format(new Date(at));}
    private static String digits(long n){return String.format(Locale.US,"%02d:%02d",n/60,n%60);}
}
