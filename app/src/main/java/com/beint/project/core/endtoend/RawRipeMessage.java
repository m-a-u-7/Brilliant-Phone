package com.beint.project.core.endtoend;

public class RawRipeMessage {
    private final int errorCode;
    private int mKeyLength;
    private byte[] mMsgText;
    private byte[] mRecData;

    public RawRipeMessage(byte[] a, byte[] b, int i, int j) {
        mMsgText = a;
        mKeyLength = i;
        mRecData = b;
        errorCode = j;
    }

    public RawRipeMessage(int i) {
        errorCode = i;
    }

    public int getErrorCode() { return errorCode; }
    public int getKeyLength() { return mKeyLength; }
    public byte[] getMsgText() { return mMsgText; }
    public byte[] getRecData() { return mRecData; }
    public void setKeyLength(int i) { mKeyLength = i; }
    public void setMsgText(byte[] b) { mMsgText = b; }
    public void setRecData(byte[] b) { mRecData = b; }
}
