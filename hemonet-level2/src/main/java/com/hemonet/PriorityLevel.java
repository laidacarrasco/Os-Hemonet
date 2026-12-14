package com.hemonet;

public enum PriorityLevel {
    CRITICAL(3), URGENT(2), ROUTINE(1);

    private final int weight;

    PriorityLevel(int weight) {
        this.weight = weight;
    }

    public int getWeight() {
        return weight;
    }
}