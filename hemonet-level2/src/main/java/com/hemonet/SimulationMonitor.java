package com.hemonet;

import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

public class SimulationMonitor {
    private final Lock mutex = new ReentrantLock(true);
    private long nextUnitId = 1;
    private long nextRequestSeq = 1;
    private int servedRequests = 0;
    private int expiredUnits = 0;
    private int issuedRequests = 0;
    private int unmetRequests = 0;

    public long nextUnitId() {
        mutex.lock();
        try {
            return nextUnitId++;
        } finally {
            mutex.unlock();
        }
    }

    long nextRequestSeq() {
        mutex.lock();
        try {
            return nextRequestSeq++;
        } finally {
            mutex.unlock();
        }
    }

    void incrementServed() {
        mutex.lock();
        try {
            servedRequests++;
        } finally {
            mutex.unlock();
        }
    }

    public int getServedRequests() {
        mutex.lock();
        try {
            return servedRequests;
        } finally {
            mutex.unlock();
        }
    }

    void incrementIssued() {
        mutex.lock();
        try {
            issuedRequests++;
        } finally {
            mutex.unlock();
        }
    }

    void incrementUnmet() {
        mutex.lock();
        try {
            unmetRequests++;
        } finally {
            mutex.unlock();
        }
    }

    public int getIssuedRequests() {
        mutex.lock();
        try {
            return issuedRequests;
        } finally {
            mutex.unlock();
        }
    }

    public int getUnmetRequests() {
        mutex.lock();
        try {
            return unmetRequests;
        } finally {
            mutex.unlock();
        }
    }

    void incrementExpired() {
        mutex.lock();
        try {
            expiredUnits++;
        } finally {
            mutex.unlock();
        }
    }

    public int getExpiredUnits() {
        mutex.lock();
        try {
            return expiredUnits;
        } finally {
            mutex.unlock();
        }
    }
}