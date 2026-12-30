package com.kargo.service;

import com.kargo.model.City;
import com.kargo.shipping.*;
import com.kargo.storage.*;
import java.math.BigDecimal;
import java.nio.file.*;

public final class GroupDemo {
    private GroupDemo() {}

    /** Yalnızca yeni geçici veri klasörü için. Operasyon kayıtlarını değiştirmez. */
    public static long seed(CargoStore s) {
        if (!s.activeJobs().isEmpty() || !s.vehicles().isEmpty() || !s.archive().load().parcels().isEmpty())
            throw new IllegalArgumentException("Demo boş oturum gerektirir.");
        s.addVehicle("16 KRG 01",City.BURSA,new Capacity(4,BigDecimal.valueOf(80),new BigDecimal("0.5")));
        s.addVehicle("06 KRG 02",City.ANKARA,new Capacity(8,BigDecimal.valueOf(100),BigDecimal.ONE));
        long first=s.addVehicle("06 KRG 01",City.ANKARA,new Capacity(5,BigDecimal.valueOf(20),new BigDecimal("0.1")));
        s.submit("A-101","Ankara",12,40,25,30,ServiceType.STANDARD);
        s.submit("A-102","Ankara",10,30,20,20,ServiceType.EXPRESS);
        s.submit("A-103","Ankara",2,20,20,25,ServiceType.FRAGILE);
        s.submit("B-201","Bursa",32,50,40,40,ServiceType.STANDARD);
        return first;
    }

    /** Temporary data folder for demo and check modes. Deleted when the program exits. */
    public static Path scratch() {
        try {
            Path dir=Files.createTempDirectory("Grup11-demo-");
            dir.toFile().deleteOnExit();    // registered first, so it is deleted last
            for(String file:new String[]{"data.json","data.json.tmp","store.lock"})
                dir.resolve(file).toFile().deleteOnExit();
            return dir;
        } catch(java.io.IOException ex){throw new IllegalStateException("Geçici veri klasörü açılamadı.",ex);}
    }

    public static void check() {
        Path path=scratch();
        try(var db=new JsonArchiveStore(path)){
            var store=new JsonCargoStore(db);
            long first=seed(store);
            SimulationEngine engine=new SimulationEngine(store,10);
            engine.start();
            for(int i=0;i<100;i++) engine.tick(200);
            if(!store.loadNext(first).equals("A-101")) throw new IllegalStateException("FIFO");
            try{store.loadNext(first);throw new IllegalStateException("kg");}
            catch(LoadException expected){ /* ilk araçta yalnızca 8 kg boş yer var */ }
            var pick=store.autoLoad(City.ANKARA);
            if(!pick.barcode().equals("A-102")||!pick.plate().equals("06 KRG 02"))
                throw new IllegalStateException("Otomatik seçim");
            store.dispatch(pick.trip());
        }
        try(var db=new JsonArchiveStore(path)){
            var rows=new JsonCargoStore(db).ledger(null);
            if(rows.size()!=4 || CargoStore.total(rows,false).compareTo(BigDecimal.valueOf(1010))!=0 ||
                    CargoStore.total(rows,true).compareTo(BigDecimal.valueOf(225))!=0)
                throw new IllegalStateException("JSON kontrolü");
            System.out.println("OK | JSON | FIFO | 06 KRG 02 | 1010.00 TL | 225.00 TL");
        }
    }
}
