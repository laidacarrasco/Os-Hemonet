
import org.junit.jupiter.api.Test;

import com.hemonet.BloodComponent;
import com.hemonet.BloodGroup;
import com.hemonet.BloodUnit;
import com.hemonet.CentralInventory;
import com.hemonet.HemoNetAllocateMain;
import com.hemonet.HospitalFridge;
import com.hemonet.HospitalRequest;
import com.hemonet.PriorityLevel;
import com.hemonet.RequestQueue;
import com.hemonet.UnitState;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;

import static org.junit.jupiter.api.Assertions.*;

class HemoNetLevel1Test {

    @Test
    void bloodUnitValidAndInvalidTransitions() {
        BloodUnit unit = new BloodUnit(1L, BloodGroup.O_NEG, BloodComponent.HEMATIES, 10);
        assertEquals(UnitState.AVAILABLE, unit.getState());

        assertThrows(IllegalStateException.class, unit::markInHospital);
        assertThrows(IllegalStateException.class, unit::markConsumed);

        unit.markReserved("HOSPITAL-1");
        assertEquals(UnitState.RESERVED, unit.getState());
        assertEquals("HOSPITAL-1", unit.getReservedForHospitalId());
        assertThrows(IllegalStateException.class, () -> unit.markReserved("HOSPITAL-2"));

        unit.markInHospital();
        assertEquals(UnitState.IN_HOSPITAL, unit.getState());

        unit.markConsumed();
        assertEquals(UnitState.CONSUMED, unit.getState());
    }

    @Test
    void requestQueueRespectsPriorityThenSequence() throws InterruptedException {
        RequestQueue queue = new RequestQueue();
        queue.put(new HospitalRequest(1, "H1", BloodGroup.O_POS, BloodComponent.PLASMA, 1, PriorityLevel.ROUTINE));
        queue.put(new HospitalRequest(2, "H2", BloodGroup.O_POS, BloodComponent.PLASMA, 1, PriorityLevel.CRITICAL));
        queue.put(new HospitalRequest(3, "H1", BloodGroup.O_POS, BloodComponent.PLASMA, 1, PriorityLevel.URGENT));
        queue.put(new HospitalRequest(4, "H2", BloodGroup.O_POS, BloodComponent.PLASMA, 1, PriorityLevel.URGENT));

        assertEquals(2, queue.take().getSequence());
        assertEquals(3, queue.take().getSequence());
        assertEquals(4, queue.take().getSequence());
        assertEquals(1, queue.take().getSequence());
    }

    @Test
    void requestQueueReturnsNullWhenClosedAndEmpty() throws InterruptedException {
        RequestQueue queue = new RequestQueue();
        queue.closeAndWakeAll();
        assertNull(queue.take());
    }

    @Test
    void concurrentReservationsNeverDuplicateOrOversell() throws InterruptedException {
        CentralInventory inventory = new CentralInventory();
        List<BloodUnit> initial = new ArrayList<>();
        for (long i = 1; i <= 5; i++) {
            initial.add(new BloodUnit(i, BloodGroup.O_NEG, BloodComponent.HEMATIES, 10));
        }
        inventory.addUnits(initial);

        int threadsCount = 10;
        CountDownLatch startGate = new CountDownLatch(1);
        List<Thread> threads = new ArrayList<>();
        List<BloodUnit> allReserved = Collections.synchronizedList(new ArrayList<>());

        for (int i = 0; i < threadsCount; i++) {
            final String hId = "HOSPITAL-" + i;
            threads.add(new Thread(() -> {
                try {
                    startGate.await();
                    allReserved.addAll(inventory.reserveUnits(
                            BloodGroup.O_NEG, BloodComponent.HEMATIES, 1, hId));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }));
        }

        for (Thread t : threads) {
            t.start();
        }
        startGate.countDown();
        for (Thread t : threads) {
            t.join();
        }

        assertEquals(5, allReserved.size());
        assertEquals(5, inventory.getTotalReserved());
        assertEquals(0, inventory.getTotalAvailable());

        Set<Long> uniqueIds = new HashSet<>();
        for (BloodUnit u : allReserved) {
            assertTrue(uniqueIds.add(u.getId()), "ID duplicado: " + u.getId());
            assertEquals(UnitState.RESERVED, u.getState());
        }
    }

    @Test
    void hospitalFridgeAcquireAndConsumePreservesInvariants() throws InterruptedException {
        HospitalFridge fridge = new HospitalFridge("HOSPITAL-1");
        BloodUnit u1 = new BloodUnit(10L, BloodGroup.A_POS, BloodComponent.PLAQUETAS, 10);
        BloodUnit u2 = new BloodUnit(11L, BloodGroup.A_POS, BloodComponent.PLAQUETAS, 10);
        u1.markReserved("HOSPITAL-1");
        u2.markReserved("HOSPITAL-1");

        fridge.acquireReservedUnits(List.of(u1, u2));
        assertEquals(2, fridge.getAcquiredCount());
        assertEquals(2, fridge.getCurrentStock());
        assertEquals(UnitState.IN_HOSPITAL, u1.getState());

        assertTrue(fridge.consumeNextAvailable(50));
        assertEquals(1, fridge.getConsumedCount());
        assertEquals(1, fridge.getCurrentStock());
        assertEquals(UnitState.CONSUMED, u1.getState());
        assertEquals(fridge.getAcquiredCount(), fridge.getConsumedCount() + fridge.getCurrentStock());
    }

    @Test
    void fullSimulationCompletesWithoutDeadlock() {
        assertTimeoutPreemptively(Duration.ofSeconds(5), () ->
                HemoNetAllocateMain.runSimulation(
                        List.of("HOSPITAL-1", "HOSPITAL-2", "HOSPITAL-3"),
                        6,
                        6,
                        10
                )
        );
    }
}