package com.beint.project.core;

public final class ConferenceCommandCallBack extends RtmpEvent {
    private int command;
    private String sender;

    public ConferenceCommandCallBack(byte[] b, int i, int j) {
        if (b != null) sender = new String(b);
        command = i;
        eventType = SignalingEventType.fromValue(j);
    }

    public int getCommand() { return command; }
    public String getSender() { return sender; }
    public void setCommand(int i) { command = i; }
    public void setSender(String s) { sender = s; }
}
