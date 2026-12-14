package com.hemonet;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class HemoNetLevel2Main {

    public static void main(String[] args) throws Exception {
        runSimulation(List.of("HOSPITAL-1", "HOSPITAL-2"), 4, 5, 10, 180L);
    }

    public static SimulationMonitor runSimulation(List<String> hospitalIds, int batchesCount,
                                     int requestsPerHospital, int expirationDay,
                                     long unitLifetimeMillis) throws InterruptedException {
        CentralInventory inventory = new CentralInventory();
        RequestQueue queue = new RequestQueue();
        SimulationMonitor simMonitor = new SimulationMonitor();
        Map<String, HospitalFridge> fridges = createFridges(hospitalIds);
        List<BloodUnit> allCreatedUnits = new ArrayList<>();

        Thread replenisher = createReplenisherThread(
                inventory, simMonitor, batchesCount, expirationDay, unitLifetimeMillis, allCreatedUnits);
        Thread allocator = createAllocatorThread(inventory, queue, fridges, simMonitor);
        List<Thread> hospitalThreads = createHospitalThreads(fridges, queue, simMonitor, requestsPerHospital);

        replenisher.start();
        allocator.start();
        startAll(hospitalThreads);

        replenisher.join();
        joinAll(hospitalThreads);

        queue.closeAndWakeAll();
        allocator.join();

        // Wait for remaining unit threads to either be consumed or expire naturally by their deadline
        for (BloodUnit u : allCreatedUnits) {
            u.join(5000L);
        }

        printSummary(inventory, fridges, simMonitor);
        return simMonitor;
    }

    private static Map<String, HospitalFridge> createFridges(List<String> hospitalIds) {
        Map<String, HospitalFridge> map = new LinkedHashMap<>();
        for (String hId : hospitalIds) {
            map.put(hId, new HospitalFridge(hId));
        }
        return map;
    }

    private static List<BloodUnit> createBloodUnitBatch(SimulationMonitor simMonitor, int currentSimDay,
                                                          long millisPerSimulatedDay) {
        List<BloodUnit> batch = new ArrayList<>();
        for (BloodGroup g : BloodGroup.values()) {
            for (BloodComponent c : BloodComponent.values()) {
                int unitExpirationDay = currentSimDay + c.getShelfLifeDays();
                long lifetimeMillis = c.toScaledLifetimeMillis(millisPerSimulatedDay);
                BloodUnit unit = new BloodUnit(
                        simMonitor.nextUnitId(), g, c, unitExpirationDay, lifetimeMillis, simMonitor);
                unit.start();
                batch.add(unit);
            }
        }
        return batch;
    }

    private static HospitalRequest createRequestForStep(String hospitalId, int step, SimulationMonitor simMonitor) {
        BloodGroup g = BloodGroup.values()[step % BloodGroup.values().length];
        BloodComponent c = BloodComponent.values()[step % BloodComponent.values().length];
        PriorityLevel p = (step % 3 == 0) ? PriorityLevel.URGENT : PriorityLevel.ROUTINE;
        return new HospitalRequest(simMonitor.nextRequestSeq(), hospitalId, g, c, 1, p);
    }

    private static Thread createReplenisherThread(CentralInventory inventory, SimulationMonitor simMonitor,
                                                  int batchesCount, int expirationDay,
                                                  long unitLifetimeMillis, List<BloodUnit> allCreatedUnits) {
        return new Thread(() -> {
            try {
                for (int step = 0; step < batchesCount; step++) {
                    List<BloodUnit> batch = createBloodUnitBatch(simMonitor, expirationDay, unitLifetimeMillis);
                    synchronized (allCreatedUnits) {
                        allCreatedUnits.addAll(batch);
                    }
                    inventory.addUnits(batch);
                    System.out.printf("[CENTRAL] Batch #%d (+%d) | Available: %d%n",
                            step + 1, batch.size(), inventory.getTotalAvailable());
                    Thread.sleep(25);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }, "Replenisher");
    }

    private static Thread createAllocatorThread(CentralInventory inventory, RequestQueue queue,
                                                Map<String, HospitalFridge> fridges, SimulationMonitor simMonitor) {
        return new Thread(() -> {
            try {
                while (true) {
                    HospitalRequest req = queue.take();
                    if (req == null) {
                        break;
                    }
                    List<BloodUnit> reserved = inventory.reserveUnits(
                            req.getGroup(), req.getComponent(), req.getUnitsNeeded(), req.getHospitalId()
                    );
                    if (!reserved.isEmpty()) {
                        System.out.printf("[CENTRAL] RESERVED %dx %s (%s) -> %s (%s)%n",
                                reserved.size(), req.getGroup(), req.getComponent(),
                                req.getHospitalId(), req.getPriority());
                        fridges.get(req.getHospitalId()).acquireReservedUnits(reserved);
                        simMonitor.incrementServed();
                    } else {
                        simMonitor.incrementUnmet();   // no stock: the request is counted, not lost silently
                        System.out.printf("[CENTRAL] UNMET %s (%s) for %s%n",
                                req.getGroup(), req.getComponent(), req.getHospitalId());
                    }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }, "Allocator");
    }

    private static List<Thread> createHospitalThreads(Map<String, HospitalFridge> fridges, RequestQueue queue,
                                                      SimulationMonitor simMonitor, int requestsPerHospital) {
        List<Thread> threads = new ArrayList<>();
        for (HospitalFridge fridge : fridges.values()) {
            threads.add(createSingleHospitalThread(fridge, queue, simMonitor, requestsPerHospital));
        }
        return threads;
    }

    private static Thread createSingleHospitalThread(HospitalFridge fridge, RequestQueue queue,
                                                     SimulationMonitor simMonitor, int requestsCount) {
        return new Thread(() -> {
            try {
                String hId = fridge.getHospitalId();
                for (int i = 0; i < requestsCount; i++) {
                    HospitalRequest req = createRequestForStep(hId, i, simMonitor);
                    simMonitor.incrementIssued();
                    System.out.printf("[%s] REQUESTS %dx %s (%s) [%s]%n",
                            hId, req.getUnitsNeeded(), req.getGroup(), req.getComponent(), req.getPriority());
                    queue.put(req);
                    fridge.consumeNextAvailable(40);
                    Thread.sleep(15);
                }
                while (fridge.consumeNextAvailable(30)) {
                    // Drain remaining non-expired units in fridge
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }, fridge.getHospitalId());
    }

    private static void startAll(List<Thread> threads) {
        for (Thread t : threads) {
            t.start();
        }
    }

    private static void joinAll(List<Thread> threads) throws InterruptedException {
        for (Thread t : threads) {
            t.join();
        }
    }

    private static void printSummary(CentralInventory inventory, Map<String, HospitalFridge> fridges,
                                     SimulationMonitor monitor) {
        System.out.println("\n=== LEVEL 2 FINAL SUMMARY ===");
        System.out.println("Requests issued: " + monitor.getIssuedRequests());
        System.out.println("Requests served: " + monitor.getServedRequests());
        System.out.println("Requests unmet:  " + monitor.getUnmetRequests());
        System.out.println("Units reserved in central: " + inventory.getTotalReserved());
        System.out.println("Central available stock remaining: " + inventory.getTotalAvailable());
        System.out.println("Expired units: " + monitor.getExpiredUnits());
        for (HospitalFridge f : fridges.values()) {
            System.out.printf("%s -> acquired: %d | consumed: %d | in fridge: %d | lost in transit: %d%n",
                    f.getHospitalId(), f.getAcquiredCount(), f.getConsumedCount(), f.getCurrentStock(),
                    f.getLostInTransit());
        }
    }
}