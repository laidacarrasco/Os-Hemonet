package com.hemonet;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.locks.ReentrantReadWriteLock;

public final class CentralInventory {
    private final ReentrantReadWriteLock rwMutex = new ReentrantReadWriteLock(true);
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
        rwMutex.writeLock().lock();
        try {
            for (BloodUnit u : units) {
                if (u.getUnitState() == UnitState.AVAILABLE) {
                    stock.get(u.getGroup()).get(u.getComponent()).add(u);
                }
            }
        } finally {
            rwMutex.writeLock().unlock();
        }
    }

    /**
     * Reserves matching available units using FEFO (earliest expirationDay first).
     */
    public List<BloodUnit> reserveUnits(BloodGroup group, BloodComponent component, int quantity, String hospitalId) {
        rwMutex.writeLock().lock();
        try {
            List<BloodUnit> list = stock.get(group).get(component);
            list.sort(Comparator.comparingInt(BloodUnit::getExpirationDay)
                    .thenComparingLong(BloodUnit::getUnitId));

            // Remove expired or non-available entries first
            list.removeIf(u -> u.getUnitState() != UnitState.AVAILABLE);

            if (list.size() < quantity) {
                return List.of();
            }

            List<BloodUnit> reserved = new ArrayList<>(quantity);
            Iterator<BloodUnit> it = list.iterator();
            while (it.hasNext() && reserved.size() < quantity) {
                BloodUnit u = it.next();
                if (u.tryReserve(hospitalId)) {
                    reservedIds.add(u.getUnitId());
                    reserved.add(u);
                    totalReserved++;
                    it.remove();
                }
            }
            return reserved;
        } finally {
            rwMutex.writeLock().unlock();
        }
    }

    public int getTotalReserved() {
        rwMutex.readLock().lock();
        try {
            return totalReserved;
        } finally {
            rwMutex.readLock().unlock();
        }
    }

    public int getTotalAvailable() {
        rwMutex.readLock().lock();
        try {
            int total = 0;
            for (BloodGroup g : BloodGroup.values()) {
                for (BloodComponent c : BloodComponent.values()) {
                    for (BloodUnit u : stock.get(g).get(c)) {
                        if (u.getUnitState() == UnitState.AVAILABLE) {
                            total++;
                        }
                    }
                }
            }
            return total;
        } finally {
            rwMutex.readLock().unlock();
        }
    }
}