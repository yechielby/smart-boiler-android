package il.boiler.demo;

import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.*;
import android.widget.*;

/** The app's palette and the few right-to-left building blocks that every screen is made of. */
abstract class UiActivity extends Activity {
    static final int RUN=0xffa34425, PICK_ARC=0xff507e70, SOFT=0xffe8f2ed, TRACK=0xffdce7df, WARM=0xfff4e6dd;
    static final int GROUND=0xfff5f1eb, WHITE=0xfffffdf9, INK=0xff162f2a, MUTED=0xff475c55,
        GREEN=0xff185649, LINE=0xffd7ded7, AMBER=0xffffedca, BROWN=0xff694811, RED=0xff943831;

    final int d(float dp){return Math.round(dp * getResources().getDisplayMetrics().density);}
    final GradientDrawable bg(int fill,float radius,int border){GradientDrawable b=new GradientDrawable();b.setColor(fill);b.setCornerRadius(d(radius));if(border!=0)b.setStroke(d(1),border);return b;}
    final LinearLayout col(){LinearLayout v=new LinearLayout(this);v.setOrientation(LinearLayout.VERTICAL);v.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);return v;}
    final LinearLayout row(){LinearLayout v=new LinearLayout(this);v.setOrientation(LinearLayout.HORIZONTAL);v.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);v.setBaselineAligned(false);return v;}
    final TextView label(String s,int size,int color,boolean bold,boolean center){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));t.setGravity(center?Gravity.CENTER:Gravity.START|Gravity.CENTER_VERTICAL);t.setPadding(0,d(2),0,d(2));return t;}
    final void heading(LinearLayout root,String s,int size){TextView t=label(s,size,INK,true,false);if(Build.VERSION.SDK_INT>=28)t.setAccessibilityHeading(true);root.addView(t);}
    final void gap(LinearLayout root,int dp){root.addView(new Space(this),new LinearLayout.LayoutParams(1,d(dp)));}
    final Button button(String s,int size,int bg,int fg,int line,int min,Runnable r){Button b=new Button(this);b.setAllCaps(false);b.setText(s);b.setTextSize(size);b.setTextColor(fg);b.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));b.setLetterSpacing(0);b.setMinimumHeight(d(min));b.setMinHeight(d(min));b.setMinimumWidth(0);b.setMinWidth(0);b.setPadding(d(10),d(10),d(10),d(10));b.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x23000000),bg(bg,17,line),null));b.setStateListAnimator(null);b.setOnClickListener(v->r.run());return b;}
    final void addButton(LinearLayout target,String title,int fill,int fg,int line,int min,Runnable click){target.addView(button(title,22,fill,fg,line,min,click),new LinearLayout.LayoutParams(-1,-2));}
    final LinearLayout box(int fill,int stroke,int pad){LinearLayout card=col();card.setPadding(d(pad),d(pad),d(pad),d(pad));card.setBackground(bg(fill,23,stroke));return card;}
    static String bidi(String text){return "\u2066"+text+"\u2069";}
    final void infoAt(LinearLayout target,String title,String text){LinearLayout c=box(WHITE,LINE,15);c.addView(label(title,20,INK,true,false));c.addView(label(text,17,MUTED,false,false));target.addView(c);gap(target,10);}
}
