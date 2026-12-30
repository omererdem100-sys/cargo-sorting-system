package com.kargo.storage;

import com.kargo.model.City;
import com.kargo.model.Parcel;
import com.kargo.model.WorkflowJob.Stage;
import com.kargo.shipping.*;
import com.kargo.service.*;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.List;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import static com.kargo.model.City.*;
import static com.kargo.shipping.ServiceType.*;
import static org.junit.jupiter.api.Assertions.*;

class ShippingIntegrationTest {
    @TempDir Path dir;
    JsonArchiveStore db;
    JsonCargoStore s;

    @BeforeEach void open() {
        db=new JsonArchiveStore(dir.resolve("depo"));
        s=new JsonCargoStore(db);
    }
    @AfterEach void close() { db.close(); }
    private static Capacity cap(int n,String kg,String vol){
        return new Capacity(n,new BigDecimal(kg),new BigDecimal(vol));
    }
    private void add(String b,double kg,ServiceType type) {
        assertTrue(s.submit(b,"Ankara",kg,20,15,30,type).accepted());
        process();
    }
    private void process() {
        var e=new SimulationEngine(s,10);e.start();
        for(int n=0;n<60;n++)e.tick(250);
    }
    private static void eq(String expected,BigDecimal actual){
        assertEquals(0,new BigDecimal(expected).compareTo(actual));
    }
    private static ShippingParcel priced(double w,ServiceType type){
        return ShippingParcel.of(new Parcel(1,"P",ANKARA,w,20,15,30),type);
    }

    @Test void standardAndVolume() {
        assertInstanceOf(StandardParcel.class,priced(5.5,STANDARD));
        eq("105.00",priced(5.5,STANDARD).calculatePrice());
        eq("0.009",priced(5.5,STANDARD).volumeM3());
    }
    @Test void servicePricesAndRounding() {
        eq("225",priced(10,EXPRESS).calculatePrice());
        eq("145",priced(2,FRAGILE).calculatePrice());
        eq("75.02",priced(0.001,EXPRESS).calculatePrice());
    }
    @Test void heavySurchargeOnce() {
        eq("350",priced(30,STANDARD).calculatePrice());
        eq("450.10",priced(30.01,STANDARD).calculatePrice());
        assertInstanceOf(HeavyParcel.class,priced(32,EXPRESS));
        eq("655",priced(32,EXPRESS).calculatePrice());
        eq("545",priced(32,FRAGILE).calculatePrice());
    }
    @Test void acceptsEnglishAndTurkishCsvTypes() {
        assertEquals(EXPRESS,ServiceType.parse(" Ekspres "));
        assertEquals(FRAGILE,ServiceType.parse("fragile"));
        assertThrows(IllegalArgumentException.class,()->ServiceType.parse("yanlış"));
    }
    @Test void invalidPriceRejected() {
        assertFalse(s.submit("X","Bursa",1e100,10,20,5,STANDARD).accepted());
        assertFalse(s.submit("Y","Bursa",10,10,20,5,null).accepted());
        assertEquals(0,s.activeJobs().size());
        assertEquals(2,db.load().rejections().size());
    }
    @Test void rejectedAndPendingDoNotIncreaseAcceptedFees() {
        add("OK",10,EXPRESS);
        assertFalse(s.submit("OK","Bursa",9,1,1,1).accepted());
        assertTrue(s.submit("PENDING","Bursa",9,1,1,1).accepted());
        eq("225",CargoStore.total(s.ledger(null),false));
    }
    @Test void retryKeepsPriceAndCancelledBarcodeCanBeReused() {
        s.submit("R","Ankara",10,1,1,1,EXPRESS);
        long id=s.activeJobs().get(0).id();
        s.review(id,"Etiket");s.retry(id);
        eq("225",s.quote(id).price());
        s.review(id,"Hasar");s.cancel(id);
        add("R",1,STANDARD);
        var entries=s.ledger(null);
        assertEquals(1,entries.size());
        eq("60",entries.get(0).charge().price());
    }
    @Test void exactCapacityAndDecimalSum() {
        long id=s.addVehicle("06",ANKARA,cap(2,"0.3","0.018"));
        add("A",0.1,FRAGILE);add("B",0.2,STANDARD);
        s.loadNext(id);s.loadNext(id);
        eq("0",s.vehicles().get(0).remainingKg());
        eq("0",s.vehicles().get(0).remainingM3());
    }
    @Test void countCheckBeforeRemovingFromFifo() {
        long id=s.addVehicle("06",ANKARA,cap(1,"50","1"));
        add("A",1,STANDARD);add("B",1,STANDARD);
        s.loadNext(id);
        assertThrows(LoadException.class,()->s.loadNext(id));
        assertEquals("Çıkış kapısında",s.track("B").status());
    }
    @Test void volumeCheckBeforeRemovingFromFifo() {
        long id=s.addVehicle("06",ANKARA,cap(2,"50","0.008999"));
        add("A",1,STANDARD);
        assertTrue(assertThrows(LoadException.class,()->s.loadNext(id)).getMessage().contains("Hacim"));
        assertTrue(s.manifest(id).isEmpty());
        assertNull(db.load().parcels().get(0).deliveredAt());
    }
    @Test void overweightDoesNotSkipSmallerNextParcel() {
        long id=GroupDemo.seed(s);process();
        assertEquals("A-101",s.loadNext(id));
        assertTrue(assertThrows(LoadException.class,()->s.loadNext(id)).getMessage().contains("Ağırlık"));
        assertEquals(List.of("A-101"),s.manifest(id));
        var pick=s.autoLoad(ANKARA);
        assertEquals("A-102",pick.barcode());
        assertEquals("06 KRG 02",pick.plate());
        assertEquals("A-103",s.loadNext(id));
    }
    @Test void noSuitableVehicleLeavesQueueIntact() {
        s.addVehicle("06",ANKARA,cap(3,"3","2"));
        s.addVehicle("16",BURSA,cap(3,"30","2"));
        add("A",10,EXPRESS);
        assertThrows(LoadException.class,()->s.autoLoad(ANKARA));
        assertEquals("Çıkış kapısında",s.track("A").status());
        assertEquals(0,db.load().rejections().size());
    }
    @Test void bestFitUsesRemainingKgThenVolumeThenPlate() {
        s.addVehicle("B",ANKARA,cap(3,"10","1"));
        s.addVehicle("A",ANKARA,cap(3,"10","1"));
        s.addVehicle("AA",ANKARA,cap(3,"5","0.008"));
        s.addVehicle("C",ANKARA,cap(3,"10","2"));
        s.addVehicle("0",ANKARA,cap(3,"11","0.5"));
        add("A",5,STANDARD);
        assertEquals("A",s.autoLoad(ANKARA).plate());
    }
    @Test void customStrategyMayDecline() {
        s=new JsonCargoStore(db,(choices,parcel)->Optional.empty());
        s.addVehicle("06",ANKARA,2);
        add("A",2,STANDARD);
        assertThrows(LoadException.class,()->s.autoLoad(ANKARA));
        assertEquals("Çıkış kapısında",s.track("A").status());
    }
    @Test void vehicleCapacityValidation() {
        assertThrows(IllegalArgumentException.class,()->cap(0,"1","1"));
        assertThrows(IllegalArgumentException.class,()->cap(501,"1","1"));
        assertThrows(IllegalArgumentException.class,()->cap(1,"0","1"));
        assertThrows(IllegalArgumentException.class,()->cap(1,"1","-1"));
    }
    @Test void closedTripsAreNotReused() {
        long id=s.addVehicle("06",ANKARA,cap(3,"25","1"));
        assertThrows(IllegalStateException.class,()->s.dispatch(id));
        add("A",1,STANDARD);add("B",2,STANDARD);
        s.loadNext(id);s.dispatch(id);
        assertThrows(IllegalStateException.class,()->s.dispatch(id));
        assertThrows(IllegalStateException.class,()->s.loadNext(id));
        assertThrows(LoadException.class,()->s.autoLoad(ANKARA));
        long second=s.addVehicle("06",ANKARA,cap(3,"25","1"));
        assertNotEquals(id,second);
        s.autoLoad(ANKARA);
        assertEquals(List.of("A"),s.manifest(id));
        assertEquals(List.of("B"),s.manifest(second));
        eq("60",CargoStore.total(s.ledger(null),true));
    }
    // Replaces the SQL trigger test: the save fails after the gate queue was changed in the draft.
    @Test void rollbackIfSaveFailsAfterGateUpdate() throws Exception {
        long id=s.addVehicle("06",ANKARA,cap(2,"50","1"));
        add("R",10,STANDARD);
        Path file=dir.resolve("depo").resolve("data.json");
        String before=Files.readString(file);
        Path blocker=Files.createDirectory(dir.resolve("depo").resolve("data.json.tmp"));   // cannot be written
        assertThrows(StorageException.class,()->s.loadNext(id));
        assertEquals("Çıkış kapısında",s.track("R").status());
        assertTrue(s.manifest(id).isEmpty());
        assertNull(db.load().parcels().get(0).deliveredAt());
        assertEquals(before,Files.readString(file));
        Files.delete(blocker);
        db.close();open();
        assertEquals("Çıkış kapısında",s.track("R").status());
        assertEquals("R",s.loadNext(id));
    }
    // Replaces the old-schema test: records without a price or without vehicle limits stay that way.
    @Test void recordsWithoutPriceOrLimitsAreNotInvented() throws Exception {
        new SortingService(new QueueManager(),db).registerParcel("OLD","Ankara",3,10,10,10);
        s.addVehicle("06",ANKARA,3);
        db.close();
        Path file=dir.resolve("depo").resolve("data.json");
        String json=Files.readString(file);
        String withoutLimits=json.replaceAll(",\\s*\"maxKg\": [0-9.]+,\\s*\"maxM3\": [0-9.]+","");
        assertNotEquals(json,withoutLimits);
        Files.writeString(file,withoutLimits);
        open();
        assertNull(s.ledger(null).get(0).charge().price());
        assertNull(s.vehicles().get(0).limits());
        long id=s.vehicles().get(0).id();
        assertThrows(LoadException.class,()->s.loadNext(id));
        s.setLegacyLimits(id,BigDecimal.TEN,BigDecimal.ONE);
        assertEquals("OLD",s.loadNext(id));
        s.dispatch(id);
        eq("0",CargoStore.total(s.ledger(null),true));
    }
    @Test void gateWaitAndAutomaticReleasePreserveQuote() {
        for(int i=0;i<11;i++)s.submit("K"+i,"Ankara",1,10,10,10,EXPRESS);
        for(int n=0;n<3;n++) process();
        assertEquals(Stage.WAIT_GATE,s.activeJobs().get(0).stage());
        eq("900",CargoStore.total(s.ledger(null),false));
        s.addVehicle("A",ANKARA,4);
        assertEquals("K0",s.autoLoad(ANKARA).barcode());
        process();
        assertTrue(s.activeJobs().isEmpty());
        eq("990",CargoStore.total(s.ledger(null),false));
    }
    @Test void demoSurvivesRestartAndLedgerMatches() {
        long id=GroupDemo.seed(s);process();
        s.loadNext(id);
        var pick=s.autoLoad(ANKARA);
        s.dispatch(pick.trip());
        db.close();open();
        assertEquals("Sevk edildi",s.track("A-102").status());
        assertTrue(s.track("A-102").detail().contains("Ekspres"));
        assertTrue(s.track("B-201").detail().contains("Ağır"));
        var ledger=s.ledger(null);
        eq("1010",CargoStore.total(ledger,false));
        eq("225",CargoStore.total(ledger,true));
        assertEquals(1,s.ledger(pick.trip()).size());
        eq("8",s.vehicles().stream().filter(v->v.id()==id).findFirst().orElseThrow().remainingKg());
    }
}
