package com.hemonet;

import java.util.ArrayList;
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

    public HospitalFridge(String hospitalId) {
        this.hospitalId = hospitalId;
    }

    public String getHospitalId() { 
        return hospitalId; 
    }

    /**
     * Paso 2 de asignación: el hospital adquiere las unidades previamente reservadas a su nombre.
    */
    public void acquireReservedUnits(List<BloodUnit> reservedUnits) {
        mutex.lock();
        try {
            for (BloodUnit u : reservedUnits) {
                u.markInHospital();
                units.add(u);
                acquiredCount++;
                System.out.printf("[%s] ACQUIRED unit #%d (%s - %s) | State: %s -> %s%n",
                        hospitalId, u.getId(), u.getGroup(), u.getComponent(),
                        UnitState.RESERVED, u.getState());
            }
            if (!reservedUnits.isEmpty()) {
                fridgeWait.signalAll();
            }
        } finally {
            mutex.unlock();
        }
    }

    /**
     * Paso 3: el hospital consume una unidad disponible en su nevera (opcionalmente esperando un breve margen).
     */
    public boolean consumeNextAvailable(long waitMs) throws InterruptedException {
        mutex.lock();
        try {
            long deadline = System.nanoTime() + waitMs * 1_000_000L;
            while (units.isEmpty()) {
                long remainingNanos = deadline - System.nanoTime();
                if (remainingNanos <= 0) {
                    return false;
                }
                fridgeWait.awaitNanos(remainingNanos);
            }

            BloodUnit u = units.remove(0);
            u.markConsumed();
            consumedCount++;
            System.out.printf("[%s] CONSUMED unit #%d (%s - %s) | State: %s -> %s%n",
                    hospitalId, u.getId(), u.getGroup(), u.getComponent(),
                    UnitState.IN_HOSPITAL, u.getState());
            return true;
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
            return units.size();
        } finally {
            mutex.unlock();
        }
    }
}
