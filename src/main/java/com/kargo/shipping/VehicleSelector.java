package com.kargo.shipping;

import com.kargo.model.Parcel;
import java.util.Collection;
import java.util.Comparator;
import java.util.Optional;

/** Uygun adaylar içinden yükleme sonrası en az boş kg, sonra en az boş m³ kalanı seçer. */
@FunctionalInterface
public interface VehicleSelector {
    Optional<Vehicle> select(Collection<Vehicle> vehicles, Parcel next);

    VehicleSelector BEST_FIT = (vehicles, next) -> vehicles.stream()
            .filter(v -> v.problem(next).isEmpty())
            .min(Comparator.comparing(Vehicle::remainingKg)
                    .thenComparing(Vehicle::remainingM3)
                    .thenComparing(Vehicle::plate)
                    .thenComparingLong(Vehicle::id));
}
