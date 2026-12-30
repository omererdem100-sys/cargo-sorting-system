package com.kargo.storage;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonIOException;
import com.kargo.model.City;
import com.kargo.model.Parcel;
import com.kargo.model.RejectedParcel;
import com.kargo.model.WorkflowJob;
import com.kargo.shipping.ServiceType;
import com.kargo.storage.MemoryData.Account;
import com.kargo.storage.MemoryData.Job;
import com.kargo.storage.MemoryData.Load;
import com.kargo.storage.MemoryData.Price;
import com.kargo.storage.MemoryData.ShiftData;
import com.kargo.storage.MemoryData.VehicleData;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Locale;

/**
 * Keeps the data in memory and saves it into one JSON file (data.json) with Gson. One folder can be
 * opened by one session only.
 *
 * Saving: everything is written into data.json.tmp, then that file replaces data.json with one atomic
 * Files.move. A failed or interrupted write never leaves half of an operation behind.
 */
public final class JsonArchiveStore implements ArchiveStore {
    private final Path folder;
    private FileChannel lockChannel;
    private FileLock lock;
    private MemoryData data;

    public JsonArchiveStore(Path directory) {
        folder = directory.toAbsolutePath().normalize();
        try {
            Files.createDirectories(folder);
            lockChannel = FileChannel.open(folder.resolve("store.lock"),
                    StandardOpenOption.CREATE, StandardOpenOption.WRITE);
            try { lock = lockChannel.tryLock(); }
            catch (OverlappingFileLockException e) { throw new StorageException("Bu veri klasörü başka bir oturumda açık.", e); }
            if (lock == null) throw new StorageException("Bu veri klasörü başka bir oturumda açık.");
            read();
        } catch (IOException | RuntimeException ex) {
            close();
            if (ex instanceof StorageException se) throw se;
            throw new StorageException("Veriler açılamadı: " + ex.getMessage(), ex);
        }
    }

    // ---- used by CsvCargoStore ----

    /** The saved data. Read only: changes are made on a draft() and saved with commit(). */
    MemoryData data() {
        if (lock == null) throw new StorageException("Veri deposu kapalı.");
        return data;
    }

    MemoryData draft() { return data().copy(); }

    /** Saves the draft. The draft replaces the data in memory only if saving succeeds. */
    void commit(MemoryData draft) {
        Path temporary = folder.resolve("data.json.tmp");
        try {
            write(temporary, toFile(draft));
            Files.move(temporary, folder.resolve("data.json"),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | JsonIOException ex) {
            throw new StorageException("Kayıt yazılamadı: " + ex.getMessage(), ex);
        }
        data = draft;
    }

    static void addEvent(MemoryData target, String kind, String barcode, String description) {
        target.events.add(new Event(Instant.ofEpochMilli(System.currentTimeMillis()), kind, barcode, description));
    }

    // ---- OperationStore ----

    @Override public synchronized Snapshot load() {
        return new Snapshot(List.copyOf(data().parcels), List.copyOf(data().rejections));
    }

    @Override public synchronized void recordAccepted(Parcel p, Instant time) {
        MemoryData draft = draft();
        draft.addParcel(new CargoRecord(p, millis(time), null));
        draft.events.add(new Event(millis(time), "Kabul", p.getBarcode(),
                p.getCity().getDisplayName() + " / " + p.getCity().getGateId()));
        commit(draft);
    }

    @Override public synchronized void recordRejected(RejectedParcel p, String destination, Instant time) {
        MemoryData draft = draft();
        draft.rejections.add(new RejectionRecord(p, destination == null ? "" : destination, millis(time)));
        draft.events.add(new Event(millis(time), "Ret", p.barcode(), p.reason()));
        commit(draft);
    }

    @Override public synchronized void recordDelivered(Parcel p, Instant time) {
        MemoryData draft = draft();
        draft.deliver(p.getId(), time.toEpochMilli());
        draft.events.add(new Event(millis(time), "FIFO teslim", p.getBarcode(),
                p.getCity().getDisplayName() + " / " + p.getCity().getGateId()));
        commit(draft);
    }

    private static Instant millis(Instant time) { return Instant.ofEpochMilli(time.toEpochMilli()); }

    // ---- history and administrator ----

    @Override public synchronized List<Event> events() {
        List<Event> newestFirst = new ArrayList<>();
        List<Event> events = data().events;
        for (int i = events.size() - 1; i >= 0; i--) newestFirst.add(events.get(i));
        return newestFirst;
    }

    @Override public synchronized boolean hasAdministrator() { return data().administrator != null; }

    @Override public synchronized void createAdministrator(String username, char[] password) {
        String name = normalizeUser(username);
        if (!name.matches("[a-z0-9_.-]{3,40}"))
            throw new IllegalArgumentException("Kullanıcı adı 3–40 karakter; a-z, 0-9, nokta, alt çizgi veya tire.");
        validatePassword(password);
        if (hasAdministrator()) throw new IllegalStateException("Yönetici hesabı zaten mevcut.");
        MemoryData draft = draft();
        draft.administrator = account(name, password, System.currentTimeMillis());
        addEvent(draft, "Yönetici kurulum", "", name);
        commit(draft);
    }

    @Override public synchronized boolean authenticate(String username, char[] password) {
        if (password == null || password.length == 0 || password.length > 256) return false;
        Account admin = data().administrator;
        if (admin == null || !admin.username().equals(normalizeUser(username))) return false;
        return PasswordHash.check(password, admin.salt(), admin.iterations(), admin.hash());
    }

    @Override public synchronized boolean changePassword(String username, char[] oldPassword, char[] newPassword) {
        if (!authenticate(username, oldPassword)) return false;
        validatePassword(newPassword);
        MemoryData draft = draft();
        draft.administrator = account(normalizeUser(username), newPassword, draft.administrator.createdAt());
        addEvent(draft, "Parola değişikliği", "", normalizeUser(username));
        commit(draft);
        return true;
    }

    @Override public synchronized void audit(String kind, String username) {
        MemoryData draft = draft();
        addEvent(draft, kind, "", normalizeUser(username));
        commit(draft);
    }

    /** Creates an account with a new salt. Only the hash of the password is kept. */
    static Account account(String username, char[] password, long createdAt) {
        byte[] salt = PasswordHash.salt();
        byte[] hash = PasswordHash.derive(password, salt, PasswordHash.ITERATIONS);
        return new Account(username, salt, hash, PasswordHash.ITERATIONS, true, createdAt);
    }

    private static String normalizeUser(String user) { return user == null ? "" : user.strip().toLowerCase(Locale.ROOT); }

    private static void validatePassword(char[] p) {
        if (p == null || p.length < 10 || p.length > 256)
            throw new IllegalArgumentException("Parola 10–256 karakter uzunluğunda olmalı.");
    }

    @Override public synchronized void close() {
        if (lock != null) { try { lock.release(); } catch (IOException ignored) {} lock = null; }
        if (lockChannel != null) { try { lockChannel.close(); } catch (IOException ignored) {} lockChannel = null; }
    }

    // ---- JSON file ----

    // Shape of data.json. Times are epoch milliseconds, salt and hash are Base64 text.
    private record ParcelData(int id, String barcode, City city, double weight, double width, double height,
                              double length, long acceptedAt, Long deliveredAt) {}
    private record RejectionData(String barcode, String destination, String reason, long createdAt) {}
    private record EventData(long createdAt, String kind, String barcode, String description) {}
    private record AccountData(String username, String salt, String passwordHash, int iterations,
                               boolean active, long createdAt) {}
    private record JobData(WorkflowJob job, int parcelId, ServiceType service, long priceKurus) {}
    private record FileData(AccountData administrator, List<AccountData> operators, List<ParcelData> parcels,
                            List<RejectionData> rejections, List<EventData> events, List<JobData> jobs,
                            List<ShiftData> shifts, List<VehicleData> vehicles, List<Load> loads) {}

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private static void write(Path file, FileData content) throws IOException {
        try (FileOutputStream out = new FileOutputStream(file.toFile());
             BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8))) {
            GSON.toJson(content, writer);
            writer.flush();
            out.getFD().sync();   // on disk before the file is renamed
        }
    }

    private static FileData toFile(MemoryData d) {
        List<ParcelData> parcels = new ArrayList<>();
        for (CargoRecord r : d.parcels) {
            Parcel p = r.parcel();
            parcels.add(new ParcelData(p.getId(), p.getBarcode(), p.getCity(), p.getWeightKg(), p.getWidthCm(),
                    p.getHeightCm(), p.getLengthCm(), r.acceptedAt().toEpochMilli(),
                    r.deliveredAt() == null ? null : r.deliveredAt().toEpochMilli()));
        }
        List<RejectionData> rejections = new ArrayList<>();
        for (RejectionRecord r : d.rejections)
            rejections.add(new RejectionData(r.rejected().barcode(), r.destination(), r.rejected().reason(),
                    r.time().toEpochMilli()));
        List<EventData> events = new ArrayList<>();
        for (Event e : d.events)
            events.add(new EventData(e.time().toEpochMilli(), e.type(), e.barcode(), e.description()));
        List<AccountData> operators = new ArrayList<>();
        for (Account a : d.operators.values()) operators.add(toData(a));
        List<JobData> jobs = new ArrayList<>();
        for (Job job : d.jobs) {
            Price price = d.prices.get(job.job().id());
            jobs.add(new JobData(job.job(), job.parcelId(), price == null ? null : price.service(),
                    price == null ? 0 : price.kurus()));
        }
        return new FileData(d.administrator == null ? null : toData(d.administrator), operators, parcels,
                rejections, events, jobs, d.shifts, d.vehicles, d.loads);
    }

    private static AccountData toData(Account a) {
        Base64.Encoder base64 = Base64.getEncoder();
        return new AccountData(a.username(), base64.encodeToString(a.salt()), base64.encodeToString(a.hash()),
                a.iterations(), a.active(), a.createdAt());
    }

    private static Account toAccount(AccountData a) {
        Base64.Decoder base64 = Base64.getDecoder();
        return new Account(a.username(), base64.decode(a.salt()), base64.decode(a.passwordHash()),
                a.iterations(), a.active(), a.createdAt());
    }

    private void read() throws IOException {
        data = new MemoryData();
        Path file = folder.resolve("data.json");
        if (!Files.exists(file)) return;   // first run
        FileData content;
        try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            content = GSON.fromJson(reader, FileData.class);
        }
        // A damaged file must not be opened as an empty archive.
        if (content == null || content.operators() == null || content.parcels() == null
                || content.rejections() == null || content.events() == null || content.jobs() == null
                || content.shifts() == null || content.vehicles() == null || content.loads() == null)
            throw new StorageException("data.json eksik veya bozuk.");

        if (content.administrator() != null) data.administrator = toAccount(content.administrator());
        for (AccountData a : content.operators()) data.operators.put(a.username(), toAccount(a));
        for (ParcelData p : content.parcels()) {
            Parcel parcel = new Parcel(p.id(), p.barcode(), p.city(), p.weight(), p.width(), p.height(), p.length());
            data.addParcel(new CargoRecord(parcel, Instant.ofEpochMilli(p.acceptedAt()),
                    p.deliveredAt() == null ? null : Instant.ofEpochMilli(p.deliveredAt())));
        }
        for (RejectionData r : content.rejections())
            data.rejections.add(new RejectionRecord(new RejectedParcel(r.barcode(), r.reason()), r.destination(),
                    Instant.ofEpochMilli(r.createdAt())));
        for (EventData e : content.events())
            data.events.add(new Event(Instant.ofEpochMilli(e.createdAt()), e.kind(), e.barcode(), e.description()));
        for (JobData j : content.jobs()) {
            if (j.job().city() == null || j.job().stage() == null)
                throw new StorageException("data.json içinde geçersiz koli işi: " + j.job().barcode());
            data.addJob(new Job(j.job(), j.parcelId()));
            if (j.service() != null) data.prices.put(j.job().id(), new Price(j.service(), j.priceKurus()));
        }
        data.shifts.addAll(content.shifts());
        data.vehicles.addAll(content.vehicles());
        for (Load load : content.loads()) data.addLoad(load);
    }
}
