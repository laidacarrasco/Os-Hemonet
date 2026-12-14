package com.hemonet;

public enum BloodComponent {
    PLATELETS(5),
    HEMATIES(42), 
    PLASMA(365);

    private final int shelfLifeDays;

    BloodComponent(int shelfLifeDays) {
        this.shelfLifeDays = shelfLifeDays;
    }

    public int getShelfLifeDays() {
        return shelfLifeDays;
    } 

    public long toScaledLifetimeMillis(long millisPerSimulatedDay) {
        return shelfLifeDays * millisPerSimulatedDay;
    }
}