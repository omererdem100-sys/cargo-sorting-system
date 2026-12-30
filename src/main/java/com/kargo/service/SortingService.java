package com.kargo.service;

import com.kargo.exception.InvalidParcelException;
import com.kargo.model.City;
import com.kargo.model.Parcel;
import com.kargo.model.RejectedParcel;
import com.kargo.storage.OperationStore;

import java.time.Instant;
import java.util.Comparator;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

public class SortingService {
    private final QueueManager queueManager;
    private final OperationStore store;
    private final Map<String, Parcel> acceptedByBarcode = new LinkedHashMap<>();
    private final List<RejectedParcel> rejectedParcels = new ArrayList<>();
    private final List<Parcel> deliveredParcels = new ArrayList<>();
    private final Map<City, Integer> acceptedByCity = new EnumMap<>(City.class);
    private int nextId = 1;

    public SortingService(QueueManager queueManager) {
        this(queueManager, null);
    }

    public SortingService(QueueManager queueManager, OperationStore store) {
        if (queueManager == null) {
            throw new InvalidParcelException("QueueManager bos olamaz");
        }
        this.queueManager = queueManager;
        this.store = store;
        if (store != null) restore(store.load());
    }

    private void restore(OperationStore.Snapshot snapshot) {
        queueManager.reset();
        for (OperationStore.CargoRecord record : snapshot.parcels().stream()
                .sorted(Comparator.comparingInt(r -> r.parcel().getId())).toList()) {
            Parcel parcel = record.parcel();
            acceptedByBarcode.put(parcel.getBarcode(), parcel);
            acceptedByCity.merge(parcel.getCity(), 1, Integer::sum);
            if (record.deliveredAt() == null) queueManager.enqueue(parcel.getCity(), parcel);
            nextId = Math.max(nextId, Math.addExact(parcel.getId(), 1));
        }
        snapshot.parcels().stream().filter(r -> r.deliveredAt() != null)
                .sorted(Comparator.comparing(OperationStore.CargoRecord::deliveredAt)
                        .thenComparingInt(r -> r.parcel().getId()))
                .map(OperationStore.CargoRecord::parcel).forEach(deliveredParcels::add);
        snapshot.rejections().forEach(record -> rejectedParcels.add(record.rejected()));
    }

    public Optional<Parcel> registerParcel(String barcode, String cityName, double weightKg,
                                           double widthCm, double heightCm, double lengthCm) {
        String normalizedBarcode = barcode == null ? "" : barcode.trim();
        if (normalizedBarcode.isEmpty()) {
            return reject(normalizedBarcode, cityName, "Barkod bos olamaz");
        }
        if (acceptedByBarcode.containsKey(normalizedBarcode)) {
            return reject(normalizedBarcode, cityName, "Barkod zaten kayitli: " + normalizedBarcode);
        }
        if (!isPositiveFinite(weightKg) || !isPositiveFinite(widthCm)
                || !isPositiveFinite(heightCm) || !isPositiveFinite(lengthCm)) {
            return reject(normalizedBarcode, cityName, "Agirlik ve boyutlar pozitif sonlu sayi olmali");
        }
        Optional<City> city = City.fromName(cityName);
        if (city.isEmpty()) {
            String shownCity = (cityName == null || cityName.isBlank()) ? "(bos)" : cityName.trim();
            return reject(normalizedBarcode, cityName, "Bilinmeyen sehir: " + shownCity);
        }
        Parcel parcel = new Parcel(nextId, normalizedBarcode, city.get(),
                weightKg, widthCm, heightCm, lengthCm);
        if (queueManager.getGate(city.get()).isFull()) {
            return reject(normalizedBarcode, cityName, city.get().getGateId() + " kapisinin kuyrugu dolu");
        }
        // Önce kalıcı kayıt tamamlanır; başarısız yazma işlemi kuyrukları değiştirmez.
        if (store != null) store.recordAccepted(parcel, Instant.now());
        queueManager.enqueue(city.get(), parcel);
        nextId++;
        acceptedByBarcode.put(normalizedBarcode, parcel);
        acceptedByCity.merge(city.get(), 1, Integer::sum);
        return Optional.of(parcel);
    }

    public Parcel deliverNext(City city) {
        if (city == null) {
            throw new InvalidParcelException("Sehir bos olamaz");
        }
        Parcel parcel = queueManager.peekNext(city).orElseThrow(() ->
                new InvalidParcelException(city.getGateId() + " kapisinin kuyrugu bos"));
        if (store != null) store.recordDelivered(parcel, Instant.now());
        queueManager.dequeue(city);
        deliveredParcels.add(parcel);
        return parcel;
    }

    public List<Parcel> getAcceptedParcels() {
        return Collections.unmodifiableList(new ArrayList<>(acceptedByBarcode.values()));
    }

    public List<RejectedParcel> getRejectedParcels() {
        return Collections.unmodifiableList(new ArrayList<>(rejectedParcels));
    }

    public List<Parcel> getDeliveredParcels() {
        return Collections.unmodifiableList(new ArrayList<>(deliveredParcels));
    }

    public Optional<RejectedParcel> getLastRejection() {
        if (rejectedParcels.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(rejectedParcels.get(rejectedParcels.size() - 1));
    }

    public int getAcceptedCount() {
        return acceptedByBarcode.size();
    }

    public int getRejectedCount() {
        return rejectedParcels.size();
    }

    public int getDeliveredCount() {
        return deliveredParcels.size();
    }

    public int getHeavyCount() {
        return (int) acceptedByBarcode.values().stream().filter(Parcel::isHeavy).count();
    }

    public void reset() {
        if (store != null) throw new IllegalStateException("Kalıcı arşiv silinemez.");
        acceptedByBarcode.clear();
        rejectedParcels.clear();
        deliveredParcels.clear();
        acceptedByCity.clear();
        nextId = 1;
    }

    public String generateReport() {
        StringBuilder sb = new StringBuilder();
        sb.append("=== KARGO AYRISTIRMA RAPORU ===\n");
        sb.append("Toplam giris (kabul + red): ").append(getAcceptedCount() + getRejectedCount()).append('\n');
        sb.append("Ayristirilan (kabul): ").append(getAcceptedCount()).append('\n');
        sb.append("Teslim edilen: ").append(getDeliveredCount()).append('\n');
        sb.append("Hatali/reddedilen: ").append(getRejectedCount()).append('\n');
        sb.append("Agir koli (>").append(String.format(Locale.ROOT, "%.1f", Parcel.HEAVY_THRESHOLD_KG))
                .append(" kg): ").append(getHeavyCount()).append('\n');
        sb.append("Kapilar ve kuyruklar:\n");
        for (City city : City.values()) {
            sb.append(String.format(Locale.ROOT, "  %s / %s %s: %d / %d\n",
                    city.getGateId(), city.getBeltId(), city.getDisplayName(),
                    queueManager.size(city), queueManager.getCapacityPerGate()));
        }
        sb.append("Sehir dagilimi (kabul edilen):\n");
        for (City city : City.values()) {
            sb.append("  ").append(city.getDisplayName()).append(": ")
                    .append(acceptedByCity.getOrDefault(city, 0)).append('\n');
        }
        if (!rejectedParcels.isEmpty()) {
            sb.append("Reddedilen koliler:\n");
            for (RejectedParcel rejected : rejectedParcels) {
                sb.append("  ").append(rejected.barcode().isEmpty() ? "(bos barkod)" : rejected.barcode())
                        .append(" -> ").append(rejected.reason()).append('\n');
            }
        }
        return sb.toString();
    }

    private Optional<Parcel> reject(String barcode, String destination, String reason) {
        RejectedParcel rejected = new RejectedParcel(barcode, reason);
        if (store != null) store.recordRejected(rejected, destination, Instant.now());
        rejectedParcels.add(rejected);
        return Optional.empty();
    }

    private static boolean isPositiveFinite(double value) {
        return Double.isFinite(value) && value > 0;
    }
}
