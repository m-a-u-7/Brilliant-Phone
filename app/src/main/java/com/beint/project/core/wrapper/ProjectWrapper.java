package com.beint.project.core.wrapper;

import android.util.Log;
import com.beint.project.core.MessageEvent;
import com.beint.project.core.RtmpEvent;
import java.nio.charset.Charset;

public class ProjectWrapper {
    public interface Listener {
        void onEvent(RtmpEvent e);
        void onChat(MessageEvent e);
        void onService(String a, String b);
    }

    private static volatile Listener listener;

    public static void setListener(Listener l) {
        listener = l;
    }

    public static void eventHandler(RtmpEvent e) {
        Log.i("BrilliantEngine", "eventHandler " + e);
        Listener l = listener;
        if (l != null) l.onEvent(e);
    }

    public static void chatHandler(MessageEvent e) {
        Listener l = listener;
        if (l != null) l.onChat(e);
    }

    public static void serviceHandler(String a, String b) {
        Log.d("BrilliantEngine", "serviceHandler " + a + " " + b);
        Listener l = listener;
        if (l != null) l.onService(a, b);
    }

    public static void serviceHandler(byte[] a, byte[] b) {
        if (a != null && b != null) {
            serviceHandler(new String(a), new String(b, Charset.forName("UTF-8")));
        }
    }

    public static void statisticsHandler(int a, int b, double c, double d, double e, int f, int g) {
        Listener l = listener;
        if (l != null) l.onService("statisticsHandler", "");
    }

    public static void statisticsBCHandler(int a, int b, int c) {
        Listener l = listener;
        if (l != null) l.onService("statisticsBCHandler", "");
    }

    public static void statisticsAudioP2PHandler(int a) {
        Listener l = listener;
        if (l != null) l.onService("statisticsAudioP2PHandler", "");
    }

    public static void statisticsVideoP2PHandler(int a) {
        Listener l = listener;
        if (l != null) l.onService("statisticsVideoP2PHandler", "");
    }

    public static void statisticsAcceptTimeHandler(int a) {
        Listener l = listener;
        if (l != null) l.onService("statisticsAcceptTimeHandler", "");
    }

    public static void socketEventHandler(int a) {
        Listener l = listener;
        if (l != null) l.onService("socketEventHandler", "" + a);
    }

    public static String getIpAddress() {
        try {
            for (java.net.NetworkInterface ni : java.util.Collections.list(java.net.NetworkInterface.getNetworkInterfaces())) {
                for (java.net.InetAddress a : java.util.Collections.list(ni.getInetAddresses())) {
                    if (!a.isLoopbackAddress() && a instanceof java.net.Inet4Address) {
                        return a.getHostAddress();
                    }
                }
            }
        } catch (Exception ignored) {}
        return "";
    }

    public static native void init(String dataFolder, String logName);
    public static native int start(String host, int port, String wsUrl, String udid, String sipHost,
                                   String username, String password, String a, String engineVersion, String model, String appVersion,
                                   String prefix, String protimeSip, int w, int h, int showOnline, int joinPush, int background);
    public static native int stop();
    public static native int unRegister(boolean b);
    public static native int reconnect(int i);
    public static native int isConnected();
    public static native long getLastPacketTime();
    public static native String getEngineVersion();
    public static native int prepareCall(String callId, String number);
    public static native int callVoip(String number, String type, String codec, int i, String callId, String ip, int j);
    public static native int call(String number, String type, String audioCodec, String videoCodec, int i,
                                  String callId, String ip, int j, String email, String first, String last, String hash);
    public static native int acceptCall(String a, String b, String callId, String ip, int i);
    public static native int declineCall(String callId);
    public static native int hangupCall(String callId);
    public static native int closeCall(String callId);
    public static native int holdCall(String callId, boolean b);
    public static native int trying(String a, String b, String c, String d, int i);
    public static native int reTrying();
    public static native boolean isCallIdle();
    public static native void sendAudio(byte[] b, int i);
    public static native int getAudio(byte[] b, int i);
    public static native int getAudioRate();
    public static native int getAudioBlockCountry();
    public static native int initAudioProcess(int frameLen, int route);
    public static native int destroyAudioProcess();
    public static native int setSpeakerphoneOn(boolean b);
    public static native int setAppState(boolean b);
    public static native void onNetChange(int i);
    public static native int sendPing();
    public static native void sendDtmf(String a, String b);
    public static native int setVideoHandler(ProxyVideoConsumerCallback c);
    public static native void startLogs();
}
