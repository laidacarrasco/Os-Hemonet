package com.hemonet;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class HemoNetAllocateMain {

    public static void main(String[] args) throws Exception {
        runSimulation(List.of("HOSPITAL-1", "HOSPITAL-2"), 6, 6, 10);
    }

    /**
     * Ejecuta una simulación completa de Nivel 1 con los parámetros indicados.
     */
    public static void runSimulation(List<String> hospitalIds, int batchesCount,
                                     int requestsPerHospital, int expirationDay) throws InterruptedException {
        CentralInventory inventory = new CentralInventory();
        RequestQueue queue = new RequestQueue();
        SimulationMonitor simMonitor = new SimulationMonitor();
        Map<String, HospitalFridge> fridges = createFridges(hospitalIds);

        Thread replenisher = createReplenisherThread(inventory, simMonitor, batchesCount, expirationDay);
        Thread allocator = createAllocatorThread(inventory, queue, fridges, simMonitor);
        List<Thread> hospitalThreads = createHospitalThreads(fridges, queue, simMonitor, requestsPerHospital);

        replenisher.start();
        allocator.start();
        startAll(hospitalThreads);

        replenisher.join();
        joinAll(hospitalThreads);

        queue.closeAndWakeAll();
        allocator.join();

        printSummary(inventory, fridges, simMonitor.getServedRequests());
    }

    /**
     * Crea una nevera por cada identificador de hospital.
     */
    private static Map<String, HospitalFridge> createFridges(List<String> hospitalIds) {
        java.util.LinkedHashMap<String, HospitalFridge> map = new java.util.LinkedHashMap<>();
        for (String hId : hospitalIds) {
            map.put(hId, new HospitalFridge(hId));
        }
        return map;
    }

    /**
     * Crea un lote de unidades de sangre cubriendo todos los grupos y componentes.
     */
    private static List<BloodUnit> createBloodUnitBatch(SimulationMonitor simMonitor, int expirationDay) {
        List<BloodUnit> batch = new ArrayList<>();
        for (BloodGroup g : BloodGroup.values()) {
            for (BloodComponent c : BloodComponent.values()) {
                batch.add(new BloodUnit(simMonitor.nextUnitId(), g, c, expirationDay));
            }
        }
        return batch;
    }

    /**
     * Crea una petición de hospital para el índice indicado.
     */
    private static HospitalRequest createRequestForStep(String hospitalId, int step, SimulationMonitor simMonitor) {
        BloodGroup g = BloodGroup.values()[step % BloodGroup.values().length];
        BloodComponent c = BloodComponent.values()[step % BloodComponent.values().length];
        PriorityLevel p = (step % 3 == 0) ? PriorityLevel.URGENT : PriorityLevel.ROUTINE;
        return new HospitalRequest(simMonitor.nextRequestSeq(), hospitalId, g, c, 1, p);
    }

    /**
     * Crea el hilo que repone lotes de unidades en el inventario central.
     */
    private static Thread createReplenisherThread(CentralInventory inventory, SimulationMonitor simMonitor,
                                                  int batchesCount, int expirationDay) {
        return new Thread(() -> {
            try {
                for (int step = 0; step < batchesCount; step++) {
                    List<BloodUnit> batch = createBloodUnitBatch(simMonitor, expirationDay);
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

    /**
     * Crea el hilo asignador: toma peticiones, reserva en inventario central y entrega a nevera.
     */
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
                    }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }, "Allocator");
    }

    /**
     * Crea los hilos de todos los hospitales que piden y consumen unidades de su nevera.
     */
    private static List<Thread> createHospitalThreads(Map<String, HospitalFridge> fridges, RequestQueue queue,
                                                      SimulationMonitor simMonitor, int requestsPerHospital) {
        List<Thread> threads = new ArrayList<>();
        for (HospitalFridge fridge : fridges.values()) {
            threads.add(createSingleHospitalThread(fridge, queue, simMonitor, requestsPerHospital));
        }
        return threads;
    }

    /**
     * Crea el hilo de un hospital concreto.
     */
    private static Thread createSingleHospitalThread(HospitalFridge fridge, RequestQueue queue,
                                                     SimulationMonitor simMonitor, int requestsCount) {
        return new Thread(() -> {
            try {
                String hId = fridge.getHospitalId();
                for (int i = 0; i < requestsCount; i++) {
                    HospitalRequest req = createRequestForStep(hId, i, simMonitor);
                    System.out.printf("[%s] REQUESTS %dx %s (%s) [%s]%n",
                            hId, req.getUnitsNeeded(), req.getGroup(), req.getComponent(), req.getPriority());
                    queue.put(req);
                    fridge.consumeNextAvailable(40);
                    Thread.sleep(15);
                }
                while (fridge.consumeNextAvailable(30)) {
                    // consume unidades restantes en nevera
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

    private static void printSummary(CentralInventory inventory, Map<String, HospitalFridge> fridges, int served) {
        System.out.println("\n=== RESUMEN FINAL NIVEL 1 ===");
        System.out.println("Requests served: " + served);
        System.out.println("Units reserved in central: " + inventory.getTotalReserved());
        System.out.println("Central available stock remaining: " + inventory.getTotalAvailable());
        for (HospitalFridge f : fridges.values()) {
            System.out.printf("%s -> acquired: %d | consumed: %d | in fridge: %d%n",
                    f.getHospitalId(), f.getAcquiredCount(), f.getConsumedCount(), f.getCurrentStock());
        }
    }
}
