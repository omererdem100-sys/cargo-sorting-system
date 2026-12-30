package com.kargo.storage;

import com.kargo.model.City;
import com.kargo.model.Parcel;
import com.kargo.model.WorkflowJob;
import com.kargo.shipping.ServiceType;
import com.kargo.storage.ArchiveStore.Event;
import com.kargo.storage.OperationStore.CargoRecord;
import com.kargo.storage.OperationStore.RejectionRecord;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;

/**
 * All application data in memory. Stored objects are never modified in place: a change replaces the
 * object in its list. Therefore copy() only has to copy the collections.
 */
final class MemoryData {
    record Account(String username, byte[] salt, byte[] hash, int iterations, boolean active, long createdAt) {}
    record Job(WorkflowJob job, int parcelId) {}              // parcelId 0: not sorted yet
    record Price(ServiceType service, long kurus) {}
    record ShiftData(long id, String username, String role, long openedAt, Long closedAt) {}
    record VehicleData(long id, String plate, City city, int capacity, long createdAt, Long dispatchedAt,
                       BigDecimal maxKg, BigDecimal maxM3) {}  // null limits: defined later by the user
    record Load(long vehicleId, int parcelId, long loadedAt, String operator, long shiftId) {}

    Account administrator;                                    // null until the first setup
    final List<CargoRecord> parcels;                          // ordered by parcel id
    final List<RejectionRecord> rejections;
    final List<Event> events;                                 // oldest first
    final Map<String, Account> operators;
    final List<Job> jobs;                                     // job id = list position + 1
    final Map<Long, Price> prices;                            // key: job id
    final List<ShiftData> shifts;                             // shift id = list position + 1
    final List<VehicleData> vehicles;                         // vehicle id = list position + 1
    final List<Load> loads;                                   // loading order

    // Lookup tables, kept up to date by the add methods below
    private final Map<String, Integer> parcelByBarcode;       // barcode -> position in parcels
    private final Map<Integer, Integer> parcelById;           // parcel id -> position in parcels
    private final Map<City, Queue<Integer>> gates;            // FIFO: positions of parcels waiting at a gate
    private final Map<Integer, Long> jobByParcel;             // parcel id -> job id
    private final Map<Integer, Load> loadByParcel;            // parcel id -> load

    MemoryData() {
        parcels = new ArrayList<>();
        rejections = new ArrayList<>();
        events = new ArrayList<>();
        operators = new HashMap<>();
        jobs = new ArrayList<>();
        prices = new HashMap<>();
        shifts = new ArrayList<>();
        vehicles = new ArrayList<>();
        loads = new ArrayList<>();
        parcelByBarcode = new HashMap<>();
        parcelById = new HashMap<>();
        gates = new HashMap<>();
        for (City city : City.values()) gates.put(city, new ArrayDeque<>());
        jobByParcel = new HashMap<>();
        loadByParcel = new HashMap<>();
    }

    private MemoryData(MemoryData other) {
        administrator = other.administrator;
        parcels = new ArrayList<>(other.parcels);
        rejections = new ArrayList<>(other.rejections);
        events = new ArrayList<>(other.events);
        operators = new HashMap<>(other.operators);
        jobs = new ArrayList<>(other.jobs);
        prices = new HashMap<>(other.prices);
        shifts = new ArrayList<>(other.shifts);
        vehicles = new ArrayList<>(other.vehicles);
        loads = new ArrayList<>(other.loads);
        parcelByBarcode = new HashMap<>(other.parcelByBarcode);
        parcelById = new HashMap<>(other.parcelById);
        gates = new HashMap<>();
        for (City city : City.values()) gates.put(city, new ArrayDeque<>(other.gates.get(city)));
        jobByParcel = new HashMap<>(other.jobByParcel);
        loadByParcel = new HashMap<>(other.loadByParcel);
    }

    MemoryData copy() { return new MemoryData(this); }

    // ---- parcels and gate queues ----

    int nextParcelId() {
        return parcels.isEmpty() ? 1 : Math.addExact(parcels.get(parcels.size() - 1).parcel().getId(), 1);
    }

    void addParcel(CargoRecord record) {
        Parcel parcel = record.parcel();
        if (parcelByBarcode.containsKey(parcel.getBarcode()))
            throw new StorageException("Barkod zaten kayıtlı: " + parcel.getBarcode());
        if (parcel.getId() < nextParcelId())
            throw new StorageException("Kargo kimliği artan sırada olmalı: " + parcel.getId());
        int position = parcels.size();
        parcels.add(record);
        parcelByBarcode.put(parcel.getBarcode(), position);
        parcelById.put(parcel.getId(), position);
        if (record.deliveredAt() == null) gates.get(parcel.getCity()).add(position);
    }

    CargoRecord parcel(String barcode) {
        Integer position = parcelByBarcode.get(barcode);
        return position == null ? null : parcels.get(position);
    }

    CargoRecord parcelWithId(int id) {
        Integer position = parcelById.get(id);
        return position == null ? null : parcels.get(position);
    }

    /** First parcel waiting at the gate, or null. */
    CargoRecord head(City city) {
        Queue<Integer> queue = gates.get(city);
        Integer position = queue.peek();   // oldest waiting parcel
        return position == null ? null : parcels.get(position);
    }

    int gateCount(City city) { return gates.get(city).size(); }

    /** Takes a waiting parcel out of its gate queue. */
    void deliver(int parcelId, long time) {
        Integer position = parcelById.get(parcelId);
        if (position == null || parcels.get(position).deliveredAt() != null)
            throw new StorageException("Kargo teslim kaydı bulunamadı veya zaten teslim edilmiş.");
        CargoRecord old = parcels.get(position);
        long delivered = Math.max(old.acceptedAt().toEpochMilli(), time);
        parcels.set(position, new CargoRecord(old.parcel(), old.acceptedAt(), Instant.ofEpochMilli(delivered)));
        gates.get(old.parcel().getCity()).remove(position);
    }

    // ---- jobs ----

    Job job(long id) {
        if (id < 1 || id > jobs.size()) return null;
        return jobs.get((int) id - 1);
    }

    void addJob(Job job) {
        jobs.add(job);
        if (job.parcelId() > 0) jobByParcel.put(job.parcelId(), job.job().id());
    }

    void replaceJob(Job job) {
        jobs.set((int) job.job().id() - 1, job);
        if (job.parcelId() > 0) jobByParcel.put(job.parcelId(), job.job().id());
    }

    Job jobOfParcel(int parcelId) {
        Long id = jobByParcel.get(parcelId);
        return id == null ? null : job(id);
    }

    // ---- loads ----

    void addLoad(Load load) {
        loads.add(load);
        loadByParcel.put(load.parcelId(), load);
    }

    Load loadOfParcel(int parcelId) { return loadByParcel.get(parcelId); }

    VehicleData vehicle(long id) {
        if (id < 1 || id > vehicles.size()) return null;
        return vehicles.get((int) id - 1);
    }
}
