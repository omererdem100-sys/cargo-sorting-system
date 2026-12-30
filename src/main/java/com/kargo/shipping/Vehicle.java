package com.kargo.shipping;

import com.kargo.model.City;
import com.kargo.model.Parcel;
import java.math.BigDecimal;
import java.util.Optional;

/** Her satır bir seferdir. Aynı plaka ile daha sonra yeni sefer açılabilir. */
public record Vehicle(long id, String plate, City city, int capacity, int loaded, long createdAt,
                      Long dispatchedAt, Capacity limits, BigDecimal kg, BigDecimal m3) {
    public BigDecimal remainingKg() { return limits.kg().subtract(kg); }
    public BigDecimal remainingM3() { return limits.m3().subtract(m3); }

    public Optional<String> problem(Parcel next) {
        if (dispatchedAt != null) return Optional.of("Araç sevk edildi.");
        if (next == null) return Optional.of("Hedef kapının kuyruğu boş.");
        if (limits == null) return Optional.of("Eski araç için önce kg ve m³ sınırlarını tanımlayın.");
        for (LoadingRule rule : LoadingRule.RULES) {
            var reason = rule.violation(this, next);
            if (reason.isPresent()) return reason;
        }
        return Optional.empty();
    }
}
