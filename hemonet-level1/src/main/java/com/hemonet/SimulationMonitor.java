package com.hemonet;

import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

public class SimulationMonitor {
    private final Lock mutex = new ReentrantLock(true);
    private long nextUnitId = 1;
    private long nextRequestSeq = 1;
    private int servedRequests = 0;

    long nextUnitId() {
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

    int getServedRequests() {
        mutex.lock();
        try {
            return servedRequests;
        } finally {
            mutex.unlock();
        }
    }
}
