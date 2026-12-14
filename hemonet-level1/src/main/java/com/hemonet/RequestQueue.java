package com.hemonet;

import java.util.Comparator;
import java.util.PriorityQueue;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

public class RequestQueue {
    private final Lock mutex = new ReentrantLock(true);
    private final Condition notEmpty = mutex.newCondition();
    private final PriorityQueue<HospitalRequest> pq = new PriorityQueue<>(
            Comparator.comparingInt((HospitalRequest r) -> r.getPriority().getWeight()).reversed()
                    .thenComparingLong(HospitalRequest::getSequence));
    private boolean open = true;
    

    public void put(HospitalRequest req) {
        mutex.lock();
        try {
            if(!open) return;
            pq.add(req);
            notEmpty.signal();
        } finally {
            mutex.unlock();
        }
    }

    public HospitalRequest take() throws InterruptedException {
        mutex.lock();
        try {
            while (pq.isEmpty() && open) {
                notEmpty.await();
            }
            return pq.poll();
        } finally {
            mutex.unlock();
        }
    }

    public void closeAndWakeAll() {
        mutex.lock();
        try {
            open = false;
            notEmpty.signalAll();
        } finally {
            mutex.unlock();
        }
    }
}
