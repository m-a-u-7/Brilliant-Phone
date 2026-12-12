package com.beint.project.core.wrapper.sdk;

import java.util.HashMap;
import java.util.Map;

public class ZConferenceParticipant {
    private final String name;
    private final int participantId;
    private final Map<Integer, String> properties;

    public ZConferenceParticipant(int i, String s, HashMap<Integer, String> m) {
        participantId = i;
        name = s;
        properties = m;
    }

    public ZConferenceParticipant(int i, String s) {
        participantId = i;
        name = s;
        properties = new HashMap<>();
    }

    public Map<Integer, String> getAll() {
        synchronized (properties) {
            return new HashMap<>(properties);
        }
    }

    public int getId() { return participantId; }
    public String getName() { return name; }

    public String getProperty(int i) {
        synchronized (properties) {
            return properties.get(i);
        }
    }

    public void setProperty(int i, String s) {
        synchronized (properties) {
            properties.put(i, s);
        }
    }
}
