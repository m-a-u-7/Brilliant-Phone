package com.beint.project.core.wrapper.sdk;

public class ZConferenceActiveUserUnit {
    private long lastActivityTime;
    private long startActivityTime;
    private int userId;
    private String userName;

    public ZConferenceActiveUserUnit(int i, String s, long a, long b) {
        userId = i;
        userName = s;
        startActivityTime = a;
        lastActivityTime = b;
    }

    public long getLastActivityTime() { return lastActivityTime; }
    public long getStartActivityTime() { return startActivityTime; }
    public int getUserId() { return userId; }
    public String getUserName() { return userName; }
    public void setLastActivityTime(long l) { lastActivityTime = l; }
}
