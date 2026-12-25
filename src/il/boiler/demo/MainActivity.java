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

public final class MainActivity extends Activity {
    private static final String WATCH="watch.v14", ALARM="alarm.v14", MINUTES="minutes.v14";
    private static final String ATTEMPT="attempt.v14", ATTEMPT_WALL="attempt.wall.v14";
    private static final String AUDIT="network.audit.v14", ACK="control.note.v14";
    private static final String DISPLAY_TYPE="display.type", DISPLAY_NAME="display.name", DISPLAY_ICON="display.icon";
    private static final int RUN=0xffa34425, PICK_ARC=0xff507e70, SOFT=0xffe8f2ed, TRACK=0xffdce7df, WARM=0xfff4e6dd;
    private static final long POLL_MS=10000L;
    private static final int GROUND=0xfff5f1eb, WHITE=0xfffffdf9, INK=0xff162f2a, MUTED=0xff475c55,
        GREEN=0xff185649, LINE=0xffd7ded7, AMBER=0xffffedca, BROWN=0xff694811, RED=0xff943831;
    private static final Locale HE=Locale.forLanguageTag("he-IL");
    private static final Set<String> SECTIONS=new HashSet<>(Arrays.asList("cloud","settings","cloudKeys","cloudAudit","schedules","scheduleLogs","scheduleDraft","deviceIdentity"));
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable pulse=new Runnable(){public void run(){updateCloudLabels();updateModeSwitch();pollIfDue();handler.postDelayed(this,250);}};
    private SharedPreferences prefs;
    private String screen="cloud";
    private LinearLayout body;
    private ScrollView pageScroll;
    private boolean resumed;
    private PhoneKeys phoneKeys;
    private final TuyaClient cloudClient=new TuyaClient(this::recordAudit);
    private final java.util.concurrent.ExecutorService cloudWorker=java.util.concurrent.Executors.newSingleThreadExecutor();
    private TuyaClient.Snapshot snapshot;
    private boolean cloudBusy, secretBusy;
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
    private ScheduleBook scheduleBook,draftOpening;
    private ScheduleBook.Log switchLog,timingLog;
    private long scheduleFetched=-1,logsFetched=-1;
    private String scheduleNote="",switchLogNote="",timingLogNote="";
    private boolean scheduleBusy;
    private final boolean[] draftDays=new boolean[7];
    private LocalTime draftStart,draftEnd;
    private boolean draftChecked,draftOnce,draftOffOnly,draftCompletePair;
    private LocalDate draftDate;
    private ScheduleBook.Rule draftSelected,draftMirrorOff;
    private String scheduleFeedback="",draftError="";
    private int scheduleEpoch;
    private LinearLayout draftResults;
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
        if(saved!=null&&SECTIONS.contains(saved.getString("screen")))screen=saved.getString("screen");
        if(saved!=null&&"scheduleDraft".equals(screen)&&saved.getBoolean("draft.editing")){
            screen="schedules";scheduleFeedback="העריכה נסגרה כשהמסך נטען מחדש. לא נפתח תזמון חדש; פתחו שוב את השורה המקורית לעריכה.";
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
        b.putString("screen",screen);b.putBoolean("draft.editing",draftSelected!=null);b.putInt("duration.minutes",durationDial.value());
        if("deviceIdentity".equals(screen)){b.putInt("identity.type",identityType);b.putInt("identity.icon",identitySelectedIcon);b.putString("identity.draft",identityDraft);b.putBoolean("identity.types",identityShowTypes);}
        if(demoMode()){b.putLong("practice.end",practice.deadline());b.putLong("practice.duration",practice.duration());b.putLong("practice.changed",practice.changedAt());}
        super.onSaveInstanceState(b);
    }
    @Override protected void onResume(){super.onResume();resumed=true;if("cloud".equals(screen)||prefs.getBoolean(WATCH,false))refreshCloud();else if("schedules".equals(screen)&&scheduleBook==null)loadSchedules(false);if(!demoMode()&&!prefs.getString(ALARM,"").isEmpty())soundAlarm();handler.post(pulse);}
    @Override protected void onPause(){resumed=false;handler.removeCallbacks(pulse);handler.removeCallbacks(dismissWait);dismissWait.run();super.onPause();}
    @Override protected void onDestroy(){cloudWorker.shutdown();if(tone!=null){tone.release();tone=null;}super.onDestroy();}
    @Override public void onBackPressed(){if(secretBusy)return;if("cloud".equals(screen))super.onBackPressed();else go(parentScreen());}
    private boolean demoMode(){return OfflineMode.isDemo(prefs);}
    private String parentScreen(){
        if("settings".equals(screen)||"schedules".equals(screen))return "cloud";
        if("scheduleLogs".equals(screen)||"scheduleDraft".equals(screen))return "schedules";
        return "settings";
    }
    private int d(float dp){return Math.round(dp * getResources().getDisplayMetrics().density);}
    private GradientDrawable bg(int fill,float radius,int border){GradientDrawable b=new GradientDrawable();b.setColor(fill);b.setCornerRadius(d(radius));if(border!=0)b.setStroke(d(1),border);return b;}
    private LinearLayout col(){LinearLayout v=new LinearLayout(this);v.setOrientation(LinearLayout.VERTICAL);v.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);return v;}
    private TextView label(String s,int size,int color,boolean bold,boolean center){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));t.setGravity(center?Gravity.CENTER:Gravity.START|Gravity.CENTER_VERTICAL);t.setPadding(0,d(2),0,d(2));return t;}
    private void heading(LinearLayout root,String s,int size){TextView t=label(s,size,INK,true,false);if(Build.VERSION.SDK_INT>=28)t.setAccessibilityHeading(true);root.addView(t);}
    private void gap(LinearLayout root,int dp){root.addView(new Space(this),new LinearLayout.LayoutParams(1,d(dp)));}
    private Button button(String s,int size,int bg,int fg,int line,int min,Runnable r){Button b=new Button(this);b.setAllCaps(false);b.setText(s);b.setTextSize(size);b.setTextColor(fg);b.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));b.setLetterSpacing(0);b.setMinimumHeight(d(min));b.setMinHeight(d(min));b.setMinimumWidth(0);b.setMinWidth(0);b.setPadding(d(10),d(10),d(10),d(10));b.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x23000000),bg(bg,17,line),null));b.setStateListAnimator(null);b.setOnClickListener(v->r.run());return b;}
    private void addButton(LinearLayout target,String title,int fill,int fg,int line,int min,Runnable click){target.addView(button(title,22,fill,fg,line,min,click),new LinearLayout.LayoutParams(-1,-2));}
    private LinearLayout box(int fill,int stroke,int pad){LinearLayout card=col();card.setPadding(d(pad),d(pad),d(pad),d(pad));card.setBackground(bg(fill,23,stroke));return card;}
    private void go(String target){
        if(secretBusy)return;clearKeyInputs();screen=target;render();
        if("cloud".equals(screen))refreshCloud();
        if("schedules".equals(screen)&&(scheduleBook==null||SystemClock.elapsedRealtime()-scheduleFetched>60000))loadSchedules(false);
        if("scheduleLogs".equals(screen)&&logsFetched<0)loadSchedules(true);
    }
    private void render(){
        final int draftScroll="scheduleDraft".equals(screen)&&draftResults!=null&&pageScroll!=null?pageScroll.getScrollY():0;
        handler.removeCallbacks(dismissWait);waitBanner=null;shutdownCaution=null;
        relayLabel=cloudAgeLabel=cloudTimerLabel=clockDigits=operationLabel=null;clockRing=selectionRing=null;clockRow=null;selectionDigits=null;controlButtons.clear();presets.clear();startButton=durationButton=null;refreshButton=null;durationHint=null;durationPanel=statusCard=null;selectionFrame=clockFrame=null;dialHeading=dialMode=selectionCaption=clockCaption=null;paintedDuration=-1;draftResults=null;keyClient=keySecret=keyDevice=null;keyError=null;demoSwitch=null;modeWait=null;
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
            case "schedules":schedulePage();break;case "scheduleLogs":logsPage();break;case "scheduleDraft":draftPage();break;
            default:cloudPage();}
        if(draftScroll>0)scroll.post(()->{if(pageScroll==scroll)scroll.scrollTo(0,draftScroll);});
    }
    private void top(String title,String intro){heading(body,title,34);gap(body,5);body.addView(label(intro,18,MUTED,false,false));gap(body,14);}
    private void back(String name){gap(body,18);addButton(body,name,WHITE,GREEN,LINE,56,()->go(parentScreen()));}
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
        ++cloudTicket;practice=new DemoControl();clearScheduleState();cloudBusy=false;cloudError="";progress="";actionNote="";snapshot=null;lastCloudAttempt=-5000;nextPoll=0;render();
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
        LinearLayout actionArea=col();if(compact)body.addView(actionArea);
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
        if(!compact){gap(body,5);body.addView(actionArea);}
        if(!demoMode()&&configured&&!controlReady)body.addView(label("לחצני השליטה זמינים רק למתג שהותאם לאפליקציה.",14,MUTED,false,true));
        if(!demoMode()&&!configured){gap(body,4);addButton(body,"הגדרות חיבור",WHITE,GREEN,LINE,48,()->go("cloudKeys"));}
        gap(body,5);
        Button schedules=button("תזמונים",17,WHITE,GREEN,LINE,48,()->go("schedules"));
        schedules.setCompoundDrawablesRelativeWithIntrinsicBounds(new DeviceIcons("clock",d(22)),null,null,null);
        schedules.setCompoundDrawablePadding(d(8));body.addView(schedules,new LinearLayout.LayoutParams(-1,-2));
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
        ClockRing ring=new ClockRing(picker);face.addView(ring,new FrameLayout.LayoutParams(-1,-1));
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
    private LinearLayout row(){LinearLayout v=new LinearLayout(this);v.setOrientation(LinearLayout.HORIZONTAL);v.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);v.setBaselineAligned(false);return v;}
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
    private static String durationText(int minutes){return minutes==1?"דקה אחת":minutes+" דקות";}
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
                .setMessage("אין כיבוי מובטח. אם הטלפון או החיבור נופלים בין ההדלקה לקליטת הטיימר, הדוד עלול להישאר דולק. טיימר שנקלט בזמן שהמתג כבוי עלול דווקא להדליק אותו בסוף הספירה. אל תשנו את מצב המתג ממקום אחר בזמן פקודה. המעקב פועל רק כשהאפליקציה פתוחה ומחוברת. ודאו שאפשר לכבות במתג הפיזי.")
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
    private final class ClockRing extends View {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);private float remaining=-1,thumb;
        private boolean selectable,dragging,edgeTracking;
        private final boolean isPicker;
        private int pickedMinutes;
        private float downX,downY;
        private int finger=-1;
        ClockRing(boolean isPicker){super(MainActivity.this);this.isPicker=isPicker;}
        void remaining(float value){if(remaining!=value){remaining=value;invalidate();}}
        void selection(boolean pick,float position,int minutes){
            if(selectable!=pick){selectable=pick;setClickable(pick);setFocusable(pick);setImportantForAccessibility(pick?IMPORTANT_FOR_ACCESSIBILITY_YES:IMPORTANT_FOR_ACCESSIBILITY_NO);if(!pick)stopTouch();invalidate();}
            String title="בחירת משך חימום: "+(minutes==0?"לא נבחר משך":durationText(minutes));
            if(pick&&!title.contentEquals(getContentDescription()==null?"":getContentDescription()))setContentDescription(title);
            if(thumb!=position||pickedMinutes!=minutes){thumb=position;pickedMinutes=minutes;invalidate();}
        }
        @Override public void onInitializeAccessibilityNodeInfo(android.view.accessibility.AccessibilityNodeInfo info){
            super.onInitializeAccessibilityNodeInfo(info);if(!selectable)return;
            info.setClassName(SeekBar.class.getName());
            info.setRangeInfo(android.view.accessibility.AccessibilityNodeInfo.RangeInfo.obtain(android.view.accessibility.AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT,0,DurationDial.DIAL_MAX,Math.min(DurationDial.DIAL_MAX,durationDial.value())));
            if(durationDial.value()<DurationDial.DIAL_MAX)info.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
            if(durationDial.value()>0)info.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
            info.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS);
            info.setScrollable(true);
        }
        @Override public boolean performAccessibilityAction(int action,Bundle args){
            if(selectable&&canPickDuration()){
                if(action==android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)return nudge(1);
                if(action==android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)return nudge(-1);
                if(action==android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.getId()&&args!=null){
                    selectDuration(Math.max(0,Math.min(DurationDial.DIAL_MAX,Math.round(args.getFloat(android.view.accessibility.AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE)))));return true;
                }
            }
            return super.performAccessibilityAction(action,args);
        }
        private boolean nudge(int direction){if(canPickDuration()&&durationDial.step(direction)){updateDurationControls();return true;}return false;}
        @Override public boolean onKeyDown(int code,KeyEvent event){
            if(selectable&&(code==KeyEvent.KEYCODE_DPAD_UP||code==KeyEvent.KEYCODE_DPAD_RIGHT))return nudge(1);
            if(selectable&&(code==KeyEvent.KEYCODE_DPAD_DOWN||code==KeyEvent.KEYCODE_DPAD_LEFT))return nudge(-1);
            return super.onKeyDown(code,event);
        }
        @Override public boolean performClick(){super.performClick();if(!selectable||!canPickDuration())return false;chooseExactDuration();return true;}
        private void stopTouch(){
            if(finger!=-1&&getParent()!=null)getParent().requestDisallowInterceptTouchEvent(false);
            finger=-1;dragging=edgeTracking=false;durationDial.end();
        }
        @Override public boolean onTouchEvent(android.view.MotionEvent event){
            if(!selectable||!canPickDuration())return false;
            int eventAction=event.getActionMasked();
            if(eventAction==MotionEvent.ACTION_CANCEL||eventAction==MotionEvent.ACTION_POINTER_DOWN){stopTouch();return true;}
            int i=eventAction==MotionEvent.ACTION_DOWN?0:event.findPointerIndex(finger);
            if(i<0)return eventAction!=MotionEvent.ACTION_DOWN;
            float x=event.getX(i),y=event.getY(i),dx=x-getWidth()/2f,dy=y-getHeight()/2f;
            double radius=Math.hypot(dx,dy);
            boolean atEdge=radius>=Math.min(getWidth(),getHeight())*.32;
            float angle=DurationDial.angle(dx,dy);
            if(eventAction==MotionEvent.ACTION_DOWN){
                finger=event.getPointerId(0);downX=x;downY=y;dragging=false;edgeTracking=atEdge;
                if(edgeTracking)durationDial.begin(angle);
                if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            }
            if(eventAction==MotionEvent.ACTION_MOVE||eventAction==MotionEvent.ACTION_UP){
                if(Math.hypot(x-downX,y-downY)>ViewConfiguration.get(MainActivity.this).getScaledTouchSlop())dragging=true;
                if(dragging&&atEdge){
                    if(edgeTracking){if(durationDial.move(angle))updateDurationControls();}
                    else {durationDial.begin(angle);edgeTracking=true;}
                }else if(!atEdge){edgeTracking=false;durationDial.end();}
                if(eventAction==MotionEvent.ACTION_UP){boolean click=!dragging;stopTouch();if(click&&atEdge){if(durationDial.pick(angle))updateDurationControls();sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_SELECTED);}else if(click)performClick();else sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_SELECTED);}
            }
            return true;
        }
        @Override protected void onDraw(Canvas c){
            float inset=d(13),cx=getWidth()/2f,cy=getHeight()/2f,rad=Math.min(cx,cy)-inset;
            if(rad<=0)return;
            RectF r=new RectF(cx-rad,cy-rad,cx+rad,cy+rad);
            p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeWidth(d(7));p.setColor(TRACK);
            c.drawOval(r,p);
            if(isPicker&&pickedMinutes>0){
                p.setColor(PICK_ARC);
                if(thumb>=DurationDial.ARC)c.drawOval(r,p);
                else c.drawArc(r,-90,thumb,false,p);
            }
            float shown=!isPicker&&remaining>0?DurationDial.degrees(remaining):0;
            if(shown>0){p.setColor(RUN);c.drawArc(r,-90,shown,false,p);}
            for(int i=0;i<48;i++){
                float a=DurationDial.degrees(i*2.5f);double theta=Math.toRadians(a);float sx=(float)Math.sin(theta),sy=-(float)Math.cos(theta);
                boolean major=i%12==0;float outer=rad-d(9),inner=outer-d(major?9:i%4==0?6:3);
                p.setStyle(Paint.Style.STROKE);p.setColor(shown>0&&a<=shown?RUN:0xff8ba398);p.setStrokeWidth(d(i%4==0?2:1));
                c.drawLine(cx+sx*outer,cy+sy*outer,cx+sx*inner,cy+sy*inner,p);
                if(isPicker&&major){p.setColor(MUTED);p.setStyle(Paint.Style.FILL);p.setTextSize(d(11));p.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));p.setTextAlign(Paint.Align.CENTER);
                    float labelRadius=rad-d(28);c.drawText(Integer.toString(i*5/2),cx+sx*labelRadius,cy+sy*labelRadius-(p.ascent()+p.descent())/2,p);}
            }
            if((isPicker&&pickedMinutes<=DurationDial.DIAL_MAX)||shown>0){
                double theta=Math.toRadians(isPicker?thumb:shown);float x=cx+(float)Math.sin(theta)*rad,y=cy-(float)Math.cos(theta)*rad;
                p.setStyle(Paint.Style.FILL);p.setColor(WHITE);c.drawCircle(x,y,d(isPicker?9:8),p);
                p.setColor(isPicker?(pickedMinutes==0?0xff77948a:GREEN):RUN);
                if(isPicker){p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(d(3));c.drawCircle(x,y,d(8),p);p.setStyle(Paint.Style.FILL);c.drawCircle(x,y,d(2.4f),p);}
                else c.drawCircle(x,y,d(6),p);
            }
        }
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
    private int cooldownMinutes(){return Math.max(1,Math.min(15,prefs.getInt(MINUTES,4)));}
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
                if(saved){clearScheduleState();snapshot=null;controlReady=false;cloudError="";lastCloudAttempt=-5000;go("cloud");}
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
                if(removed){clearScheduleState();snapshot=null;controlReady=false;cloudError="";go("cloud");}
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
    private VerifiedScheduleWriter.History scheduleHistory(){return new ScheduleHistory(getNoBackupFilesDir());}
    private String scheduleBlockReason(ScheduleBook book){
        try{
            VerifiedScheduleWriter.History history=scheduleHistory();
            if(ScheduleEvidence.read(history).pending!=null)return ScheduleEvidence.PENDING_MESSAGE;
            return VerifiedScheduleWriter.offered(history,book)?"":TimerEditor.MIRROR_UNVERIFIED;
        }catch(java.io.IOException e){return TimerEditor.MIRROR_UNVERIFIED;}
    }
    private void clearScheduleState(){
        scheduleEpoch++;scheduleBook=null;switchLog=timingLog=null;scheduleFetched=logsFetched=-1;
        scheduleNote=switchLogNote=timingLogNote=scheduleFeedback="";resetDraft(null);
    }
    private void schedulePage(){
        final String blockReason=scheduleBlockReason(scheduleBook);
        final boolean identified=blockReason.isEmpty();
        heading(body,"תזמונים",29);
        body.addView(label("שעון ישראל · "+bidi("Smart Life"),14,MUTED,false,false));gap(body,8);
        if(!demoMode()){
            addButton(body,"לכיבוי חירום",WHITE,RED,LINE,48,()->go("cloud"));
            body.addView(label("במסך המתג, לחצו לחיצה ארוכה על ׳כבה עכשיו׳.",13,MUTED,false,false));gap(body,8);
        }
        if(!demoMode()&&!scheduleFeedback.isEmpty())info("עדכון מ־Tuya",scheduleFeedback);
        if(!demoMode()&&scheduleBook!=null)renderLegacyTimers(scheduleBook);
        if(demoMode())info("מצב הדגמה","הרשימה לא נטענת ואין כאן תזמונים מדומים או בקשות לשרת.");
        else if(!phoneKeys.exists())info("אין פרטי חיבור","כדי לראות תזמונים מהשרת, הגדירו את החיבור ל־Tuya.");
        else if(scheduleBook==null)info("רשימת תזמונים",scheduleBusy?"טוען את הרשימה…":scheduleNote.isEmpty()?"טרם התקבלה רשימה מ־Tuya.":scheduleNote);
        else if(scheduleBook.rules.isEmpty())info("אין תזמונים ברשימה",scheduleBook.partial?"התשובה חלקית או לא תקינה. אי אפשר לקבוע שאין תזמונים.":"רשימת Smart Life ריקה. עדיין ייתכנו תזמונים ישנים או פעולות אחרות.");
        else {
            Instant now=Instant.now();
            if(SystemClock.elapsedRealtime()-scheduleFetched>60000)body.addView(label("תוצאה קודמת · רעננו לבדיקה",14,BROWN,true,false));
            List<Instant> shared=scheduleBook.sharedOffStarts(now);
            List<String> warnings=scheduleBook.warnings(now,cooldownMinutes());
            if(!shared.isEmpty()||!warnings.isEmpty()){
                LinearLayout details=col();
                if(!shared.isEmpty())details.addView(label("הדלקות: "+rtlTime(shared.get(0))+" וגם "+rtlTime(shared.get(1))+". כיבוי: "+rtlTime(shared.get(2))+". בדקו איזו הדלקה צריכה להישאר והשאירו את הכיבוי.",15,BROWN,false,false));
                for(String warning:warnings)details.addView(label(warning,15,BROWN,false,false));
                scheduleDisclosure(shared.isEmpty()?"בדיקת תזמונים":"שתי הדלקות לפני אותו כיבוי",AMBER,BROWN,details);
            }
            List<ScheduleBook.Rule> sorted=new ArrayList<>(scheduleBook.rules);
            sorted.sort(Comparator.comparing((ScheduleBook.Rule r)->r.clock,Comparator.nullsLast(Comparator.naturalOrder())));
            for(ScheduleBook.Rule rule:sorted){
                TimerEditor.Rows pair=TimerEditor.pairFor(scheduleBook,rule);
                boolean grouped=groupSchedulePair(pair);
                if(!grouped||Boolean.TRUE.equals(rule.on))renderRule(rule,pair,grouped,now,identified);
            }
        }
        Button create=button("תזמון חדש",18,GREEN,WHITE,0,48,()->{resetDraft(null);go("scheduleDraft");});
        create.setEnabled(!scheduleBusy);body.addView(create,new LinearLayout.LayoutParams(-1,-2));gap(body,8);
        body.addView(label("כיבוי מתוזמן אינו מנגנון בטיחות",13,BROWN,true,false));gap(body,5);
        if(!demoMode()&&!identified&&(scheduleBook!=null||ScheduleEvidence.PENDING_MESSAGE.equals(blockReason))){
            info("לא ניתן לשנות תזמונים",blockReason);
            if(ScheduleEvidence.PENDING_MESSAGE.equals(blockReason)){
                Button reconcile=button("בדיקת השינוי הקודם",16,WHITE,GREEN,LINE,48,()->loadSchedules(false,true));
                reconcile.setEnabled(!scheduleBusy&&phoneKeys.exists());body.addView(reconcile,new LinearLayout.LayoutParams(-1,-2));gap(body,6);
                addButton(body,"עזרה בשינוי שלא אומת",WHITE,GREEN,LINE,48,this::schedulePendingHelp);gap(body,8);
            }
        }
        if(!demoMode()&&phoneKeys.exists()){
            LinearLayout secondary=col();
            Button list=button("רענון רשימה מ־Tuya",16,WHITE,GREEN,LINE,48,()->loadSchedules(false));
            list.setEnabled(!scheduleBusy);secondary.addView(list,new LinearLayout.LayoutParams(-1,-2));gap(secondary,6);
            secondary.addView(button("יומן ביצוע ודיווחי מתג",16,WHITE,GREEN,LINE,48,()->go("scheduleLogs")),new LinearLayout.LayoutParams(-1,-2));gap(secondary,4);
            if(scheduleBook!=null&&!scheduleBook.legacyMayStart()&&!TimerEditor.exactMirrorShown(scheduleBook)&&scheduleBook.legacy!=null&&!scheduleBook.legacy.rules.isEmpty()){
                LinearLayout oldDetails=legacyScheduleDetails(scheduleBook);Button old=button("תזמונים ישנים · לקריאה בלבד",15,WHITE,GREEN,LINE,48,()->{});
                secondary.addView(old);secondary.addView(oldDetails);setScheduleDisclosure(old,oldDetails,"תזמונים ישנים · לקריאה בלבד");
            }
            scheduleDisclosure("רענון, יומן ופרטים נוספים",WHITE,GREEN,secondary);
        }
        LinearLayout safety=col();safety.addView(label(TimerEditor.RISK,15,MUTED,false,false));
        safety.addView(label("מחיקה מסירה רק את השורה שנבחרה. מחיקת הדלקה משאירה את הכיבוי של הזוג.",15,MUTED,false,false));
        scheduleDisclosure("איך התזמונים עובדים",WHITE,GREEN,safety);
        body.addView(button("חזרה למצב המתג",16,WHITE,GREEN,LINE,48,()->go("cloud")),new LinearLayout.LayoutParams(-1,-2));
    }
    private void scheduleDisclosure(String title,int fill,int color,LinearLayout details){
        LinearLayout card=box(fill,fill==WHITE?LINE:0,4);body.addView(card);
        Button expand=button(title,15,fill,color,0,48,()->{});
        card.addView(expand,new LinearLayout.LayoutParams(-1,-2));details.setPadding(d(9),0,d(9),d(6));card.addView(details);
        setScheduleDisclosure(expand,details,title);gap(body,7);
    }
    private void setScheduleDisclosure(View toggle,View details,String name){
        details.setVisibility(View.GONE);toggle.setContentDescription(name+" · הצגת פרטים");
        toggle.setOnClickListener(v->{boolean opening=details.getVisibility()!=View.VISIBLE;
            details.setVisibility(opening?View.VISIBLE:View.GONE);
            toggle.setContentDescription(name+(opening?" · הסתרת פרטים":" · הצגת פרטים"));
        });
    }
    private boolean groupSchedulePair(TimerEditor.Rows pair){
        return pair!=null&&Objects.equals(pair.on.mask,pair.off.mask)&&Objects.equals(pair.on.oneDay,pair.off.oneDay)&&
            Duration.between(pair.on.clock,pair.off.clock).toMinutes()>=cooldownMinutes();
    }
    private String scheduleState(ScheduleBook.Rule row){return row.enabled==null?"מצב לא ידוע":row.enabled?"פעיל":"מושבת";}
    private String scheduleKind(ScheduleBook.Rule row){return row.on==null?"פעולה אחרת":row.on?"הדלקה":"כיבוי";}
    private String scheduleTime(ScheduleBook.Rule row){return row.clock==null?"שעה לא ידועה":bidi(ScheduleBook.time(row.clock));}
    private String scheduleDays(ScheduleBook.Rule row){
        if(row.oneDay!=null)return bidi(row.oneDay.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.uuuu",Locale.US)));
        if(row.mask==null)return "ימים לא ידועים";
        String[] shortDays={"א׳","ב׳","ג׳","ד׳","ה׳","ו׳","שבת"};StringJoiner list=new StringJoiner(" · ");
        for(int i=0;i<7;i++)if(row.mask.charAt(i)=='1')list.add(shortDays[i]);return list.toString();
    }
    private void renderLegacyTimers(ScheduleBook book){
        if(!book.legacyMayStart()||TimerEditor.exactMirrorShown(book))return;
        String summary=book.legacyCheck().readIssue()?"לא כל התזמונים נבדקו":"יש תזמון שדורש בדיקה";
        scheduleDisclosure(summary,AMBER,BROWN,legacyScheduleDetails(book));
    }
    private LinearLayout legacyScheduleDetails(ScheduleBook book){
        LinearLayout details=col();
        ScheduleBook.LegacyCheck check=book.legacyCheck();
        if(check!=ScheduleBook.LegacyCheck.CLEAR){
            details.addView(label(check.reason,15,INK,true,false));
            String detail=check.readIssue()?"לא ניתן לבדוק את כל ההדלקות. אפשר לרענן את הרשימה.":"שעה זהה לא מוכיחה שמדובר באותה שורה. אין צורך לשנות תזמון כדי לבדוק את הרשימה.";
            details.addView(label(detail,14,BROWN,false,false));
        }
        if(check==ScheduleBook.LegacyCheck.CLEAR||book.legacy!=null)
            details.addView(label("תזמונים ישנים · לקריאה בלבד",15,INK,true,false));
        if(book.legacy!=null)for(ScheduleBook.Rule row:book.legacy.rules){
            details.addView(label(scheduleKind(row)+" ישן · "+scheduleTime(row)+" · "+scheduleState(row),15,INK,true,false));
            if(!row.id.isEmpty())details.addView(label("מזהה: "+bidi(row.id),13,MUTED,false,false));
        }
        return details;
    }
    private void renderRule(ScheduleBook.Rule rule,TimerEditor.Rows pair,boolean grouped,Instant now,boolean identified){
        String kind=scheduleKind(rule),name=TimerEditor.prefix(rule)==null?rule.name:"";
        boolean pairedOn=pair!=null&&Boolean.TRUE.equals(rule.on);
        TimerEditor.Rows mirrorEdit=TimerEditor.mirrorEditCandidate(scheduleBook,rule);
        String editReason=identified?TimerEditor.editBlocker(scheduleBook,rule,pair):TimerEditor.MIRROR_UNVERIFIED;
        boolean isOn=Boolean.TRUE.equals(rule.on),activeOn=isOn&&Boolean.TRUE.equals(rule.enabled);
        boolean canManage=identified&&!demoMode()&&phoneKeys.exists()&&!scheduleBusy&&
            (isOn?activeOn||pairedOn&&TimerEditor.editablePair(pair):pair==null);
        LinearLayout card=box(WHITE,LINE,8);body.addView(card);gap(body,7);
        LinearLayout summary=col();summary.setPadding(d(6),d(1),d(6),d(2));summary.setMinimumHeight(d(48));summary.setFocusable(true);
        summary.setBackground(bg(SOFT,11,0));
        summary.setAccessibilityDelegate(new View.AccessibilityDelegate(){@Override public void onInitializeAccessibilityNodeInfo(View host,android.view.accessibility.AccessibilityNodeInfo info){super.onInitializeAccessibilityNodeInfo(host,info);info.setClassName(Button.class.getName());}});
        LinearLayout primary=row();primary.setGravity(Gravity.CENTER_VERTICAL);card.addView(primary);
        primary.addView(summary,new LinearLayout.LayoutParams(0,-2,1));
        TextView first=label(scheduleTime(rule),25,INK,true,false);summary.addView(first);
        boolean canToggle=canManage&&(!isOn||activeOn||TimerEditor.ordered(pair));
        String title=kind+(canToggle?"":" · "+scheduleState(rule));
        summary.addView(label(title,14,Boolean.TRUE.equals(rule.enabled)?GREEN:MUTED,true,false));
        if(grouped){
            TextView second=label(scheduleTime(pair.off)+"  "+"כיבוי · "+scheduleState(pair.off),16,INK,true,false);summary.addView(second);
        }
        summary.addView(label(scheduleDays(rule)+(ScheduleBook.ISRAEL.equals(rule.zone)?"":" · אזור זמן אחר"),13,MUTED,false,false));
        String actionHint=editReason.isEmpty()?"פרטים ועריכה":pair!=null&&!pairedOn?"פרטים · ניהול דרך ההדלקה":"פרטים · לא ניתן לערוך כאן";
        summary.addView(label(editReason.isEmpty()?"פרטים ועריכה":pair!=null&&!pairedOn?"פרטים":"למה אי אפשר לערוך?",13,GREEN,false,false));
        if(canToggle){
            boolean active=Boolean.TRUE.equals(rule.enabled);
            Button toggle=button(active?"פעיל":"מושבת",13,active?SOFT:WHITE,active?GREEN:MUTED,LINE,48,()->confirmSchedule(active?TimerEditor.Change.DISABLE:TimerEditor.Change.ENABLE,rule,null));
            toggle.setContentDescription(kind+" "+scheduleTime(rule)+" · "+scheduleState(rule)+" · "+(active?"השבתה":"הפעלה"));
            LinearLayout.LayoutParams status=new LinearLayout.LayoutParams(-2,-2);status.setMarginStart(d(6));primary.addView(toggle,status);
        }
        LinearLayout detail=col();card.addView(detail);
        String line=name.isEmpty()?"":name+"\n";
        Instant next=rule.next(now);
        if(next!=null)line+="מועד הבא: "+rtlTime(next)+"\n";
        if(grouped&&pair.off.next(now)!=null)line+="כיבוי הבא: "+rtlTime(pair.off.next(now))+"\n";
        if(pair!=null&&!grouped)line+="הימים או השעות של שתי השורות אינם תואמים לזוג, ולכן הן מוצגות בנפרד.\n";
        if(next!=null&&Boolean.TRUE.equals(rule.on)&&pair==null){
            Instant candidate=scheduleBook.candidateOff(next);
            line+=candidate==null?"לא נמצא כיבוי פעיל ב־24 שעות אחרי ההדלקה הבאה.\n":"כיבוי אחר ברשימה: "+rtlTime(candidate)+" (לא מקושר להדלקה).\n";
        }
        if(!editReason.isEmpty()){
            detail.addView(label("עריכה לא זמינה כאן",15,INK,true,false));
            detail.addView(label(editReason,15,MUTED,false,false));
            gap(detail,5);
        }
        line+="ביצוע פיזי לא אומת.";
        detail.addView(label(line,15,MUTED,false,false));
        if(canManage){
            boolean edit=editReason.isEmpty();
            if(edit)detail.addView(button("עריכה",17,GREEN,WHITE,0,48,()->{resetDraft(rule);draftMirrorOff=mirrorEdit==null?null:mirrorEdit.off;go("scheduleDraft");}),new LinearLayout.LayoutParams(-1,-2));
            if(TimerEditor.canCompletePair(scheduleBook,rule))addButton(detail,"הוספת הדלקה לכיבוי זה",WHITE,GREEN,LINE,48,()->{
                resetDraft(rule);draftCompletePair=true;draftOffOnly=false;go("scheduleDraft");
            });
            if(canToggle){
                boolean active=Boolean.TRUE.equals(rule.enabled);gap(detail,4);
                detail.addView(button(active?(isOn?"השבתת הדלקה בלבד":"השבתה"):"הפעלה",16,WHITE,GREEN,LINE,48,()->confirmSchedule(active?TimerEditor.Change.DISABLE:TimerEditor.Change.ENABLE,rule,null)),new LinearLayout.LayoutParams(-1,-2));
            }
            if(!isOn||TimerEditor.ordered(pair)){
                gap(detail,4);detail.addView(button(pairedOn?"מחיקת הדלקה בלבד":"מחיקה",16,WHITE,RED,LINE,48,()->confirmSchedule(TimerEditor.Change.DELETE,rule,null)),new LinearLayout.LayoutParams(-1,-2));
            }
        }
        String spoken=(grouped?"זוג הדלקה וכיבוי · ":"")+kind+" · "+scheduleTime(rule)+" · "+scheduleState(rule)+" · "+scheduleDays(rule)+(grouped?" · כיבוי "+scheduleTime(pair.off)+" · "+scheduleState(pair.off):"")+" · "+actionHint;
        setScheduleDisclosure(summary,detail,spoken);
        for(int i=0;i<summary.getChildCount();i++)summary.getChildAt(i).setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
    private void logsPage(){
        top("יומן ביצוע ודיווחי מתג","24 השעות האחרונות לפי השעון בישראל. אירוע תזמון ודיווח מצב הם ראיות נפרדות.");
        if(demoMode())info("מצב הדגמה","היומן לא נקרא במצב הדגמה.");
        else {
            renderLog("אירועי תזמון",timingLog,timingLogNote,10);
            renderLog("דיווחי המתג",switchLog,switchLogNote,7);
            info("מה אומת?","אירוע תזמון לא מוכיח שהמתג השתנה. גם דיווח דולק או כבוי אינו מוכיח איזו פקודה גרמה לו, או שכיבוי פיזי התרחש. בלי קישור מאומת בין התזמון לדיווח, לא מוצג אישור ביצוע.");
            Button logs=button("רענון יומן מ־Tuya",18,WHITE,GREEN,LINE,48,()->loadSchedules(true));
            logs.setEnabled(!scheduleBusy);body.addView(logs,new LinearLayout.LayoutParams(-1,-2));
        }
        back("חזרה לתזמונים");
    }
    private void renderLog(String title,ScheduleBook.Log log,String message,int kind){
        if(log==null){info(title,scheduleBusy&&message.isEmpty()?"טוען…":message.isEmpty()?"טרם התקבל יומן.":message);return;}
        if(log.entries.isEmpty()){
            info(title,log.truncated?"לא נמצא אירוע תואם בעמוד שהתקבל. תשובת השרת חלקית.":"לא נמצא אירוע תואם בחלון שנבדק. אין להסיק מזה שתזמון לא רץ.");return;
        }
        StringBuilder text=new StringBuilder();
        for(ScheduleBook.Entry e:log.entries){
            if(text.length()>0)text.append('\n');
            text.append(rtlTime(e.at)).append(" · ");
            text.append(kind==10?"נרשם אירוע תזמון":Boolean.TRUE.equals(e.on)?"דווח שהמתג דולק":"דווח שהמתג כבוי");
        }
        if(log.truncated)text.append("\nהיומן חלקי: מוצג עמוד ראשון בלבד.");
        info(title,text.toString());
    }
    private void resetDraft(ScheduleBook.Rule selected){
        draftOpening=scheduleBook;draftSelected=selected;draftMirrorOff=null;draftChecked=false;draftError="";draftResults=null;draftOnce=false;draftOffOnly=false;draftCompletePair=false;draftDate=null;draftStart=draftEnd=null;
        Arrays.fill(draftDays,false);
        if(selected==null||scheduleBook==null)return;
        TimerEditor.Rows pair=TimerEditor.pairFor(scheduleBook,selected);
        draftOffOnly=pair==null;
        draftOnce=selected.oneDay!=null;draftDate=selected.oneDay;
        if(selected.mask!=null)for(int i=0;i<7;i++)draftDays[i]=selected.mask.charAt(i)=='1';
        draftStart=pair==null?null:pair.on.clock;draftEnd=pair==null?selected.clock:pair.off.clock;
    }
    private void draftPage(){
        top(draftCompletePair?"הוספת הדלקה לכיבוי זה":draftSelected==null?"תזמון חדש":"עריכת תזמון","התזמון נשמר ברשימה המשותפת עם Smart Life לפי שעון ישראל. הטלפון לא צריך להישאר פתוח.");
        if(demoMode())info("מצב הדגמה","אפשר לבדוק את הטופס. אין חיבור ל־Tuya ולא יישמר דבר.");
        LinearLayout form=box(WHITE,LINE,14);body.addView(form);
        if(draftCompletePair){
            String when=draftOnce?bidi(draftDate.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.uuuu",Locale.US))):ScheduleBook.days(draftSelected.mask);
            heading(form,"הכיבוי הקיים נשאר ללא שינוי",19);
            form.addView(label("כיבוי: "+bidi(ScheduleBook.time(draftEnd))+" · "+when,18,MUTED,false,false));
            gap(form,8);addButton(form,"הדלקה: "+(draftStart==null?"בחירת שעה":bidi(ScheduleBook.time(draftStart))),WHITE,GREEN,LINE,48,()->chooseTime(true));
        }else{
        if(draftSelected==null){
            Switch only=new Switch(this);only.setText("כיבוי בלבד");only.setTextSize(19);only.setTextColor(INK);only.setMinHeight(d(48));only.setChecked(draftOffOnly);
            form.addView(only);only.setOnCheckedChangeListener((view,b)->{draftOffOnly=b;clearDraftValidation();render();});
        }
        if(draftSelected==null){
            Switch once=new Switch(this);once.setText("חד־פעמי");once.setTextSize(19);once.setTextColor(INK);once.setMinHeight(d(48));once.setChecked(draftOnce);
            form.addView(once);once.setOnCheckedChangeListener((view,b)->{draftOnce=b;clearDraftValidation();render();});
        }else if(draftOnce)heading(form,"חד־פעמי",19);
        if(draftOnce){
            addButton(form,"תאריך: "+(draftDate==null?"בחירה":bidi(draftDate.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.uuuu",Locale.US)))),WHITE,GREEN,LINE,48,this::chooseDate);
        }else{
            heading(form,"חוזר בכל שבוע",19);
            String[] days=ScheduleBook.WORKING_DAYS.split(" ");
            LinearLayout row=null;
            for(int i=0;i<7;i++){
                if(i%2==0){row=new LinearLayout(this);row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);form.addView(row);}
                final int day=i;CheckBox item=new CheckBox(this);item.setText(days[i]);item.setTextSize(18);item.setTextColor(INK);item.setMinHeight(d(48));
                item.setChecked(draftDays[i]);item.setOnCheckedChangeListener((v,checked)->{draftDays[day]=checked;clearDraftValidation();});
                row.addView(item,new LinearLayout.LayoutParams(0,-2,1));
            }
            row.addView(new Space(this),new LinearLayout.LayoutParams(0,d(48),1));
        }
        if(!draftOffOnly){gap(form,8);addButton(form,"הדלקה: "+(draftStart==null?"בחירת שעה":bidi(ScheduleBook.time(draftStart))),WHITE,GREEN,LINE,48,()->chooseTime(true));}
        gap(form,8);addButton(form,"כיבוי: "+(draftEnd==null?"בחירת שעה":bidi(ScheduleBook.time(draftEnd))),WHITE,GREEN,LINE,48,()->chooseTime(false));
        }
        gap(body,10);
        Button check=button("בדיקת הטיוטה",18,WHITE,GREEN,LINE,48,()->checkDraft(false));
        body.addView(check,new LinearLayout.LayoutParams(-1,-2));gap(body,8);
        Button save=button(scheduleBusy?"מעדכן את Tuya…":"שמירה ב־Tuya",20,scheduleBusy?WHITE:GREEN,scheduleBusy?MUTED:WHITE,scheduleBusy?LINE:0,54,()->checkDraft(true));
        body.addView(save,new LinearLayout.LayoutParams(-1,-2));gap(body,10);
        draftResults=col();draftResults.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);body.addView(draftResults);showDraftResults();
        info("הדלקה וכיבוי הן שתי פקודות",TimerEditor.RISK);
        back("חזרה לתזמונים");
    }
    private void clearDraftValidation(){
        draftChecked=false;draftError="";
        if(draftResults!=null)draftResults.removeAllViews();
    }
    private void showDraftResults(){
        if(draftResults==null)return;
        draftResults.removeAllViews();
        if(!draftError.isEmpty()){infoAt(draftResults,"אי אפשר לשמור כרגע",draftError);return;}
        if(scheduleBusy){infoAt(draftResults,"מעדכן את Tuya…","בודק את רשימת התזמונים וממתין לאישור מהשרת.");return;}
        if(!draftChecked)return;
        List<String> reasons=new ArrayList<>();TimerEditor.Plan plan=checkedDraft(reasons);
        if(!reasons.isEmpty()){infoAt(draftResults,"אי אפשר לשמור כרגע",String.join("\n",reasons)+"\nלא נשלחה בקשה לשנות תזמון.");return;}
        String warning=TimerEditor.planWarning(plan,draftOpening,draftSkip(),Instant.now(),cooldownMinutes());
        infoAt(draftResults,warning.isEmpty()?"הטופס תקין":"בדקו לפני שמירה",warning.isEmpty()?"עדיין לא נשמר דבר. לפני כתיבה האפליקציה תבדוק שוב את Tuya.":warning);
    }
    private void scheduleDialog(String title,String message){
        if(!resumed||isFinishing()||isDestroyed())return;
        new AlertDialog.Builder(this).setTitle(title).setMessage(message).setPositiveButton("הבנתי",null).show();
    }
    private String scheduleWriteBlocker(){
        if(demoMode())return "מצב הדגמה פעיל. כדי לשמור ב־Tuya, כבו אותו בהגדרות.";
        if(!phoneKeys.exists())return "לא נשמרו פרטי חיבור. הגדירו את החיבור ל־Tuya לפני שמירת תזמון.";
        if(scheduleBusy||cloudBusy||secretBusy||OfflineMode.busy())return "פעולה קודמת עדיין מתבצעת. המתינו לסיומה ונסו שוב.";
        return "";
    }
    private void checkDraft(boolean save){
        draftError="";
        if(save){
            String blocker=scheduleWriteBlocker();
            if(!blocker.isEmpty()){draftError=blocker;showDraftResults();scheduleDialog("אי אפשר לשמור כרגע",blocker);return;}
        }
        List<String> reasons=new ArrayList<>();TimerEditor.Plan plan=checkedDraft(reasons);
        draftChecked=true;showDraftResults();
        if(!reasons.isEmpty()){scheduleDialog("אי אפשר לשמור כרגע",String.join("\n",reasons)+"\nלא נשלחה בקשה לשנות תזמון.");return;}
        if(save)confirmSchedule(draftCompletePair?TimerEditor.Change.COMPLETE_PAIR:TimerEditor.Change.SAVE,draftSelected,plan);
    }
    private Set<String> draftSkip(){
        Set<String> skip=new HashSet<>();
        if(draftSelected!=null){
            skip.add(draftSelected.id);TimerEditor.Rows pair=draftOpening==null?null:TimerEditor.pairFor(draftOpening,draftSelected);
            if(pair!=null)skip.add(pair.off.id);
        }
        return skip;
    }
    private TimerEditor.Plan checkedDraft(List<String> errors){
        StringBuilder days=new StringBuilder();for(boolean d:draftDays)days.append(d?'1':'0');
        if(draftOnce&&draftDate==null)errors.add("בחרו תאריך.");
        if(!draftOnce&&"0000000".contentEquals(days))errors.add("בחרו לפחות יום אחד.");
        if(!draftOffOnly&&draftStart==null)errors.add("בחרו שעת הדלקה.");
        if(draftEnd==null)errors.add("בחרו שעת כיבוי. לא שומרים הדלקה בלי כיבוי מאוחר יותר.");
        if(!errors.isEmpty())return null;
        String prefix=TimerEditor.prefix(draftSelected);if(prefix==null)prefix=TimerEditor.newPrefix();
        TimerEditor.Plan plan=new TimerEditor.Plan(prefix,draftOnce?null:days.toString(),draftOnce?draftDate:null,draftStart,draftEnd,!draftOffOnly);
        ScheduleBook snapshot=draftOpening==null?new ScheduleBook(Collections.emptyList(),false):draftOpening;
        if(TimerEditor.exactWriteView(snapshot)&&draftMirrorOff==null)snapshot=TimerEditor.validationView(snapshot);
        errors.addAll(draftMirrorOff==null?TimerEditor.validate(plan,snapshot,draftSkip(),Instant.now(),cooldownMinutes()):
            TimerEditor.validateMirrorDraft(plan,snapshot,draftSelected,draftMirrorOff,Instant.now(),cooldownMinutes()));
        return plan;
    }
    private void chooseDate(){
        LocalDate today=LocalDate.now(ScheduleBook.ISRAEL),v=draftDate==null?today:draftDate;
        DatePickerDialog dialog=new DatePickerDialog(this,(p,y,m,d)->{draftDate=LocalDate.of(y,m+1,d);clearDraftValidation();render();},v.getYear(),v.getMonthValue()-1,v.getDayOfMonth());
        dialog.setTitle("תאריך לפי שעון ישראל");dialog.show();
    }
    private void chooseTime(boolean start){
        LocalTime value=start?draftStart:draftEnd;
        LocalTime initial=value==null?LocalTime.now(ScheduleBook.ISRAEL):value;
        TimePickerDialog selector=new TimePickerDialog(this,(v,h,m)->{
            if(start)draftStart=LocalTime.of(h,m);else draftEnd=LocalTime.of(h,m);
            clearDraftValidation();render();
        },initial.getHour(),initial.getMinute(),true);
        selector.setTitle(start?"שעת הדלקה · שעון ישראל":"שעת כיבוי · שעון ישראל");selector.show();
    }
    private void confirmSchedule(TimerEditor.Change change,ScheduleBook.Rule row,TimerEditor.Plan plan){
        String blocker=scheduleWriteBlocker();
        if(!blocker.isEmpty()){scheduleDialog("אי אפשר לשמור כרגע",blocker);return;}
        if(!resumed)return;
        final ScheduleBook opening=change==TimerEditor.Change.SAVE||change==TimerEditor.Change.COMPLETE_PAIR?draftOpening:scheduleBook;
        String identification=scheduleBlockReason(opening);
        if(!identification.isEmpty()){
            scheduleDialog("אי אפשר לשמור כרגע",identification+"\nלא נשלחה בקשה לשנות תזמון.");return;
        }
        ScheduleBook.Rule expectedMirrorOff=change==TimerEditor.Change.SAVE&&row!=null?draftMirrorOff:null;
        String title, message;
        if(change==TimerEditor.Change.SAVE||change==TimerEditor.Change.COMPLETE_PAIR){
            title=change==TimerEditor.Change.COMPLETE_PAIR?"להוסיף רק הדלקה?":row==null?"לשמור ב־Tuya?":"לעדכן את התזמון ב־Tuya?";
            String when=plan.off.date==null?ScheduleBook.days(plan.off.mask):bidi(plan.off.date.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.uuuu",Locale.US)));
            message=when+" · שעון ישראל\n"+(plan.on==null?"": "הדלקה: "+bidi(ScheduleBook.time(plan.on.clock))+"\n")+"כיבוי: "+bidi(ScheduleBook.time(plan.off.clock));
            if(change==TimerEditor.Change.COMPLETE_PAIR)message+="\nהכיבוי הקיים נשאר ללא שינוי.";
            else if(row!=null){
                TimerEditor.Rows old=TimerEditor.pairFor(opening,row);
                String was=old==null?"כיבוי "+bidi(ScheduleBook.time(row.clock)):
                    "הדלקה "+bidi(ScheduleBook.time(old.on.clock))+", כיבוי "+bidi(ScheduleBook.time(old.off.clock));
                message="לפני: "+was+"\n\nאחרי: "+message;
            }
            if(expectedMirrorOff!=null)message+=Boolean.TRUE.equals(row.enabled)?
                "\n\nההדלקה תושבת זמנית. נבדוק בשתי הרשימות שההדלקה מושבתת והכיבוי הישן פעיל. נחדש את ההדלקה רק אחרי אימות הכיבוי החדש. אם יש תקלה, בדקו אם ההדלקה פעילה או מושבתת.":
                "\n\nההדלקה כבר מושבתת. העריכה לא תפעיל אותה מחדש.";
            else if(row==null&&plan.on!=null)message+="\n\nתחילה יישמר הכיבוי. ההדלקה תישמר רק אחרי שנמצא כיבוי פעיל בשתי הרשימות.";
            String warn=TimerEditor.planWarning(plan,opening,draftSkip(),Instant.now(),cooldownMinutes());
            if(!warn.isEmpty())message+="\n\n"+warn;
            if(plan.on!=null)message+="\n\n"+TimerEditor.RISK;
        }else if(change==TimerEditor.Change.ENABLE){
            title="להפעיל תזמון ב־Tuya?";
            message=Boolean.TRUE.equals(row.on)?TimerEditor.RISK:"הפעולה מאפשרת כיבוי עתידי. היא לא מכבה את המתג עכשיו.";
            TimerEditor.Rows pair=TimerEditor.pairFor(opening,row);
            if(Boolean.TRUE.equals(row.on)&&TimerEditor.ordered(pair)){
                String warning=TimerEditor.planWarning(TimerEditor.planFor(pair),opening,TimerEditor.excluded(pair.on,pair.off),Instant.now(),cooldownMinutes());
                if(!warning.isEmpty())message=warning+"\n\n"+message;
            }
        }else if(change==TimerEditor.Change.DISABLE){
            title="להשבית תזמון?";
            if(Boolean.TRUE.equals(row.on)){
                title="להשבית רק את ההדלקה?";
                TimerEditor.Rows pair=TimerEditor.pairFor(opening,row);
                message="הדלקות עתידיות מהשורה הזאת יושבתו. לא נשלח שינוי לאף שורת כיבוי. הפעולה לא מכבה את הדוד עכשיו."+
                    (TimerEditor.ordered(pair)?"":" לא נמצא כיבוי שתואם לשעות ולימים שלה. אם יש ספק, כבו את הדוד במתג הפיזי.");
            }else message="הפעולה תשבית את פקודת הכיבוי העתידית, ולא תשנה את מצב המתג עכשיו.";
        }else{
            title="למחוק תזמון לצמיתות?";
            String when=row.oneDay==null?ScheduleBook.days(row.mask):bidi(row.oneDay.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.uuuu",Locale.US)));
            boolean start=Boolean.TRUE.equals(row.on);
            String zone=ScheduleBook.ISRAEL.equals(row.zone)?"שעון ישראל":bidi(row.zone.getId());
            message=(start?"הדלקה: ":"כיבוי: ")+bidi(ScheduleBook.time(row.clock))+" · "+when+" · "+zone+
                (row.name.isEmpty()||TimerEditor.prefix(row)!=null?"":"\nשם: "+row.name)+"\nקבוצה: "+bidi(row.id)+
                "\n\nרק השורה שנבחרה תימחק גם מ־Smart Life. הפעולה לא משנה את מצב המתג עכשיו."+
                (start?" כיבויים מתוזמנים יישארו ברשימה.":" לפני מחיקת כיבוי, ודאו במתג הפיזי שהוא כבוי ושהכיבוי הזה לא נדרש.");
        }
        new AlertDialog.Builder(this).setTitle(title).setMessage(message).setNegativeButton("ביטול",null)
            .setPositiveButton("אישור",(d,w)->writeSchedule(change,row,plan,opening)).show();
    }
    private void writeSchedule(TimerEditor.Change change,ScheduleBook.Rule row,TimerEditor.Plan plan,ScheduleBook opening){
        if(!resumed)return;
        String blocker=scheduleWriteBlocker();
        if(!blocker.isEmpty()||!OfflineMode.beginRead(prefs)){
            if(blocker.isEmpty())blocker="פעולה קודמת עדיין מתבצעת. המתינו לסיומה ונסו שוב.";
            if("scheduleDraft".equals(screen)){draftError=blocker;showDraftResults();}
            scheduleDialog("אי אפשר לשמור כרגע",blocker);return;
        }
        scheduleBusy=true;scheduleFeedback="";draftError="";int epoch=scheduleEpoch,min=cooldownMinutes();render();
        cloudWorker.execute(()->{
            TuyaClient.Keys keys=null;TuyaClient.Session session=null;ScheduleBook latest=null;
            boolean saved=false,attempted=false;String message;
            try{
                keys=phoneKeys.load();session=cloudClient.open(keys);
                latest=session.updateSchedules(change,opening,row,plan,scheduleHistory(),Clock.systemUTC(),min);
                saved=true;
                message=!session.timerWriteAttempted()?"לא נדרש שינוי. המצב תואם לבחירה.":
                    change==TimerEditor.Change.DELETE?"השורה שנבחרה הוסרה משתי הרשימות.":"השינוי אומת בשתי רשימות התזמונים. ביצוע פיזי לא אומת.";
            }catch(Exception e){
                if(session!=null){
                    attempted=session.timerWriteAttempted();
                    try{latest=session.reviewSchedules(scheduleHistory(),Clock.systemUTC());}catch(Exception ignored){}
                }
                message=keys==null?"לא ניתן לקרוא את פרטי החיבור מהטלפון. לא נשלחה בקשה לשנות תזמון.":TimerEditor.mutationFailure(e,attempted);
            }finally{if(keys!=null)keys.clear();OfflineMode.endRead();}
            ScheduleBook loaded=latest;String feedback=message;boolean keepDraft=!saved&&!attempted,showFailure=attempted&&!saved;
            handler.post(()->{
                if(isDestroyed())return;
                scheduleBusy=false;if(demoMode()||epoch!=scheduleEpoch)return;
                scheduleBook=loaded;scheduleNote="";scheduleFeedback=feedback;scheduleFetched=loaded==null?-1:SystemClock.elapsedRealtime();
                if("scheduleDraft".equals(screen)&&keepDraft){draftError=feedback;render();scheduleDialog("אי אפשר לשמור כרגע",feedback);}
                else if("scheduleDraft".equals(screen)||"schedules".equals(screen)){
                    screen="schedules";render();
                    if(showFailure)scheduleFailureDialog(feedback);
                    else if(keepDraft)scheduleDialog("לא בוצע שינוי",feedback);
                }
            });
        });
    }
    private void schedulePendingHelp(){
        String summary="הדוד שלי · בקשת תזמון שלא אומתה";
        try{ScheduleEvidence.Pending pending=ScheduleEvidence.read(scheduleHistory()).pending;
            if(pending!=null)summary=pending.supportSummary();
        }catch(java.io.IOException ignored){} // Local help stays available even if evidence cannot be read.
        final String copy=summary;
        new AlertDialog.Builder(this).setTitle("עזרה בשינוי שלא אומת")
            .setMessage("אם יש ספק שהדוד דולק, כבו במתג הפיזי. כיבוי עכשיו לא מבטל הדלקות עתידיות.\n\n"+
                "אם הרענון לא עזר, העתיקו את הפרטים והעבירו למי שהגדיר את המתג. בקשו ממנו לבדוק מה מתוזמן ב־Smart Life ומה אפשר לאמת מול תמיכת Tuya. עד אז, אל תסמכו על התזמון. אם יש חשש להדלקה עתידית, בקשו מחשמלאי דרך בטוחה למנוע אותה.\n\n"+
                "שינויים נשארים חסומים עד לאימות. אל תמחקו את נתוני האפליקציה: זה לא מבטל תזמונים בענן.\n\n"+copy)
            .setNegativeButton("סגירה",null).setPositiveButton("העתקת פרטים",(d,w)->{
                ClipboardManager clipboard=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
                if(clipboard!=null){clipboard.setPrimaryClip(ClipData.newPlainText("הדוד שלי",copy));Toast.makeText(this,"הפרטים הועתקו",Toast.LENGTH_SHORT).show();}
            }).show();
    }
    private void scheduleFailureDialog(String message){
        if(!resumed||isFinishing()||isDestroyed())return;
        new AlertDialog.Builder(this).setTitle("השינוי לא אומת").setMessage(message+"\nביצוע פיזי לא אומת. לכיבוי באפליקציה: לחצו לחיצה ארוכה על ׳כבה עכשיו׳ במסך המתג. כיבוי עכשיו אינו מבטל הדלקות עתידיות.")
            .setNegativeButton("חזרה לרשימה",null).setPositiveButton("למסך המתג",(d,w)->go("cloud")).show();
    }
    private void loadSchedules(boolean logs){loadSchedules(logs,false);}
    private void loadSchedules(boolean logs,boolean reviewNow){
        if(demoMode()||!phoneKeys.exists()||!resumed)return;
        long now=SystemClock.elapsedRealtime(),last=logs?logsFetched:scheduleFetched;
        if(!reviewNow&&last>=0&&now-last<4000)return;
        if(scheduleBusy||cloudBusy||secretBusy||!OfflineMode.beginRead(prefs)){
            Toast.makeText(this,"פעולה קודמת עדיין מתבצעת. אפשר לרענן בעוד רגע.",Toast.LENGTH_SHORT).show();return;
        }
        scheduleBusy=true;int epoch=scheduleEpoch;
        if(logs){switchLog=null;timingLog=null;switchLogNote=timingLogNote="";}
        else{scheduleBook=null;scheduleNote="";}
        render();
        cloudWorker.execute(()->{
            TuyaClient.Keys keys=null;ScheduleBook book=null;ScheduleBook.Log states=null,timing=null;
            String listError="",reportError="",timingError="";
            try{
                keys=phoneKeys.load();TuyaClient.Session session=cloudClient.open(keys);
                if(logs){
                    long end=System.currentTimeMillis(),start=end-ScheduleBook.LOG_WINDOW_MS;
                    try{states=session.operationLog(start,end,7);}catch(Exception e){reportError=scheduleIssue(e);}
                    try{timing=session.operationLog(start,end,10);}catch(Exception e){timingError=scheduleIssue(e);}
                }else{
                    book=session.reviewSchedules(scheduleHistory(),Clock.systemUTC());
                }
            }catch(Exception e){listError=reportError=timingError=scheduleIssue(e);}
            finally{if(keys!=null)keys.clear();OfflineMode.endRead();}
            final ScheduleBook parsed=book;final ScheduleBook.Log parsedSwitch=states,parsedTiming=timing;
            final String failure=listError,failedReports=reportError,failedTiming=timingError;
            handler.post(()->{
                if(isDestroyed())return;
                scheduleBusy=false;if(demoMode()||epoch!=scheduleEpoch)return;
                if(logs){switchLog=parsedSwitch;timingLog=parsedTiming;switchLogNote=failedReports;timingLogNote=failedTiming;logsFetched=SystemClock.elapsedRealtime();}
                else {scheduleBook=parsed;scheduleNote=failure;scheduleFetched=SystemClock.elapsedRealtime();}
                if("schedules".equals(screen)||"scheduleLogs".equals(screen)||"scheduleDraft".equals(screen))render();
            });
        });
    }
    private static String bidi(String text){return "\u2066"+text+"\u2069";}
    private static String rtlTime(Instant when){return bidi(ScheduleBook.israel(when));}
    private static String scheduleIssue(Exception e){
        if(e instanceof TuyaClient.TuyaError){int code=((TuyaClient.TuyaError)e).code;return "Tuya לא אישרה את הבקשה"+(code>0?" (קוד "+code+")":"")+".";}
        return "לא התקבלה תשובה תקינה מ־Tuya. בדקו את החיבור ואת הרשאת הפרויקט.";
    }
    private void info(String title,String text){infoAt(body,title,text);}
    private void infoAt(LinearLayout target,String title,String text){LinearLayout c=box(WHITE,LINE,15);c.addView(label(title,20,INK,true,false));c.addView(label(text,17,MUTED,false,false));target.addView(c);gap(target,10);}
    private static String iso(String p,long at){return new SimpleDateFormat(p,Locale.US).format(new Date(at));}
    private static String digits(long n){return String.format(Locale.US,"%02d:%02d",n/60,n%60);}
}
