package com.beint.project.core.media.video.camera;

public class NV21Buffer {
    private final byte[] data;
    private final int width;
    private final int height;

    public NV21Buffer(byte[] data, int width, int height, Runnable r) {
        this.data = data;
        this.width = width;
        this.height = height;
    }

    public byte[] getData() { return data; }
    public int getWidth() { return width; }
    public int getHeight() { return height; }
    public void retain() {}
    public void release() {}
}
