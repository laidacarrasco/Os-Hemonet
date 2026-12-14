import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import com.hemonet.BloodComponent;
import com.hemonet.BloodGroup;
import com.hemonet.BloodUnit;
import com.hemonet.CentralInventory;
import com.hemonet.HemoNetLevel2Main;
import com.hemonet.SimulationMonitor;
import com.hemonet.UnitState;

class ConcurrencyTest {

    /** Problem 1 (shared resource): 8 threads fight for 200 units; each unit must be reserved exactly once. */
    @Test
    void noUnitIsReservedTwice() throws Exception {
        SimulationMonitor mon = new SimulationMonitor();
        CentralInventory inventory = new CentralInventory();
        int units = 200;
        List<BloodUnit> list = new ArrayList<>();
        for (int i = 0; i < units; i++) {
            // unit threads are NOT started here: we only test the reservation logic
            list.add(new BloodUnit(mon.nextUnitId(), BloodGroup.O_NEG, BloodComponent.HEMATIES, 10, 60_000L, mon));
        }
        inventory.addUnits(list);

        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch go = new CountDownLatch(1);
        Set<Long> reservedIds = ConcurrentHashMap.newKeySet();
        AtomicInteger duplicates = new AtomicInteger();
        for (int t = 0; t < threads; t++) {
            String hospital = "H" + t;
            pool.submit(() -> {
                go.await();
                while (true) {
                    List<BloodUnit> got = inventory.reserveUnits(BloodGroup.O_NEG, BloodComponent.HEMATIES, 1, hospital);
                    if (got.isEmpty()) {
                        return null;
                    }
                    for (BloodUnit u : got) {
                        if (!reservedIds.add(u.getUnitId())) {
                            duplicates.incrementAndGet();
                        }
                    }
                }
            });
        }
        go.countDown();
        pool.shutdown();
        assertTrue(pool.awaitTermination(30, TimeUnit.SECONDS));

        assertEquals(0, duplicates.get(), "a unit was reserved twice");
        assertEquals(units, reservedIds.size(), "every unit must be reserved exactly once");
        assertEquals(units, inventory.getTotalReserved());
        assertEquals(0, inventory.getTotalAvailable());
    }

    /** Problem 2 (expiry vs reserve): unit state changes must be atomic; losing the race must not throw. */
    @Test
    void expiryAndReservationNeverCorruptTheState() throws Exception {
        SimulationMonitor mon = new SimulationMonitor();
        for (int round = 0; round < 2000; round++) {
            BloodUnit u = new BloodUnit(mon.nextUnitId(), BloodGroup.A_POS, BloodComponent.PLATELETS, 5, 60_000L, mon);
            CountDownLatch go = new CountDownLatch(1);
            AtomicInteger reserved = new AtomicInteger();
            Thread expirer = new Thread(() -> { await(go); u.forceExpire(); });
            Thread reserver = new Thread(() -> {
                await(go);
                if (u.tryReserve("H1") && u.tryMarkInHospital()) {
                    u.tryConsume();
                    reserved.incrementAndGet();
                }
            });
            expirer.start();
            reserver.start();
            go.countDown();
            expirer.join();
            reserver.join();
            UnitState s = u.getUnitState();
            assertTrue(s == UnitState.EXPIRED || s == UnitState.CONSUMED, "unexpected final state " + s);
        }
    }

    /** Whole system under stress (short lifetimes): no thread may die, and no request may be lost. */
    @Test
    void noThreadDiesAndNoRequestIsLost() throws Exception {
        List<Throwable> errors = new CopyOnWriteArrayList<>();
        Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> errors.add(e));
        try {
            for (int round = 0; round < 1; round++) {
                SimulationMonitor m = HemoNetLevel2Main.runSimulation(
                        List.of("H1", "H2", "H3", "H4"), 40, 300, 10, 2L);
                assertEquals(m.getIssuedRequests(), m.getServedRequests() + m.getUnmetRequests(),
                        "issued requests must be either served or counted as unmet");
            }
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(previous);
        }
        assertTrue(errors.isEmpty(), "a thread died with: " + errors);
    }

    private static void await(CountDownLatch l) {
        try {
            l.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}