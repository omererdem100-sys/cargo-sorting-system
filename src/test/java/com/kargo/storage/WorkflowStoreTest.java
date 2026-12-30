package com.kargo.storage;

import com.kargo.model.City;
import com.kargo.model.WorkflowJob.Stage;
import com.kargo.service.QueueManager;
import com.kargo.service.SortingService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class WorkflowStoreTest {
    @TempDir Path folder;
    private static void toBelt(JsonCargoStore store,long id){
        store.advance(id,Stage.WAITING,Stage.SCANNING);
        store.advance(id,Stage.SCANNING,Stage.MEASURING);
        store.advance(id,Stage.MEASURING,Stage.CONVEYOR);
    }
    @Test void migrationCapacityFifoDispatchAndRestart(){
        Path file=folder.resolve("test");
        try(JsonArchiveStore base=new JsonArchiveStore(file)){
            SortingService old=new SortingService(new QueueManager(),base);
            assertTrue(old.registerParcel("OLD-1","Ankara",5,10,15,20).isPresent());
            base.createAdministrator("admin","TestAdmin-2026".toCharArray());
        }
        try(JsonArchiveStore base=new JsonArchiveStore(file)){
            JsonCargoStore store=new JsonCargoStore(base);
            assertTrue(base.authenticate("admin","TestAdmin-2026".toCharArray()));
            store.startShift("admin","Yönetici");
            assertTrue(store.submit("NEW-1","Ankara",5,10,15,20).accepted());
            assertFalse(store.submit("NEW-1","Ankara",5,10,15,20).accepted());
            assertFalse(store.submit("OLD-1","Ankara",5,10,15,20).accepted());
            long id=store.activeJobs().get(0).id();
            toBelt(store,id);
            assertEquals(Stage.WAIT_GATE,store.complete(id,1));
            store.addVehicle("06 TEST 1",City.ANKARA,2);
            long vehicle=store.vehicles().get(0).id();
            assertEquals("OLD-1",store.loadNext(vehicle));
            assertEquals(Stage.SORTED,store.complete(id,1));
            assertEquals("NEW-1",store.loadNext(vehicle));
            assertThrows(IllegalStateException.class,()->store.loadNext(vehicle));
            store.dispatch(vehicle);
            assertEquals(List.of("OLD-1","NEW-1"),store.manifest(vehicle));
            assertEquals("Sevk edildi",store.track("NEW-1").status());
            store.operatorAdd("testuser","Operator-123".toCharArray());
            assertTrue(store.operatorLogin("testuser","Operator-123".toCharArray()));
            store.closeShift();
        }
        try(JsonArchiveStore base=new JsonArchiveStore(file)){
            JsonCargoStore store=new JsonCargoStore(base);
            assertEquals("Sevk edildi",store.track("OLD-1").status());
            assertEquals("Sevk edildi",store.track("NEW-1").status());
            assertEquals(2,base.load().parcels().size());
            assertEquals(2,base.load().rejections().size());
            assertTrue(store.activeJobs().isEmpty());
            assertEquals(2,store.vehicles().get(0).loaded());
            assertTrue(store.operatorLogin("TESTUSER","Operator-123".toCharArray()));
            assertNotNull(store.shifts().get(0).end());
        }
    }
    @Test void reviewRetryAndCancellation(){
        try(JsonArchiveStore base=new JsonArchiveStore(folder.resolve("review"))){
            JsonCargoStore store=new JsonCargoStore(base);
            assertTrue(store.submit("TEST-1","Bursa",2,3,4,5).accepted());
            long id=store.activeJobs().get(0).id();
            store.review(id,"Hasarlı etiket");
            assertEquals(Stage.REVIEW,store.activeJobs().get(0).stage());
            store.retry(id);
            assertEquals(Stage.WAITING,store.activeJobs().get(0).stage());
            store.review(id,"Hasarlı koli");
            store.cancel(id);
            assertTrue(store.activeJobs().isEmpty());
            assertEquals(1,base.load().rejections().size());
            assertEquals("Reddedildi",store.track("TEST-1").status());
        }
    }
}
