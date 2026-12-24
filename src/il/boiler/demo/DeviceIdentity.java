package il.boiler.demo;

/** Cosmetic metadata only. Never used by connection, scheduling or command code. */
final class DeviceIdentity {
    static final int OTHER=6;
    static final String[] TYPES={"בויילר","מזגן","תנור חימום","מאוורר","תאורה","שקע חכם","אחר"};
    static final int[] TYPE_ICONS={0,1,2,3,4,5,18};
    static final String[] ICONS={"boiler","ac","heater","fan","light","plug","clock","sun","snow","bolt","home","leaf","wind","drops","switch","gear","wifi","box","other","water"};
    static final String[] LABELS={"בויילר","מזגן","תנור חימום","מאוורר","מנורה","שקע","שעון","שמש","פתית שלג","ברק","בית","עלה","רוח","טיפות","מתג","גלגל שיניים","רשת אלחוטית","קופסה","אחר","מים"};
    static int type(int t){return t>=0&&t<TYPES.length?t:0;}
    static int icon(int id){return id>=0&&id<ICONS.length?id:TYPE_ICONS[OTHER];}
    static int iconFor(int t,int id){t=type(t);return t==OTHER?icon(id):TYPE_ICONS[t];}
    static String name(String raw){return raw==null?"":raw.replaceAll("[\u202A-\u202E\u2066-\u2069\\p{Cntrl}]","").trim();}
    static String title(int t,String raw){String n=name(raw);return !n.isEmpty()?n:type(t)==0?"הדוד שלי":TYPES[type(t)];}
    static String dialTitle(int t,String raw){String n=name(raw);return !n.isEmpty()?n:TYPES[type(t)];}
    private DeviceIdentity(){}
}
