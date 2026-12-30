package com.kargo.storage;

import com.google.gson.JsonParser;
import com.kargo.model.City;
import com.kargo.model.RejectedParcel;
import com.kargo.service.QueueManager;
import com.kargo.service.SortingService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Base64;
import static org.junit.jupiter.api.Assertions.*;

class JsonStoreTest {
    @TempDir Path folder;

    @Test void recordsAndFifoSurviveRestart() {
        Path file=folder.resolve("test");
        try(JsonArchiveStore db=new JsonArchiveStore(file)) {
            QueueManager q=new QueueManager();
            SortingService s=new SortingService(q,db);
            assertTrue(s.registerParcel("A-100","Ankara",5,10,15,20).isPresent());
            assertTrue(s.registerParcel("A-101","Ankara",6,10,15,20).isPresent());
            assertTrue(s.registerParcel("I-100","İstanbul",32,10,15,20).isPresent());
            assertTrue(s.registerParcel("I-100","İstanbul",32,10,15,20).isEmpty());
            assertEquals("A-100",s.deliverNext(City.ANKARA).getBarcode());
            assertEquals(5,db.events().size());
            assertThrows(IllegalStateException.class,s::reset);
        }
        try(JsonArchiveStore db=new JsonArchiveStore(file)) {
            QueueManager q=new QueueManager();
            SortingService s=new SortingService(q,db);
            assertEquals(3,s.getAcceptedCount());
            assertEquals(1,s.getRejectedCount());
            assertEquals(1,s.getDeliveredCount());
            assertEquals(2,q.totalInQueue());
            assertEquals("A-101",q.peekNext(City.ANKARA).orElseThrow().getBarcode());
            assertEquals("A-101",s.deliverNext(City.ANKARA).getBarcode());
            assertEquals(4,s.registerParcel("B-100","Bursa",5,10,10,10).orElseThrow().getId());
        }
    }

    @Test void dataFolderLockPreventsTwoActiveSessions() {
        Path file=folder.resolve("locked");
        try(JsonArchiveStore db=new JsonArchiveStore(file)) {
            assertThrows(StorageException.class,()->new JsonArchiveStore(file));
        }
        try(JsonArchiveStore reopened=new JsonArchiveStore(file)) { assertNotNull(reopened); }
    }

    @Test void administratorPersistsAndPasswordCanChange() throws Exception {
        Path file=folder.resolve("admin");
        try(JsonArchiveStore db=new JsonArchiveStore(file)) {
            assertFalse(db.hasAdministrator());
            db.createAdministrator("admin","LocalTest-2026".toCharArray());
            assertTrue(db.hasAdministrator());
            assertTrue(db.authenticate("ADMIN","LocalTest-2026".toCharArray()));
            assertFalse(db.authenticate("admin","wrong-password".toCharArray()));
            assertFalse(db.authenticate("other","LocalTest-2026".toCharArray()));
            assertThrows(IllegalStateException.class,()->db.createAdministrator("second","not-default-123".toCharArray()));
            assertTrue(db.changePassword("admin","LocalTest-2026".toCharArray(),"NewLocal-2027".toCharArray()));
            assertFalse(db.authenticate("admin","LocalTest-2026".toCharArray()));
        }
        try(JsonArchiveStore db=new JsonArchiveStore(file)) {
            assertTrue(db.authenticate("admin","NewLocal-2027".toCharArray()));
            assertEquals(2,db.events().size());
        }
        String json=Files.readString(file.resolve("data.json"));
        assertFalse(json.contains("LocalTest-2026"));
        assertFalse(json.contains("NewLocal-2027"));
        var account=JsonParser.parseString(json).getAsJsonObject().getAsJsonObject("administrator");
        assertEquals(16,Base64.getDecoder().decode(account.get("salt").getAsString()).length);
        assertEquals(32,Base64.getDecoder().decode(account.get("passwordHash").getAsString()).length);
        assertTrue(account.get("iterations").getAsInt()>=100_000);
    }

    @Test void damagedFileIsNotOpenedAsEmptyArchive() throws Exception {
        Path folderPath=folder.resolve("damaged");
        try(JsonArchiveStore db=new JsonArchiveStore(folderPath)) {
            new SortingService(new QueueManager(),db).registerParcel("A-1","Ankara",5,10,15,20);
        }
        Path file=folderPath.resolve("data.json");
        String json=Files.readString(file);
        for(String broken:new String[]{"",json.substring(0,json.length()/2),"{}"}) {
            Files.writeString(file,broken);
            assertThrows(StorageException.class,()->new JsonArchiveStore(folderPath));
        }
    }

    @Test void leftoverTemporaryFileIsIgnoredAndSpecialCharactersSurvive() throws Exception {
        Path folderPath=folder.resolve("special");
        String barcode="Ş;\"İ\",\\ 1\nx";
        try(JsonArchiveStore db=new JsonArchiveStore(folderPath)) {
            db.recordRejected(new RejectedParcel(barcode,"neden"),"İzmir",Instant.ofEpochMilli(5));
        }
        Files.writeString(folderPath.resolve("data.json.tmp"),"{ half written");
        try(JsonArchiveStore db=new JsonArchiveStore(folderPath)) {
            var record=db.load().rejections().get(0);
            assertEquals(barcode,record.rejected().barcode());
            assertEquals("İzmir",record.destination());
            assertEquals(Instant.ofEpochMilli(5),record.time());
        }
    }
}
