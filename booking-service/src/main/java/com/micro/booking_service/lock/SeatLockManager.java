package com.micro.booking_service.lock;

import org.springframework.stereotype.Component;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

@Component
public class SeatLockManager {

    private final ConcurrentHashMap<UUID, ReentrantLock> locks = new ConcurrentHashMap<>() ;

    public ReentrantLock getLock(UUID seatId){
        //First checks if any lock for the seat id already exists or not ,
        //If exists then return the Lock and if not
        //Create a new Lock and return the Lock .
        return locks.computeIfAbsent(seatId, id -> new ReentrantLock()) ;
    }

}
