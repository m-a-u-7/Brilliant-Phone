package com.beint.project.core.wrapper;

import java.math.BigInteger;

public abstract class ProxyPlugin {
    protected boolean swigCMemOwn;
    private long swigCPtr;

    public static long getCPtr(ProxyPlugin p) {
        return p == null ? 0L : p.swigCPtr;
    }

    public synchronized void delete() {
        swigCMemOwn = false;
        swigCPtr = 0L;
    }

    @Override
    protected void finalize() {
        delete();
    }

    public BigInteger getId() {
        return new BigInteger("1");
    }

    public abstract int getRate();
}
