package com.zangi.testcamera.camera2;

import java.nio.ByteBuffer;

public class JavaI420Buffer {
    private final int width;
    private final int height;
    private final ByteBuffer dataY;
    private final ByteBuffer dataU;
    private final ByteBuffer dataV;
    private final int strideY;
    private final int strideU;
    private final int strideV;

    public JavaI420Buffer(
            int width,
            int height,
            ByteBuffer dataY,
            int strideY,
            ByteBuffer dataU,
            int strideU,
            ByteBuffer dataV,
            int strideV,
            Runnable releaseCallback) {
        this.width = width;
        this.height = height;
        this.dataY = dataY;
        this.strideY = strideY;
        this.dataU = dataU;
        this.strideU = strideU;
        this.dataV = dataV;
        this.strideV = strideV;
    }

    public int getWidth() { return width; }
    public int getHeight() { return height; }
    public ByteBuffer getDataY() { return dataY; }
    public ByteBuffer getDataU() { return dataU; }
    public ByteBuffer getDataV() { return dataV; }
    public int getStrideY() { return strideY; }
    public int getStrideU() { return strideU; }
    public int getStrideV() { return strideV; }
    public void retain() {}
    public void release() {}
}
