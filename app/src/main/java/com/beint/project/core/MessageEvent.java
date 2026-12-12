package com.beint.project.core;

public final class MessageEvent {
    private int eventType;
    private String fileName;
    private int fileSize;
    private String from;
    private int instMessageType;
    private byte[] json;
    private byte[] message;
    private byte[] thumb;
    private String tid;

    public MessageEvent(byte[] a, byte[] b, byte[] c, int d, int e) {
        message = a;
        json = b;
        thumb = c;
        eventType = d;
        instMessageType = e;
    }

    public MessageEvent(byte[] a, byte[] b, int d, int e) {
        message = a;
        json = b;
        eventType = d;
        instMessageType = e;
    }

    public MessageEvent(byte[] a, int d) {
        message = a;
        eventType = d;
    }

    public MessageEvent(byte[] a, int d, int e) {
        message = a;
        eventType = d;
        instMessageType = e;
    }

    public MessageEvent(String a, String b, String c, int d, int e) {
        from = a;
        tid = b;
        fileName = c;
        eventType = d;
        instMessageType = e;
    }

    public int getEventType() { return eventType; }
    public String getFileName() { return fileName; }
    public int getFileSize() { return fileSize; }
    public String getFrom() { return from; }
    public int getInstMessageType() { return instMessageType; }
    public byte[] getJson() { return json; }
    public byte[] getMessage() { return message; }
    public byte[] getThumb() { return thumb; }
    public String getTid() { return tid; }
    public void setEventType(int i) { eventType = i; }
    public void setFileName(String s) { fileName = s; }
    public void setFileSize(int i) { fileSize = i; }
    public void setFrom(String s) { from = s; }
    public void setInstMessageType(int i) { instMessageType = i; }
    public void setJson(byte[] b) { json = b; }
    public void setMessage(byte[] b) { message = b; }
    public void setThumb(byte[] b) { thumb = b; }
    public void setTid(String s) { tid = s; }
}
