package com.hemonet;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

public class HospitalFridge {
    private final String hospitalId;
    private final Lock mutex = new ReentrantLock(true);
    private final Condition fridgeWait = mutex.newCondition();
    private final List<BloodUnit> units = new ArrayList<>();
    private int acquiredCount = 0;
    private int consumedCount = 0;
    private int lostInTransit = 0;

    public HospitalFridge(String hospitalId) {
        this.hospitalId = hospitalId;
    }

    public String getHospitalId() {
        return hospitalId;
    }

    public void acquireReservedUnits(List<BloodUnit> reservedUnits) {
        mutex.lock();
        try {
            for (BloodUnit u : reservedUnits) {
                if (!u.tryMarkInHospital()) {
                    lostInTransit++;   // expired between reservation and delivery
                    continue;
                }
                units.add(u);
                acquiredCount++;
                System.out.printf("[%s] ACQUIRED unit #%d (%s - %s) | State: %s -> %s%n",
                        hospitalId, u.getUnitId(), u.getGroup(), u.getComponent(),
                        UnitState.RESERVED, u.getUnitState());
            }
            if (!units.isEmpty()) {
                fridgeWait.signalAll();
            }
        } finally {
            mutex.unlock();
        }
    }

    public boolean consumeNextAvailable(long waitMs) throws InterruptedException {
        mutex.lock();
        try {
            long deadline = System.nanoTime() + waitMs * 1_000_000L;
            while (true) {
                units.removeIf(u -> u.getUnitState() == UnitState.EXPIRED);
                if (units.isEmpty()) {
                    long remainingNanos = deadline - System.nanoTime();
                    if (remainingNanos <= 0L) {
                        return false;
                    }
                    fridgeWait.awaitNanos(remainingNanos);
                    continue;
                }

                units.sort(Comparator.comparingInt(BloodUnit::getExpirationDay)
                        .thenComparingLong(BloodUnit::getUnitId));
                BloodUnit u = units.remove(0);
                if (!u.tryConsume()) {
                    continue;          // it expired just now: try the next one
                }
                consumedCount++;
                System.out.printf("[%s] CONSUMED unit #%d (%s - %s) | State: %s -> %s%n",
                        hospitalId, u.getUnitId(), u.getGroup(), u.getComponent(),
                        UnitState.IN_HOSPITAL, u.getUnitState());
                return true;
            }
        } finally {
            mutex.unlock();
        }
    }

    public int getLostInTransit() {
        mutex.lock();
        try {
            return lostInTransit;
        } finally {
            mutex.unlock();
        }
    }

    public int getAcquiredCount() {
        mutex.lock();
        try {
            return acquiredCount;
        } finally {
            mutex.unlock();
        }
    }

    public int getConsumedCount() {
        mutex.lock();
        try {
            return consumedCount;
        } finally {
            mutex.unlock();
        }
    }

    public int getCurrentStock() {
        mutex.lock();
        try {
            units.removeIf(u -> u.getUnitState() == UnitState.EXPIRED);
            return units.size();
        } finally {
            mutex.unlock();
        }
    }
}