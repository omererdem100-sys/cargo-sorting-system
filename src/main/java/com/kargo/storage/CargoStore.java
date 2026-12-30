package com.kargo.storage;

import com.kargo.model.City;
import com.kargo.model.Parcel;
import com.kargo.service.WorkflowRepository;
import com.kargo.shipping.Capacity;
import com.kargo.shipping.ServiceType;
import com.kargo.shipping.Vehicle;
import java.math.BigDecimal;
import java.util.List;

/** Workflow, vehicles, tracking, operators, shifts and fees. */
public interface CargoStore extends WorkflowRepository {
    record Submission(boolean accepted, String message) {}
    record Assignment(long trip, String plate, String barcode) {}
    record Operator(String username, boolean active, long createdAt) {}
    record Shift(long id, String username, String role, long start, Long end, int submitted) {}
    record Tracking(String barcode, String status, String city, String detail, List<ArchiveStore.Event> events) {}
    record TrackingRow(String barcode, String city, String status, String plate) {}
    record Charge(String service, BigDecimal price) {
        public String description() {
            return price == null ? "Eski kayıt · ücret yok" :
                    service + " · " + price.toPlainString().replace('.', ',') + " TL";
        }
    }
    record Row(Parcel parcel, Charge charge, String status, String plate, long trip, boolean sent) {}

    ArchiveStore archive();

    default Submission submit(String barcode, String cityName, double weight, double width, double height, double length) {
        return submit(barcode, cityName, weight, width, height, length, ServiceType.STANDARD);
    }
    Submission submit(String barcode, String cityName, double weight, double width, double height, double length,
                      ServiceType type);
    void review(long id, String reason);
    void retry(long id);
    void cancel(long id);

    List<Vehicle> vehicles();
    default void addVehicle(String plate, City city, int capacity) {
        addVehicle(plate, city, new Capacity(capacity, BigDecimal.valueOf(1000), BigDecimal.valueOf(12)));
    }
    long addVehicle(String plate, City city, Capacity limits);
    void setLegacyLimits(long trip, BigDecimal kg, BigDecimal m3);
    String loadNext(long id);
    Assignment autoLoad(City city);
    void dispatch(long id);
    List<String> manifest(long id);

    List<TrackingRow> trackingRows();
    Tracking track(String barcode);

    boolean operatorLogin(String username, char[] password);
    void operatorAdd(String username, char[] password);
    List<Operator> operators();
    void operatorEnable(String username, boolean active);
    long startShift(String username, String role);
    void closeShift();
    List<Shift> shifts();
    List<Long> processingMillis();

    Charge quote(long inboundId);
    /** All parcels when trip is null, otherwise the parcels of one trip in loading order. */
    List<Row> ledger(Long trip);

    static BigDecimal total(List<Row> items, boolean onlySent) {
        BigDecimal sum = BigDecimal.ZERO;
        for (Row row : items) {
            if (onlySent && !row.sent()) continue;
            if (row.charge().price() != null) sum = sum.add(row.charge().price());
        }
        return sum;
    }
}
