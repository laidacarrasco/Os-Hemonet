package com.hemonet;

public class BloodUnit {
    private final long id;
    private final BloodGroup group;
    private final BloodComponent component;
    private final int expirationDay;
    private UnitState state = UnitState.AVAILABLE;
    private String reservedForHospitalId;

    public BloodUnit(long id, BloodGroup group, BloodComponent component, int expirationDay) {
        this.id = id;
        this.group = group;
        this.component = component;
        this.expirationDay = expirationDay;
    }

    public long getId() {
        return id;
    }

    public BloodGroup getGroup() {
        return group;
    }

    public BloodComponent getComponent() {
        return component;
    }

    public int getExpirationDay() {
        return expirationDay;
    }

    public synchronized UnitState getState() {
        return state;
    }

    public synchronized String getReservedForHospitalId() {
        return reservedForHospitalId;
    }

    public synchronized void markReserved(String hospitalId) {
        if (state != UnitState.AVAILABLE) {
            throw new IllegalStateException("Unit " + id + " not available to reserve (state: " + state + ")");
        }
        this.state = UnitState.RESERVED;
        this.reservedForHospitalId = hospitalId;
    }

    public synchronized void markInHospital() {
        if (state != UnitState.RESERVED) {
            throw new IllegalStateException("Unit " + id + " is not reserved (state: " + state + ")");
        }
        this.state = UnitState.IN_HOSPITAL;
    }

    public synchronized void markConsumed() {
        if (state != UnitState.IN_HOSPITAL) {
            throw new IllegalStateException("Unit " + id + " is not in hospital (state: " + state + ")");
        }
        this.state = UnitState.CONSUMED;
    }

}
