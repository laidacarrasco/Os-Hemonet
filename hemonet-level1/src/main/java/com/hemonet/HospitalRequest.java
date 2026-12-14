package com.hemonet;

public class HospitalRequest {
    private final long sequence;
    private final String hospitalId;
    private final BloodGroup group;
    private final BloodComponent component;
    private final int unitsNeeded;
    private final PriorityLevel priority;

    public HospitalRequest(long sequence, String hospitalId, BloodGroup group,
            BloodComponent component, int unitsNeeded, PriorityLevel priority) {
        this.sequence = sequence;
        this.hospitalId = hospitalId;
        this.group = group;
        this.component = component;
        this.unitsNeeded = unitsNeeded;
        this.priority = priority;
    }

    public long getSequence() {
        return sequence;
    }

    public String getHospitalId() {
        return hospitalId;
    }

    public BloodGroup getGroup() {
        return group;
    }

    public BloodComponent getComponent() {
        return component;
    }

    public int getUnitsNeeded() {
        return unitsNeeded;
    }

    public PriorityLevel getPriority() {
        return priority;
    }


}
