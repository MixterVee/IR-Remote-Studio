package com.mixtervee.irstudio;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.concurrent.atomic.AtomicLong;

public class UsbTapQueueTest {
    @Test public void boundedFifoAndNoDuplicateReplay(){
        AtomicLong now=new AtomicLong(0);
        UsbTapQueue<Integer> q=new UsbTapQueue<>(2,1500,now::get);
        assertTrue(q.offer(1));assertTrue(q.offer(2));assertFalse(q.offer(3));
        assertEquals(Integer.valueOf(1),q.pollFresh(0));assertEquals(Integer.valueOf(2),q.pollFresh(0));
        assertNull(q.pollFresh(0));
    }
    @Test public void staleAndCanceledTapsAreDiscarded(){
        AtomicLong now=new AtomicLong(0);
        UsbTapQueue<Integer> q=new UsbTapQueue<>(2,1500,now::get);
        q.offer(1);now.set(1501);q.offer(2);
        assertEquals(Integer.valueOf(2),q.pollFresh(0));
        q.offer(3);q.clear();assertNull(q.pollFresh(0));
    }
}
