package il.boiler.demo;

import android.content.SharedPreferences;

/** Process-wide fence: entering demo cannot race a queued or running cloud transaction. */
final class OfflineMode {
    static final String KEY="demoMode";
    private static int reads;
    static boolean isDemo(SharedPreferences prefs){return prefs.getBoolean(KEY,!"cloud".equals(prefs.getString("homeView","")));}
    static void migrate(SharedPreferences prefs,boolean hasKeys){
        if(!prefs.contains(KEY))prefs.edit().putBoolean(KEY,!hasKeys||"home".equals(prefs.getString("homeView",""))).apply();
    }
    static synchronized boolean beginRead(SharedPreferences prefs){
        if(reads!=0||isDemo(prefs))return false;reads++;return true;
    }
    static synchronized void endRead(){if(reads>0)reads--;}
    static synchronized boolean busy(){return reads>0;}
    static synchronized boolean setDemo(SharedPreferences prefs,boolean demo){
        if(reads!=0)return false;prefs.edit().putBoolean(KEY,demo).apply();return true;
    }
}
