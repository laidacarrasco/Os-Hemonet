package com.hemonet;

import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

public class BloodUnit extends Thread{
    private final long id;
    private final BloodGroup group;
    private final BloodComponent component;
    private final int expirationDay;
    private final long expirationDeadlineNanos;
    private final SimulationMonitor monitor;

    private final Lock mutex = new ReentrantLock(true);
    private final Condition stateWait = mutex.newCondition();

    private UnitState state = UnitState.AVAILABLE;
    private String reservedForHospitalId;

    public BloodUnit(long id, BloodGroup group, BloodComponent component,
                     int expirationDay, long lifetimeMillis, SimulationMonitor monitor) {
        super("BloodUnit-" + id);
        this.id = id;
        this.group = group;
        this.component = component;
        this.expirationDay = expirationDay;
        this.expirationDeadlineNanos = System.nanoTime() + lifetimeMillis * 1_000_000L;
        this.monitor = monitor;
    }

    public long getUnitId() {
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

    public UnitState getUnitState() {
        mutex.lock();
        try {
            return state;
        } finally {
            mutex.unlock();
        }
    }

    public String getReservedForHospitalId() {
        mutex.lock();
        try {
            return reservedForHospitalId;
        } finally {
            mutex.unlock();
        }
    }

    public void markReserved(String hospitalId) {
        mutex.lock();
        try {
            if (state != UnitState.AVAILABLE) {
                throw new IllegalStateException("Unit " + id + " not available to reserve (state: " + state + ")");
            }
            this.state = UnitState.RESERVED;
            this.reservedForHospitalId = hospitalId;
            stateWait.signalAll();
        } finally {
            mutex.unlock();
        }
    }

    public void markInHospital() {
        mutex.lock();
        try {
            if (state != UnitState.RESERVED) {
                throw new IllegalStateException("Unit " + id + " is not reserved (state: " + state + ")");
            }
            this.state = UnitState.IN_HOSPITAL;
            stateWait.signalAll();
        } finally {
            mutex.unlock();
        }
    }

    public void markConsumed() {
        mutex.lock();
        try {
            if (state != UnitState.IN_HOSPITAL) {
                throw new IllegalStateException("Unit " + id + " is not in hospital (state: " + state + ")");
            }
            this.state = UnitState.CONSUMED;
            stateWait.signalAll();
        } finally {
            mutex.unlock();
        }
    }

    /** Atomic: succeeds only if the unit is AVAILABLE right now. */
    public boolean tryReserve(String hospitalId) {
        mutex.lock();
        try {
            if (state != UnitState.AVAILABLE) {
                return false;
            }
            this.state = UnitState.RESERVED;
            this.reservedForHospitalId = hospitalId;
            stateWait.signalAll();
            return true;
        } finally {
            mutex.unlock();
        }
    }

    /** Atomic: succeeds only if the unit is still RESERVED (it may have expired in transit). */
    public boolean tryMarkInHospital() {
        mutex.lock();
        try {
            if (state != UnitState.RESERVED) {
                return false;
            }
            this.state = UnitState.IN_HOSPITAL;
            stateWait.signalAll();
            return true;
        } finally {
            mutex.unlock();
        }
    }

    /** Atomic: succeeds only if the unit is still IN_HOSPITAL (not expired). */
    public boolean tryConsume() {
        mutex.lock();
        try {
            if (state != UnitState.IN_HOSPITAL) {
                return false;
            }
            this.state = UnitState.CONSUMED;
            stateWait.signalAll();
            return true;
        } finally {
            mutex.unlock();
        }
    }

    public void forceExpire() {
        mutex.lock();
        try {
            if (state == UnitState.CONSUMED || state == UnitState.EXPIRED) {
                return;
            }
            this.state = UnitState.EXPIRED;
            if (monitor != null) {
                monitor.incrementExpired();
            }
            System.out.printf("[EXPIRY] Unit #%d (%s - %s) EXPIRED%n", id, group, component);
            stateWait.signalAll();
        } finally {
            mutex.unlock();
        }
    }

    @Override
    public void run() {
        mutex.lock();
        try {
            while (state != UnitState.CONSUMED && state != UnitState.EXPIRED) {
                long remainingNanos = expirationDeadlineNanos - System.nanoTime();
                if (remainingNanos <= 0L) {
                    this.state = UnitState.EXPIRED;
                    if (monitor != null) {
                        monitor.incrementExpired();
                    }
                    System.out.printf("[EXPIRY] Unit #%d (%s - %s) EXPIRED%n", id, group, component);
                    break;
                }
                stateWait.awaitNanos(remainingNanos);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            mutex.unlock();
        }
    }

}