package com.hemonet;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.locks.ReentrantReadWriteLock;

public final class CentralInventory {
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock(true);
    private final Map<BloodGroup, Map<BloodComponent, List<BloodUnit>>> stock = new EnumMap<>(BloodGroup.class);
    private final Set<Long> reservedIds = new HashSet<>();
    private int totalReserved = 0;

    public CentralInventory() {
        for (BloodGroup g : BloodGroup.values()) {
            Map<BloodComponent, List<BloodUnit>> byComp = new EnumMap<>(BloodComponent.class);
            for (BloodComponent c : BloodComponent.values()) {
                byComp.put(c, new ArrayList<>());
            }
            stock.put(g, byComp);
        }
    }

    public void addUnits(List<BloodUnit> units) {
        lock.writeLock().lock();
        try {
            for (BloodUnit u : units) {
                stock.get(u.getGroup()).get(u.getComponent()).add(u);
            }
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * Paso 1 de asignación: reserva en exclusiva las unidades solicitadas para un hospital.
     */
    public List<BloodUnit> reserveUnits(BloodGroup group, BloodComponent component, int quantity, String hospitalId) {
        lock.writeLock().lock();
        try {
            List<BloodUnit> list = stock.get(group).get(component);
            int available = 0;
            for (BloodUnit u : list) {
                if (u.getState() == UnitState.AVAILABLE) {
                    available++;
                }
            }
            if (available < quantity) {
                return List.of();
            }

            List<BloodUnit> reserved = new ArrayList<>(quantity);
            Iterator<BloodUnit> it = list.iterator();
            while (it.hasNext() && reserved.size() < quantity) {
                BloodUnit u = it.next();
                if (u.getState() == UnitState.AVAILABLE && reservedIds.add(u.getId())) {
                    u.markReserved(hospitalId); 
                    reserved.add(u);
                    totalReserved++;
                    it.remove();
                }
            }
            return reserved;
        } finally {
            lock.writeLock().unlock();
        }
    }

    public int getTotalReserved() {
        lock.readLock().lock();
        try {
            return totalReserved;
        } finally {
            lock.readLock().unlock();
        }
    }

    public int getTotalAvailable() {
        lock.readLock().lock();
        try {
            int total = 0;
            for (BloodGroup g : BloodGroup.values()) {
                for (BloodComponent c : BloodComponent.values()) {
                    for (BloodUnit u : stock.get(g).get(c)) {
                        if (u.getState() == UnitState.AVAILABLE) {
                            total++;
                        }
                    }
                }
            }
            return total;
        } finally {
            lock.readLock().unlock();
        }
    }
}