package com.beint.project.core.wrapper;

public class ProxyAudioConsumer extends ProxyPlugin {
    private boolean isConference;

    @Override
    protected void finalize() {
        delete();
    }

    public long getGain() { return 0L; }

    @Override
    public int getRate() {
        return isConference ? 16000 : ProjectWrapper.getAudioRate();
    }

    public boolean isConference() { return isConference; }
    public final int pull(byte[] b, int i) { return ProjectWrapper.getAudio(b, i); }
    public boolean reset() { return false; }
    public void setConference(boolean b) { isConference = b; }
    public boolean setGain(long l) { return false; }
}
