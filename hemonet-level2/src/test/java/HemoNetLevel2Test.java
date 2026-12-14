import org.junit.jupiter.api.Test;

import com.hemonet.BloodComponent;
import com.hemonet.BloodGroup;
import com.hemonet.BloodUnit;
import com.hemonet.CentralInventory;
import com.hemonet.HemoNetLevel2Main;
import com.hemonet.SimulationMonitor;
import com.hemonet.UnitState;

import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class HemoNetLevel2Test {

    @Test
    void bloodUnitExpiresAfterConfiguredLifetime() throws InterruptedException {
        SimulationMonitor monitor = new SimulationMonitor();
        BloodUnit unit = new BloodUnit(
                1L, BloodGroup.O_NEG, BloodComponent.PLATELETS, 5, 40L, monitor);
        unit.start();
        unit.join(1000L);

        assertFalse(unit.isAlive(), "BloodUnit thread should finish once expired");
        assertEquals(UnitState.EXPIRED, unit.getUnitState());
        assertEquals(1, monitor.getExpiredUnits());
    }

    @Test
    void shortShelfLifeComponentExpiresBeforeLongShelfLifeComponent() throws InterruptedException {
        SimulationMonitor monitor = new SimulationMonitor();
        long millisPerDay = 10L;

        // Platelets: 5 days -> 50 ms; Hematies: 42 days -> 420 ms
        BloodUnit platelets = new BloodUnit(
                1L, BloodGroup.A_POS, BloodComponent.PLATELETS,
                5, BloodComponent.PLATELETS.toScaledLifetimeMillis(millisPerDay), monitor);
        BloodUnit hematies = new BloodUnit(
                2L, BloodGroup.A_POS, BloodComponent.HEMATIES,
                42, BloodComponent.HEMATIES.toScaledLifetimeMillis(millisPerDay), monitor);

        platelets.start();
        hematies.start();

        // Wait past platelets lifetime (50 ms) but well before hematies (420 ms)
        Thread.sleep(80L);
        assertEquals(UnitState.EXPIRED, platelets.getUnitState());
        assertNotEquals(UnitState.EXPIRED, hematies.getUnitState());

        // Wait past hematies lifetime as well
        hematies.join(1000L);
        platelets.join(1000L);

        assertEquals(UnitState.EXPIRED, hematies.getUnitState());
        assertEquals(2, monitor.getExpiredUnits());
    }


    @Test
    void centralInventorySkipsAlreadyExpiredUnits() throws InterruptedException {
        SimulationMonitor monitor = new SimulationMonitor();
        BloodUnit expiredUnit = new BloodUnit(
                1L, BloodGroup.O_NEG, BloodComponent.PLATELETS, 2, 20L, monitor);
        expiredUnit.start();
        expiredUnit.join(1000L);
        assertEquals(UnitState.EXPIRED, expiredUnit.getUnitState());

        CentralInventory inventory = new CentralInventory();
        inventory.addUnits(List.of(expiredUnit));

        List<BloodUnit> reserved = inventory.reserveUnits(
                BloodGroup.O_NEG, BloodComponent.PLATELETS, 1, "HOSPITAL-1");
        assertTrue(reserved.isEmpty(), "Expired units must not be reserved");
        assertEquals(0, inventory.getTotalAvailable());
    }

    @Test
    void consumedUnitDoesNotIncrementExpiredCounter() throws InterruptedException {
        SimulationMonitor monitor = new SimulationMonitor();
        BloodUnit unit = new BloodUnit(
                1L, BloodGroup.AB_POS, BloodComponent.PLASMA, 30, 80L, monitor);
        unit.start();

        unit.markReserved("HOSPITAL-1");
        unit.markInHospital();
        unit.markConsumed();
        unit.join(1000L);

        assertEquals(UnitState.CONSUMED, unit.getUnitState());
        assertEquals(0, monitor.getExpiredUnits(), "Consumed unit should not expire");
    }

    @Test
    void simulationWithExpirationCompletesWithoutDeadlock() {
        assertTimeoutPreemptively(Duration.ofSeconds(5), () ->
                HemoNetLevel2Main.runSimulation(
                        List.of("HOSPITAL-1", "HOSPITAL-2"),
                        3,
                        3,
                        10,
                        2L
                )
        );
    }
}