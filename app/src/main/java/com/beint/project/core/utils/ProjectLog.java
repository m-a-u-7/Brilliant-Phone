package com.beint.project.core.utils;

import android.util.Log;

public class ProjectLog {
    public static void d(String t, String m) { Log.d(t, String.valueOf(m)); }
    public static void i(String t, String m) { Log.i(t, String.valueOf(m)); }
    public static void e(String t, String m) { Log.e(t, String.valueOf(m)); }
    public static void w(String t, String m) { Log.w(t, String.valueOf(m)); }
    public static void v(String t, String m) { Log.v(t, String.valueOf(m)); }
    public static void log(String m) { Log.d("ProjectLog", String.valueOf(m)); }
    public static void printLog(String m) { Log.d("ProjectLog", String.valueOf(m)); }
}
