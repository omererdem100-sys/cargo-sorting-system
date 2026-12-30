package com.kargo.shipping;

import com.kargo.model.Parcel;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

@FunctionalInterface
public interface LoadingRule {
    Optional<String> violation(Vehicle vehicle, Parcel next);

    LoadingRule DESTINATION = (v, p) -> v.city() != p.getCity()
            ? Optional.of("Koli ile aracın hedefi farklı.") : Optional.empty();
    LoadingRule COUNT = (v, p) -> v.loaded() >= v.capacity()
            ? Optional.of("Koli adedi sınırı doldu.") : Optional.empty();
    LoadingRule WEIGHT = (v, p) -> BigDecimal.valueOf(p.getWeightKg()).compareTo(v.remainingKg()) > 0
            ? Optional.of("Ağırlık sınırı aşılır. Kalan " + decimal(v.remainingKg()) + " kg.") : Optional.empty();
    LoadingRule VOLUME = (v, p) -> ShippingParcel.volumeOf(p).compareTo(v.remainingM3()) > 0
            ? Optional.of("Hacim sınırı aşılır. Kalan " + decimal(v.remainingM3()) + " m³.") : Optional.empty();

    private static String decimal(BigDecimal n) {
        return n.stripTrailingZeros().toPlainString().replace('.', ',');
    }

    List<LoadingRule> RULES = List.of(DESTINATION, COUNT, WEIGHT, VOLUME);
}
