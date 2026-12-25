package il.boiler.demo;

import android.graphics.*;
import android.os.Bundle;
import android.view.*;
import android.widget.SeekBar;

/** The round dial: picks a duration, or shows the time left. */
final class ClockRing extends View {
    interface Picker {
        boolean canPick();
        void changed();
        void chooseExact();
    }
    private final UiActivity ui;private final DurationDial durationDial;private final Picker picker;
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);private float remaining=-1,thumb;
    private boolean selectable,dragging,edgeTracking;
    private final boolean isPicker;
    private int pickedMinutes;
    private float downX,downY;
    private int finger=-1;
    ClockRing(UiActivity ui,boolean isPicker,DurationDial dial,Picker picker){super(ui);this.ui=ui;this.isPicker=isPicker;this.durationDial=dial;this.picker=picker;}
    void remaining(float value){if(remaining!=value){remaining=value;invalidate();}}
    void selection(boolean pick,float position,int minutes){
        if(selectable!=pick){selectable=pick;setClickable(pick);setFocusable(pick);setImportantForAccessibility(pick?IMPORTANT_FOR_ACCESSIBILITY_YES:IMPORTANT_FOR_ACCESSIBILITY_NO);if(!pick)stopTouch();invalidate();}
        String title="בחירת משך חימום: "+(minutes==0?"לא נבחר משך":MainActivity.durationText(minutes));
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
        if(selectable&&picker.canPick()){
            if(action==android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)return nudge(1);
            if(action==android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)return nudge(-1);
            if(action==android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.getId()&&args!=null){
                if(durationDial.set(Math.max(0,Math.min(DurationDial.DIAL_MAX,Math.round(args.getFloat(android.view.accessibility.AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE))))))picker.changed();return true;
            }
        }
        return super.performAccessibilityAction(action,args);
    }
    private boolean nudge(int direction){if(picker.canPick()&&durationDial.step(direction)){picker.changed();return true;}return false;}
    @Override public boolean onKeyDown(int code,KeyEvent event){
        if(selectable&&(code==KeyEvent.KEYCODE_DPAD_UP||code==KeyEvent.KEYCODE_DPAD_RIGHT))return nudge(1);
        if(selectable&&(code==KeyEvent.KEYCODE_DPAD_DOWN||code==KeyEvent.KEYCODE_DPAD_LEFT))return nudge(-1);
        return super.onKeyDown(code,event);
    }
    @Override public boolean performClick(){super.performClick();if(!selectable||!picker.canPick())return false;picker.chooseExact();return true;}
    private void stopTouch(){
        if(finger!=-1&&getParent()!=null)getParent().requestDisallowInterceptTouchEvent(false);
        finger=-1;dragging=edgeTracking=false;durationDial.end();
    }
    @Override public boolean onTouchEvent(android.view.MotionEvent event){
        if(!selectable||!picker.canPick())return false;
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
            if(Math.hypot(x-downX,y-downY)>ViewConfiguration.get(ui).getScaledTouchSlop())dragging=true;
            if(dragging&&atEdge){
                if(edgeTracking){if(durationDial.move(angle))picker.changed();}
                else {durationDial.begin(angle);edgeTracking=true;}
            }else if(!atEdge){edgeTracking=false;durationDial.end();}
            if(eventAction==MotionEvent.ACTION_UP){boolean click=!dragging;stopTouch();if(click&&atEdge){if(durationDial.pick(angle))picker.changed();sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_SELECTED);}else if(click)performClick();else sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_SELECTED);}
        }
        return true;
    }
    @Override protected void onDraw(Canvas c){
        float inset=ui.d(13),cx=getWidth()/2f,cy=getHeight()/2f,rad=Math.min(cx,cy)-inset;
        if(rad<=0)return;
        RectF r=new RectF(cx-rad,cy-rad,cx+rad,cy+rad);
        p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeWidth(ui.d(7));p.setColor(UiActivity.TRACK);
        c.drawOval(r,p);
        if(isPicker&&pickedMinutes>0){
            p.setColor(UiActivity.PICK_ARC);
            if(thumb>=DurationDial.ARC)c.drawOval(r,p);
            else c.drawArc(r,-90,thumb,false,p);
        }
        float shown=!isPicker&&remaining>0?DurationDial.degrees(remaining):0;
        if(shown>0){p.setColor(UiActivity.RUN);c.drawArc(r,-90,shown,false,p);}
        for(int i=0;i<48;i++){
            float a=DurationDial.degrees(i*2.5f);double theta=Math.toRadians(a);float sx=(float)Math.sin(theta),sy=-(float)Math.cos(theta);
            boolean major=i%12==0;float outer=rad-ui.d(9),inner=outer-ui.d(major?9:i%4==0?6:3);
            p.setStyle(Paint.Style.STROKE);p.setColor(shown>0&&a<=shown?UiActivity.RUN:0xff8ba398);p.setStrokeWidth(ui.d(i%4==0?2:1));
            c.drawLine(cx+sx*outer,cy+sy*outer,cx+sx*inner,cy+sy*inner,p);
            if(isPicker&&major){p.setColor(UiActivity.MUTED);p.setStyle(Paint.Style.FILL);p.setTextSize(ui.d(11));p.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));p.setTextAlign(Paint.Align.CENTER);
                float labelRadius=rad-ui.d(28);c.drawText(Integer.toString(i*5/2),cx+sx*labelRadius,cy+sy*labelRadius-(p.ascent()+p.descent())/2,p);}
        }
        if((isPicker&&pickedMinutes<=DurationDial.DIAL_MAX)||shown>0){
            double theta=Math.toRadians(isPicker?thumb:shown);float x=cx+(float)Math.sin(theta)*rad,y=cy-(float)Math.cos(theta)*rad;
            p.setStyle(Paint.Style.FILL);p.setColor(UiActivity.WHITE);c.drawCircle(x,y,ui.d(isPicker?9:8),p);
            p.setColor(isPicker?(pickedMinutes==0?0xff77948a:UiActivity.GREEN):UiActivity.RUN);
            if(isPicker){p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(ui.d(3));c.drawCircle(x,y,ui.d(8),p);p.setStyle(Paint.Style.FILL);c.drawCircle(x,y,ui.d(2.4f),p);}
            else c.drawCircle(x,y,ui.d(6),p);
        }
    }
}
