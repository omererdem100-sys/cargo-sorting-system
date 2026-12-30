package com.kargo.storage;

import com.kargo.model.City;
import com.kargo.model.Parcel;
import com.kargo.model.RejectedParcel;
import com.kargo.model.WorkflowJob;
import com.kargo.model.WorkflowJob.Stage;
import com.kargo.shipping.*;
import com.kargo.storage.ArchiveStore.Event;
import com.kargo.storage.MemoryData.Account;
import com.kargo.storage.MemoryData.Job;
import com.kargo.storage.MemoryData.Load;
import com.kargo.storage.MemoryData.Price;
import com.kargo.storage.MemoryData.ShiftData;
import com.kargo.storage.MemoryData.VehicleData;
import com.kargo.storage.OperationStore.CargoRecord;
import com.kargo.storage.OperationStore.RejectionRecord;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

/**
 * Workflow rules on top of JsonArchiveStore. Every change is made on a draft copy of the data and saved
 * with one commit; an exception before the commit changes nothing. Called by one Swing session.
 */
public final class JsonCargoStore implements CargoStore {
    private final JsonArchiveStore base;
    private final VehicleSelector selector;
    private String actor = "sistem", role = "SYSTEM";
    private long shiftId;

    public JsonCargoStore(JsonArchiveStore base) { this(base, VehicleSelector.BEST_FIT); }

    public JsonCargoStore(JsonArchiveStore base, VehicleSelector selector) {
        this.base = base;
        this.selector = Objects.requireNonNull(selector);
    }

    @Override public ArchiveStore archive() { return base; }

    private static long now() { return System.currentTimeMillis(); }
    private static String user(String s) { return s == null ? "" : s.strip().toLowerCase(Locale.ROOT); }

    private void event(MemoryData draft, String kind, String barcode, String description) {
        String tag = " | " + actor + (shiftId > 0 ? " · Vardiya #" + shiftId : "");
        JsonArchiveStore.addEvent(draft, kind, barcode, description + tag);
    }

    private void reject(MemoryData draft, String barcode, String city, String reason) {
        draft.rejections.add(new RejectionRecord(new RejectedParcel(barcode, reason), city == null ? "" : city,
                Instant.ofEpochMilli(now())));
        event(draft, "Ret", barcode, reason);
    }

    // ---- entry queue ----

    private static boolean positive(double d) { return Double.isFinite(d) && d > 0; }

    private static boolean barcodeInUse(MemoryData d, String barcode) {
        if (d.parcel(barcode) != null) return true;
        for (Job job : d.jobs)
            if (!job.job().stage().finished() && job.job().barcode().equals(barcode)) return true;
        return false;
    }

    @Override public Submission submit(String barcode, String cityName, double w, double en, double y, double boy,
                                       ServiceType type) {
        String b = barcode == null ? "" : barcode.strip();
        MemoryData draft = base.draft();
        Optional<City> city = City.fromName(cityName);
        String reason = null;
        if (b.isBlank()) reason = "Barkod boş olamaz";
        else if (b.length() > 100) reason = "Barkod en fazla 100 karakter";
        else if (!positive(w) || !positive(en) || !positive(y) || !positive(boy)) reason = "Ağırlık ve boyutlar pozitif olmalı";
        else if (city.isEmpty()) reason = "Geçersiz şehir";
        else if (type == null) reason = "Geçersiz hizmet";
        else if (barcodeInUse(draft, b)) reason = "Barkod zaten kayıtlı veya işlemde";

        ShippingParcel quote = null;
        long kurus = 0;
        if (reason == null) {
            quote = ShippingParcel.of(new Parcel(1, b, city.orElseThrow(), w, en, y, boy), type);
            try {
                kurus = quote.calculatePrice().movePointRight(2).longValueExact();
            } catch (ArithmeticException e) {
                reason = "Ücret sınırı aşıldı.";
            }
        }
        if (reason != null) {
            reject(draft, b, cityName, reason);
            base.commit(draft);
            return new Submission(false, reason);
        }
        long id = draft.jobs.size() + 1;
        long time = now();
        draft.addJob(new Job(new WorkflowJob(id, b, city.get(), w, en, y, boy, Stage.WAITING, "", time, time,
                actor, shiftId), 0));
        draft.prices.put(id, new Price(type, kurus));
        event(draft, "Giriş kuyruğu", b,
                city.get().getDisplayName() + " · " + quote.label() + " · " + quote.calculatePrice() + " TL");
        base.commit(draft);
        return new Submission(true, b + " giriş kuyruğuna alındı.");
    }

    @Override public List<WorkflowJob> activeJobs() {
        List<WorkflowJob> out = new ArrayList<>();
        for (Job job : base.data().jobs)
            if (!job.job().stage().finished()) out.add(job.job());
        return out;
    }

    private static WorkflowJob job(MemoryData d, long id) {
        Job job = d.job(id);
        if (job == null) throw new IllegalArgumentException("Koli işi bulunamadı.");
        return job.job();
    }

    /** Moves a job to the next stage and returns the new job object. */
    private WorkflowJob change(MemoryData draft, WorkflowJob j, Stage next, String reason) {
        String text = reason == null ? "" : reason;
        WorkflowJob changed = new WorkflowJob(j.id(), j.barcode(), j.city(), j.weight(), j.width(), j.height(),
                j.length(), next, text, j.submittedAt(), now(), j.operator(), j.shiftId());
        draft.replaceJob(new Job(changed, draft.job(j.id()).parcelId()));
        event(draft, next.toString(), j.barcode(),
                j.city().getDisplayName() + (text.isBlank() ? "" : " · " + text));
        return changed;
    }

    @Override public void advance(long id, Stage expected, Stage next) {
        if (!((expected == Stage.WAITING && next == Stage.SCANNING) || (expected == Stage.SCANNING && next == Stage.MEASURING)
                || (expected == Stage.MEASURING && next == Stage.CONVEYOR)))
            throw new IllegalArgumentException("Geçersiz aşama geçişi.");
        MemoryData draft = base.draft();
        WorkflowJob j = job(draft, id);
        if (j.stage() != expected) throw new IllegalStateException("Koli aşaması değişti.");
        change(draft, j, next, "");
        base.commit(draft);
    }

    @Override public void review(long id, String reason) {
        if (reason == null || reason.isBlank()) throw new IllegalArgumentException("İnceleme nedeni gerekli.");
        MemoryData draft = base.draft();
        WorkflowJob j = job(draft, id);
        if (j.stage().finished() || j.stage() == Stage.REVIEW) throw new IllegalStateException("Koli incelemeye alınamaz.");
        change(draft, j, Stage.REVIEW, reason.strip());
        base.commit(draft);
    }

    @Override public void retry(long id) {
        MemoryData draft = base.draft();
        WorkflowJob j = job(draft, id);
        if (j.stage() != Stage.REVIEW) throw new IllegalStateException("Koli incelemede değil.");
        change(draft, j, Stage.WAITING, "");
        base.commit(draft);
    }

    @Override public void cancel(long id) {
        MemoryData draft = base.draft();
        WorkflowJob j = job(draft, id);
        if (j.stage() != Stage.REVIEW) throw new IllegalStateException("Önce manuel incelemeye alın.");
        change(draft, j, Stage.CANCELLED, j.reason());
        reject(draft, j.barcode(), j.city().getDisplayName(), "Manuel ret: " + j.reason());
        base.commit(draft);
    }

    @Override public Stage complete(long id, int capacity) {
        MemoryData draft = base.draft();
        WorkflowJob j = job(draft, id);
        if (j.stage() != Stage.CONVEYOR && j.stage() != Stage.WAIT_GATE)
            throw new IllegalStateException("Koli konveyörde değil.");
        if (draft.parcel(j.barcode()) != null) {
            change(draft, j, Stage.REVIEW, "Barkod zaten ayrıştırılmış");
            base.commit(draft);
            return Stage.REVIEW;
        }
        // A parcel that has been waiting longer for the same gate goes first.
        boolean olderWaiting = false;
        for (Job other : draft.jobs) {
            WorkflowJob o = other.job();
            if (o.stage() == Stage.WAIT_GATE && o.city() == j.city() && o.id() < j.id()) olderWaiting = true;
        }
        if (draft.gateCount(j.city()) >= capacity || olderWaiting) {
            if (j.stage() != Stage.WAIT_GATE) {
                change(draft, j, Stage.WAIT_GATE, "Hedef kapı dolu");
                base.commit(draft);
            }
            return Stage.WAIT_GATE;
        }
        int parcelId = draft.nextParcelId();
        Parcel parcel = new Parcel(parcelId, j.barcode(), j.city(), j.weight(), j.width(), j.height(), j.length());
        draft.addParcel(new CargoRecord(parcel, Instant.ofEpochMilli(now()), null));
        WorkflowJob sorted = change(draft, j, Stage.SORTED, "");
        draft.replaceJob(new Job(sorted, parcelId));
        event(draft, "Kabul", j.barcode(), j.city().getDisplayName() + " / " + j.city().getGateId());
        base.commit(draft);
        return Stage.SORTED;
    }

    // ---- vehicles ----

    /** Builds the public Vehicle view: loaded count, total kg and total m3. */
    private static Vehicle view(MemoryData d, VehicleData v) {
        int loaded = 0;
        BigDecimal kg = BigDecimal.ZERO, m3 = BigDecimal.ZERO;
        for (Load load : d.loads) {
            if (load.vehicleId() != v.id()) continue;
            Parcel p = d.parcelWithId(load.parcelId()).parcel();
            loaded++;
            kg = kg.add(BigDecimal.valueOf(p.getWeightKg()));
            m3 = m3.add(ShippingParcel.volumeOf(p));
        }
        Capacity limits = v.maxKg() == null ? null : new Capacity(v.capacity(), v.maxKg(), v.maxM3());
        return new Vehicle(v.id(), v.plate(), v.city(), v.capacity(), loaded, v.createdAt(), v.dispatchedAt(),
                limits, kg, m3);
    }

    private static Vehicle vehicle(MemoryData d, long id) {
        VehicleData v = d.vehicle(id);
        if (v == null) throw new IllegalArgumentException("Araç bulunamadı.");
        return view(d, v);
    }

    /** Newest trip first. */
    @Override public List<Vehicle> vehicles() {
        MemoryData d = base.data();
        List<Vehicle> out = new ArrayList<>();
        for (int i = d.vehicles.size() - 1; i >= 0; i--) out.add(view(d, d.vehicles.get(i)));
        return out;
    }

    @Override public long addVehicle(String plate, City city, Capacity limits) {
        String p = plate == null ? "" : plate.strip().toUpperCase(Locale.ROOT);
        if (p.isBlank() || p.length() > 20 || city == null || limits == null)
            throw new IllegalArgumentException("Plaka, şehir ve kapasite gerekli.");
        MemoryData draft = base.draft();
        for (VehicleData v : draft.vehicles)
            if (v.dispatchedAt() == null && v.plate().equals(p)) throw new IllegalArgumentException("Bu plaka aktif.");
        long trip = draft.vehicles.size() + 1;
        draft.vehicles.add(new VehicleData(trip, p, city, limits.count(), now(), null, limits.kg(), limits.m3()));
        event(draft, "Araç açıldı", "", p + " / " + city.getDisplayName() + " · " + limits.kg() + " kg / " + limits.m3() + " m³");
        base.commit(draft);
        return trip;
    }

    @Override public void setLegacyLimits(long trip, BigDecimal kg, BigDecimal m3) {
        MemoryData draft = base.draft();
        Vehicle v = vehicle(draft, trip);
        if (v.dispatchedAt() != null || v.limits() != null)
            throw new LoadException("Yalnızca sınırları kaydedilmemiş açık araçlar için kullanılabilir.");
        Capacity cap = new Capacity(v.capacity(), kg, m3);
        if (v.kg().compareTo(kg) > 0 || v.m3().compareTo(m3) > 0)
            throw new LoadException("Sınırlar mevcut araç yükünün altında kalamaz.");
        VehicleData old = draft.vehicle(trip);
        draft.vehicles.set((int) trip - 1, new VehicleData(trip, old.plate(), old.city(), old.capacity(),
                old.createdAt(), old.dispatchedAt(), cap.kg(), cap.m3()));
        event(draft, "Kapasite tanımlandı", "", v.plate() + " · " + kg + " kg / " + m3 + " m³");
        base.commit(draft);
    }

    private static Parcel head(MemoryData d, City city) {
        CargoRecord first = d.head(city);
        if (first == null) throw new LoadException("Hedef kapının kuyruğu boş.");
        return first.parcel();
    }

    @Override public String loadNext(long id) {
        MemoryData draft = base.draft();
        Vehicle v = vehicle(draft, id);
        if (v.dispatchedAt() != null) throw new LoadException("Araç sevk edildi.");
        String barcode = loadInto(draft, v, head(draft, v.city()));
        base.commit(draft);
        return barcode;
    }

    @Override public Assignment autoLoad(City city) {
        Objects.requireNonNull(city);
        MemoryData draft = base.draft();
        Parcel first = head(draft, city);
        List<Vehicle> choices = new ArrayList<>();
        for (int i = draft.vehicles.size() - 1; i >= 0; i--) {
            VehicleData v = draft.vehicles.get(i);
            if (v.dispatchedAt() == null && v.city() == city) choices.add(view(draft, v));
        }
        Vehicle best = selector.select(choices, first).filter(choices::contains)
                .orElseThrow(() -> new LoadException("Uygun araç yok. " + first.getBarcode() + " sırada kaldı."));
        Assignment result = new Assignment(best.id(), best.plate(), loadInto(draft, best, first));
        base.commit(draft);
        return result;
    }

    // The check, the gate queue, the load record and the event are saved by the same commit.
    private String loadInto(MemoryData draft, Vehicle v, Parcel first) {
        v.problem(first).ifPresent(reason -> { throw new LoadException(reason + " Koli sırada kaldı."); });
        long time = now();
        draft.deliver(first.getId(), time);
        draft.addLoad(new Load(v.id(), first.getId(), time, actor, shiftId));
        event(draft, "Araca yüklendi", first.getBarcode(), v.plate() + " / " + v.city().getDisplayName());
        return first.getBarcode();
    }

    @Override public void dispatch(long id) {
        MemoryData draft = base.draft();
        Vehicle v = vehicle(draft, id);
        if (v.dispatchedAt() != null || v.loaded() == 0) throw new IllegalStateException("Boş veya sevk edilmiş araç.");
        VehicleData old = draft.vehicle(id);
        draft.vehicles.set((int) id - 1, new VehicleData(id, old.plate(), old.city(), old.capacity(),
                old.createdAt(), now(), old.maxKg(), old.maxM3()));
        // One tracking record per parcel
        for (String barcode : manifest(draft, id))
            event(draft, "Sevk edildi", barcode, v.plate() + " / " + v.city().getDisplayName());
        event(draft, "Araç sevki", "", v.plate() + " · " + v.loaded() + " koli");
        base.commit(draft);
    }

    private static List<String> manifest(MemoryData d, long vehicleId) {
        List<String> out = new ArrayList<>();
        for (Load load : d.loads)
            if (load.vehicleId() == vehicleId) out.add(d.parcelWithId(load.parcelId()).parcel().getBarcode());
        return out;
    }

    @Override public List<String> manifest(long id) { return manifest(base.data(), id); }

    // ---- tracking ----

    private static String parcelStatus(String plate, boolean dispatched, boolean taken) {
        if (plate != null) return dispatched ? "Sevk edildi" : "Araca yüklendi";
        return taken ? "Kapıdan alındı (eski kayıt)" : "Çıkış kapısında";
    }

    /** Remembers the newest time at which a barcode was seen. */
    private static void seen(Map<String, Long> codes, String barcode, long time) {
        Long old = codes.get(barcode);
        if (old == null || time > old) codes.put(barcode, time);
    }

    /** One row per barcode. Repeated rejections do not change the status of the real shipment. */
    @Override public List<TrackingRow> trackingRows() {
        MemoryData d = base.data();
        Map<String, Long> lastSeen = new HashMap<>();
        Map<String, WorkflowJob> latestJob = new HashMap<>();
        for (Job job : d.jobs) {
            seen(lastSeen, job.job().barcode(), job.job().submittedAt());
            latestJob.put(job.job().barcode(), job.job());   // jobs are in id order
        }
        for (CargoRecord r : d.parcels) seen(lastSeen, r.parcel().getBarcode(), r.acceptedAt().toEpochMilli());
        for (RejectionRecord r : d.rejections) seen(lastSeen, r.rejected().barcode(), r.time().toEpochMilli());

        List<String> codes = new ArrayList<>();
        for (String code : lastSeen.keySet())
            if (!code.isBlank()) codes.add(code);
        codes.sort((a, b) -> {
            int newestFirst = Long.compare(lastSeen.get(b), lastSeen.get(a));
            return newestFirst != 0 ? newestFirst : a.compareTo(b);
        });

        List<TrackingRow> rows = new ArrayList<>();
        for (String code : codes) {
            CargoRecord parcel = d.parcel(code);
            WorkflowJob job = latestJob.get(code);
            String plate = null, status, city = "—";
            if (parcel != null) {
                Load load = d.loadOfParcel(parcel.parcel().getId());
                VehicleData vehicle = load == null ? null : d.vehicle(load.vehicleId());
                if (vehicle != null) plate = vehicle.plate();
                status = parcelStatus(plate, vehicle != null && vehicle.dispatchedAt() != null, parcel.deliveredAt() != null);
                city = parcel.parcel().getCity().getDisplayName();
            } else if (job != null) {
                status = job.stage().toString();
                city = job.city().getDisplayName();
            } else {
                status = "Ret / işlem kaydı";
            }
            rows.add(new TrackingRow(code, city, status, plate == null ? "—" : plate));
        }
        return rows;
    }

    @Override public Tracking track(String raw) {
        String b = raw == null ? "" : raw.strip();
        if (b.isEmpty()) throw new IllegalArgumentException("Barkod girin.");
        MemoryData d = base.data();
        String status = "Bulunamadı", city = "", detail = "";
        CargoRecord record = d.parcel(b);
        if (record != null) {
            Parcel p = record.parcel();
            Load load = d.loadOfParcel(p.getId());
            VehicleData vehicle = load == null ? null : d.vehicle(load.vehicleId());
            String plate = vehicle == null ? null : vehicle.plate();
            city = p.getCity().getDisplayName();
            status = parcelStatus(plate, vehicle != null && vehicle.dispatchedAt() != null, record.deliveredAt() != null);
            detail = p.getWeightKg() + " kg · " + p.getWidthCm() + " × " + p.getHeightCm() + " × " + p.getLengthCm() + " cm"
                    + (plate == null ? "" : " · " + plate);
            Job job = d.jobOfParcel(p.getId());
            if (job != null) detail += " · " + quote(job.job().id()).description();
        } else {
            WorkflowJob latest = null;
            for (Job job : d.jobs)
                if (job.job().barcode().equals(b)) latest = job.job();
            if (latest != null) {
                status = latest.stage().toString();
                city = latest.city().getDisplayName();
                detail = latest.weight() + " kg · " + latest.reason()
                        + (latest.stage() == Stage.CANCELLED ? "" : " · " + quote(latest.id()).description());
            }
        }
        List<Event> events = new ArrayList<>();
        for (Event e : d.events)
            if (e.barcode().equals(b)) events.add(e);
        events.sort(Comparator.comparing(Event::time));   // stable: equal times keep insertion order
        if (status.equals("Bulunamadı") && !events.isEmpty()) {
            status = "Ret / işlem kaydı";
            detail = events.get(events.size() - 1).description();
        }
        return new Tracking(b, status, city, detail, events);
    }

    // ---- operators ----

    @Override public boolean operatorLogin(String username, char[] password) {
        if (password == null || password.length == 0 || password.length > 256) return false;
        Account a = base.data().operators.get(user(username));
        return a != null && a.active() && PasswordHash.check(password, a.salt(), a.iterations(), a.hash());
    }

    @Override public void operatorAdd(String username, char[] password) {
        String u = user(username);
        if (!u.matches("[a-z0-9_.-]{3,40}") || password == null || password.length < 10 || password.length > 256)
            throw new IllegalArgumentException("Kullanıcı 3–40, parola 10–256 karakter olmalı.");
        MemoryData draft = base.draft();
        if (draft.operators.containsKey(u) || (draft.administrator != null && draft.administrator.username().equals(u)))
            throw new IllegalArgumentException("Kullanıcı adı mevcut.");
        draft.operators.put(u, JsonArchiveStore.account(u, password, now()));
        event(draft, "Operatör oluşturuldu", "", u);
        base.commit(draft);
    }

    @Override public List<Operator> operators() {
        List<String> names = new ArrayList<>(base.data().operators.keySet());
        Collections.sort(names);
        List<Operator> out = new ArrayList<>();
        for (String name : names) {
            Account a = base.data().operators.get(name);
            out.add(new Operator(a.username(), a.active(), a.createdAt()));
        }
        return out;
    }

    @Override public void operatorEnable(String username, boolean active) {
        MemoryData draft = base.draft();
        Account a = draft.operators.get(user(username));
        if (a == null) throw new IllegalArgumentException("Operatör bulunamadı.");
        draft.operators.put(a.username(), new Account(a.username(), a.salt(), a.hash(), a.iterations(), active, a.createdAt()));
        event(draft, "Operatör yetkisi", "", username + " · " + (active ? "Aktif" : "Pasif"));
        base.commit(draft);
    }

    // ---- shifts ----

    private static void closeShiftData(MemoryData draft, int index, long time) {
        ShiftData s = draft.shifts.get(index);
        draft.shifts.set(index, new ShiftData(s.id(), s.username(), s.role(), s.openedAt(), time));
    }

    @Override public long startShift(String username, String newRole) {
        actor = user(username);
        role = newRole;
        MemoryData draft = base.draft();
        for (int i = 0; i < draft.shifts.size(); i++) {
            if (draft.shifts.get(i).closedAt() != null) continue;
            closeShiftData(draft, i, now());
            event(draft, "Vardiya kurtarıldı", "", "Önceki açık vardiya #" + draft.shifts.get(i).id());
        }
        long id = draft.shifts.size() + 1;
        draft.shifts.add(new ShiftData(id, actor, role, now(), null));
        base.commit(draft);
        shiftId = id;

        draft = base.draft();
        event(draft, "Vardiya başladı", "", role);
        base.commit(draft);
        return shiftId;
    }

    @Override public void closeShift() {
        if (shiftId == 0) return;
        MemoryData draft = base.draft();
        int index = (int) shiftId - 1;
        if (draft.shifts.get(index).closedAt() == null) {
            closeShiftData(draft, index, now());
            event(draft, "Vardiya kapandı", "", "Vardiya #" + shiftId);
            base.commit(draft);
        }
        shiftId = 0;
    }

    /** Newest shift first. */
    @Override public List<Shift> shifts() {
        MemoryData d = base.data();
        List<Shift> out = new ArrayList<>();
        for (int i = d.shifts.size() - 1; i >= 0; i--) {
            ShiftData s = d.shifts.get(i);
            int submitted = 0;
            for (Job job : d.jobs)
                if (job.job().shiftId() == s.id()) submitted++;
            out.add(new Shift(s.id(), s.username(), s.role(), s.openedAt(), s.closedAt(), submitted));
        }
        return out;
    }

    @Override public List<Long> processingMillis() {
        List<Long> out = new ArrayList<>();
        for (Job job : base.data().jobs) {
            WorkflowJob j = job.job();
            if (j.stage() == Stage.SORTED && j.updatedAt() >= j.submittedAt()) out.add(j.updatedAt() - j.submittedAt());
        }
        return out;
    }

    // ---- fees ----

    private static Charge charge(MemoryData d, Job job) {
        Price price = job == null ? null : d.prices.get(job.job().id());
        if (price == null) return new Charge("Eski kayıt", null);
        String name = price.service().toString();
        if (job.job().weight() > Parcel.HEAVY_THRESHOLD_KG) name += " + Ağır";
        return new Charge(name, BigDecimal.valueOf(price.kurus(), 2));
    }

    @Override public Charge quote(long inboundId) {
        MemoryData d = base.data();
        Job job = d.job(inboundId);
        if (job == null) throw new IllegalArgumentException("Giriş bulunamadı.");
        return charge(d, job);
    }

    private static Row ledgerRow(MemoryData d, CargoRecord record) {
        Parcel p = record.parcel();
        Load load = d.loadOfParcel(p.getId());
        VehicleData vehicle = load == null ? null : d.vehicle(load.vehicleId());
        boolean sent = vehicle != null && vehicle.dispatchedAt() != null;
        String state = sent ? "Sevk edildi" : vehicle != null ? "Araçta" :
                record.deliveredAt() == null ? "Kapıda" : "Eski çıkış";
        return new Row(p, charge(d, d.jobOfParcel(p.getId())), state,
                vehicle == null ? "" : vehicle.plate(), vehicle == null ? 0 : vehicle.id(), sent);
    }

    /** Only parcels that reached a gate are part of the accepted amount. */
    @Override public List<Row> ledger(Long trip) {
        MemoryData d = base.data();
        List<Row> rows = new ArrayList<>();
        if (trip == null) {
            for (int i = d.parcels.size() - 1; i >= 0; i--) rows.add(ledgerRow(d, d.parcels.get(i)));
        } else {
            for (Load load : d.loads)
                if (load.vehicleId() == trip) rows.add(ledgerRow(d, d.parcelWithId(load.parcelId())));
        }
        return rows;
    }
}
