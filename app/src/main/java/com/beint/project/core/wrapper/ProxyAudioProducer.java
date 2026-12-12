package com.beint.project.core.wrapper;

public class ProxyAudioProducer extends ProxyPlugin {
    private boolean isConference;

    public int destroyAEC() { return ProjectWrapper.destroyAudioProcess(); }

    @Override
    protected void finalize() {}

    public long getGain() { return 0L; }

    @Override
    public int getRate() { return ProjectWrapper.getAudioRate(); }

    public int initAEC(int a, int b) { return ProjectWrapper.initAudioProcess(a, b); }
    public boolean isConference() { return isConference; }
    public final void push(byte[] b, int i) { ProjectWrapper.sendAudio(b, i); }
    public void setConference(boolean b) { isConference = b; }
    public boolean setGain(long l) { return false; }
    public int setSpeakerphoneOn(boolean b) { return ProjectWrapper.setSpeakerphoneOn(b); }
}
