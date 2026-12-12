package com.beint.project.core;

import java.io.Serializable;

public class RtmpEvent implements Serializable {
    private byte[] activeUsersData;
    private String avatarHash;
    private int bData;
    private String callId;
    private String callNumber;
    private long callTime;
    private String callType;
    private String displayName;
    protected SignalingEventType eventType;
    private String firstName;
    private String incomingCallId;
    private int isVoip;
    private int isXmppConnect;
    private String lastName;
    private boolean local;
    private String messageType;
    private String playName;
    private String publishName;
    private int reason;
    private long registerDiffTime;
    private long registerTime;
    private String settings;
    private String stunIp;
    private String syncNumber;

    public RtmpEvent() {}

    public RtmpEvent(byte[] b, int i) {
        eventType = SignalingEventType.fromValue(i);
        activeUsersData = b;
    }

    public RtmpEvent(String a, String b, String c, String d, String e, String f, String g, String h, String i2, int j, int k, long l, long m, long n) {
        messageType = a;
        callNumber = b;
        displayName = c;
        callId = d;
        publishName = e;
        playName = f;
        stunIp = g;
        bData = j;
        eventType = SignalingEventType.fromValue(k);
        settings = h;
        callType = i2;
        callTime = l;
        registerTime = m;
        registerDiffTime = n;
    }

    public RtmpEvent(byte[] a, byte[] b, byte[] c, byte[] d, byte[] e, byte[] f, byte[] g, byte[] h, byte[] i2, byte[] j, int k, int l, long m, long n, long o, byte[] p, byte[] q, byte[] r, int s, int t, int u) {
        if (a != null) messageType = new String(a);
        if (b != null) callNumber = new String(b);
        if (c != null) displayName = new String(c);
        if (e != null) callId = new String(e);
        if (f != null) publishName = new String(f);
        if (g != null) playName = new String(g);
        if (h != null) stunIp = new String(h);
        if (i2 != null) settings = new String(i2);
        if (j != null) callType = new String(j);
        bData = k;
        eventType = SignalingEventType.fromValue(l);
        callTime = m;
        registerTime = n;
        registerDiffTime = o;
        if (p != null) firstName = new String(p);
        if (q != null) lastName = new String(q);
        if (r != null) avatarHash = new String(r);
        isVoip = s;
        isXmppConnect = t;
        reason = u;
        if (d != null) incomingCallId = new String(d);
    }

    public RtmpEvent(String a, String b, String c, String d, String e, String f, String g, String h, String i2, boolean j, int k, long l, long m, long n) {
        messageType = a;
        callNumber = b;
        displayName = c;
        callId = d;
        publishName = e;
        playName = f;
        stunIp = g;
        settings = h;
        callType = i2;
        bData = j ? 1 : 0;
        eventType = SignalingEventType.fromValue(k);
        callTime = l;
        registerTime = m;
        registerDiffTime = n;
    }

    public RtmpEvent(String a, String b, String c, String d, String e, SignalingEventType t) {
        messageType = a;
        callNumber = b;
        callId = c;
        publishName = d;
        playName = e;
        eventType = t;
        local = true;
    }

    public RtmpEvent(String a, String b, String c, String d, String e, SignalingEventType t, String f) {
        messageType = a;
        callNumber = b;
        callId = c;
        publishName = d;
        playName = e;
        eventType = t;
        local = true;
        syncNumber = f;
    }

    public byte[] getActiveUsersData() { return activeUsersData; }
    public String getAvatarHash() { return avatarHash; }
    public String getCallId() { return callId; }

    public String getCallNumber() {
        String s = callNumber;
        if (s != null && s.startsWith("sip:") && s.contains("@")) {
            callNumber = s.substring(4, s.indexOf("@"));
        }
        return callNumber;
    }

    public long getCallTime() { return callTime; }
    public String getCallType() { return callType; }
    public String getDisplayName() { return displayName; }
    public SignalingEventType getEventType() { return eventType; }
    public String getFirstName() { return firstName; }
    public String getIncomingCallId() { return incomingCallId; }
    public int getIsVoip() { return isVoip; }
    public int getIsXmppConnect() { return isXmppConnect; }
    public String getLastName() { return lastName; }
    public String getMessageType() { return messageType; }
    public String getPlayName() { return playName; }
    public String getPublishName() { return publishName; }
    public int getReason() { return reason; }
    public long getRegisterDiffTime() { return registerDiffTime; }
    public long getRegisterTime() { return registerTime; }
    public String getSettings() { return settings; }
    public String getStunIp() { return stunIp; }
    public String getSyncNumber() { return syncNumber; }
    public boolean isLocal() { return local; }
    public int isbData() { return bData; }
    public void setActiveUsersData(byte[] b) { activeUsersData = b; }
    public void setAvatarHash(String s) { avatarHash = s; }
    public void setCallType(String s) { callType = s; }
    public void setFirstName(String s) { firstName = s; }
    public void setIncomingCallId(String s) { incomingCallId = s; }
    public void setIsVoip(int i) { isVoip = i; }
    public void setIsXmppConnect(int i) { isXmppConnect = i; }
    public void setLastName(String s) { lastName = s; }
    public void setReason(int i) { reason = i; }

    @Override
    public String toString() {
        return "RtmpEvent{type=" + eventType + ",callNumber=" + callNumber + ",callId=" + callId
                + ",incomingCallId=" + incomingCallId + ",isVoip=" + isVoip + ",reason=" + reason + ",settings=" + settings + "}";
    }
}
