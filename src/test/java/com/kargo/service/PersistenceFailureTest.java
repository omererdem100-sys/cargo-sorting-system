package com.kargo.service;

import com.kargo.model.City;
import com.kargo.model.Parcel;
import com.kargo.model.RejectedParcel;
import com.kargo.storage.OperationStore;
import com.kargo.storage.StorageException;
import org.junit.jupiter.api.Test;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class PersistenceFailureTest {
    private static final class TestStore implements OperationStore {
        final List<CargoRecord> records=new ArrayList<>();
        final List<RejectionRecord> refused=new ArrayList<>();
        boolean fail;
        void check(){if(fail)throw new StorageException("test failure");}
        @Override public Snapshot load(){return new Snapshot(List.copyOf(records),List.copyOf(refused));}
        @Override public void recordAccepted(Parcel p, Instant t){check();records.add(new CargoRecord(p,t,null));}
        @Override public void recordRejected(RejectedParcel p,String d,Instant t){check();refused.add(new RejectionRecord(p,d,t));}
        @Override public void recordDelivered(Parcel p,Instant t){
            check();
            for(int i=0;i<records.size();i++)if(records.get(i).parcel().getId()==p.getId())
                records.set(i,new CargoRecord(p,records.get(i).acceptedAt(),t));
        }
    }

    @Test void failureDoesNotChangeInMemoryQueues() {
        TestStore store=new TestStore();
        QueueManager q=new QueueManager();SortingService s=new SortingService(q,store);
        store.fail=true;
        assertThrows(StorageException.class,()->s.registerParcel("A","Ankara",5,1,1,1));
        assertEquals(0,q.totalInQueue());assertEquals(0,s.getAcceptedCount());
        assertThrows(StorageException.class,()->s.registerParcel("","Ankara",5,1,1,1));
        assertEquals(0,s.getRejectedCount());
        store.fail=false;
        assertEquals(1,s.registerParcel("A","Ankara",5,1,1,1).orElseThrow().getId());
        store.fail=true;
        assertThrows(StorageException.class,()->s.deliverNext(City.ANKARA));
        assertEquals(1,q.totalInQueue());assertEquals(0,s.getDeliveredCount());
        store.fail=false;
        assertEquals("A",s.deliverNext(City.ANKARA).getBarcode());
        assertEquals(1,s.getDeliveredCount());
        assertEquals(0,q.totalInQueue());
    }

    @Test void restoresFifoAndCountsFromSnapshot() {
        TestStore store=new TestStore();
        QueueManager q1=new QueueManager();
        SortingService s1=new SortingService(q1,store);
        s1.registerParcel("A-1","Ankara",5,1,1,1);
        s1.registerParcel("A-2","Ankara",6,1,1,1);
        s1.registerParcel("A-3","Ankara",7,1,1,1);
        s1.registerParcel("A-3","Ankara",7,1,1,1);
        s1.deliverNext(City.ANKARA);
        QueueManager q2=new QueueManager();
        SortingService s2=new SortingService(q2,store);
        assertEquals(3,s2.getAcceptedCount());
        assertEquals(1,s2.getRejectedCount());
        assertEquals(1,s2.getDeliveredCount());
        assertEquals(2,q2.size(City.ANKARA));
        assertEquals("A-2",s2.deliverNext(City.ANKARA).getBarcode());
        assertEquals("A-3",q2.peekNext(City.ANKARA).orElseThrow().getBarcode());
        assertEquals(4,s2.registerParcel("B-1","Bursa",5,1,1,1).orElseThrow().getId());
    }
}
