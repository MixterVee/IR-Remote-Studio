package com.mixtervee.irstudio;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/** Bounded FIFO for explicit USB taps. No automatic replay of stale commands. */
final class UsbTapQueue<T> {
    private static final class Tap<T> {
        final T value; final long at;
        Tap(T value,long at){this.value=value;this.at=at;}
    }
    private final ArrayBlockingQueue<Tap<T>> queue;
    private final long lifetime;
    private final LongSupplier now;
    UsbTapQueue(int capacity,long lifetime,LongSupplier now){
        queue=new ArrayBlockingQueue<>(capacity);this.lifetime=lifetime;this.now=now;
    }
    synchronized boolean offer(T value){
        // Remove expired taps before applying the size bound.
        Tap<T> head;
        while((head=queue.peek())!=null&&now.getAsLong()-head.at>lifetime)queue.remove(head);
        return queue.offer(new Tap<>(value,now.getAsLong()));
    }
    T pollFresh(long waitMs){
        final long end=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(waitMs);
        try{
            while(true){
                long remaining=Math.max(0,end-System.nanoTime());
                Tap<T> tap=queue.poll(remaining,TimeUnit.NANOSECONDS);
                if(tap==null)return null;
                if(now.getAsLong()-tap.at<=lifetime)return tap.value;
            }
        }catch(InterruptedException e){Thread.currentThread().interrupt();return null;}
    }
    synchronized void clear(){queue.clear();}
}
