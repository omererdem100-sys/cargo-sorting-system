package com.kargo.storage;

import com.kargo.model.Parcel;
import com.kargo.model.RejectedParcel;
import java.time.Instant;
import java.util.List;

public interface OperationStore {
    record CargoRecord(Parcel parcel, Instant acceptedAt, Instant deliveredAt) {}
    record RejectionRecord(RejectedParcel rejected, String destination, Instant time) {}
    record Snapshot(List<CargoRecord> parcels, List<RejectionRecord> rejections) {}
    Snapshot load();
    void recordAccepted(Parcel parcel, Instant time);
    void recordRejected(RejectedParcel parcel, String destination, Instant time);
    void recordDelivered(Parcel parcel, Instant time);
}
