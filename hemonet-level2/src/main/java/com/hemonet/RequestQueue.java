package com.hemonet;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.PriorityQueue;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

public class RequestQueue {
    private static final int MAX_HIGH_PRIORITY_STREAK = 3;

    private final Lock mutex = new ReentrantLock(true);
    private final Condition requestWait = mutex.newCondition();
    private final PriorityQueue<HospitalRequest> pq = new PriorityQueue<>(
            Comparator.comparingInt((HospitalRequest r) -> r.getPriority().getWeight()).reversed()
                    .thenComparingLong(HospitalRequest::getSequence));
    private int highPriorityStreak = 0;
    private boolean open = true;

    public void put(HospitalRequest req) {
        mutex.lock();
        try {
            if (!open) {
                return;
            }
            pq.add(req);
            requestWait.signal();
        } finally {
            mutex.unlock();
        }
    }

    public HospitalRequest take() throws InterruptedException {
        mutex.lock();
        try {
            while (pq.isEmpty() && open) {
                requestWait.await();
            }
            if (pq.isEmpty() && !open) {
                return null;
            }

            HospitalRequest head = pq.peek();
            boolean hasLowerPriority = hasLowerPriorityWaiting();

            // Prevent starvation of ROUTINE/URGENT requests under continuous high-priority bursts
            if (head.getPriority() != PriorityLevel.ROUTINE
                    && hasLowerPriority
                    && highPriorityStreak >= MAX_HIGH_PRIORITY_STREAK) {
                HospitalRequest aged = pollLowestPriority();
                if (aged != null) {
                    highPriorityStreak = 0;
                    return aged;
                }
            }

            HospitalRequest chosen = pq.poll();
            if (chosen != null && chosen.getPriority() != PriorityLevel.ROUTINE) {
                highPriorityStreak++;
            } else {
                highPriorityStreak = 0;
            }
            return chosen;
        } finally {
            mutex.unlock();
        }
    }

    private boolean hasLowerPriorityWaiting() {
        for (HospitalRequest r : pq) {
            if (r.getPriority() == PriorityLevel.ROUTINE) {
                return true;
            }
        }
        return false;
    }

    private HospitalRequest pollLowestPriority() {
        ArrayDeque<HospitalRequest> temp = new ArrayDeque<>();
        HospitalRequest lowest = null;
        while (!pq.isEmpty()) {
            HospitalRequest r = pq.poll();
            if (lowest == null && r.getPriority() == PriorityLevel.ROUTINE) {
                lowest = r;
            } else {
                temp.add(r);
            }
        }
        pq.addAll(temp);
        return lowest;
    }

    public void closeAndWakeAll() {
        mutex.lock();
        try {
            open = false;
            requestWait.signalAll();
        } finally {
            mutex.unlock();
        }
    }
}