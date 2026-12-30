package com.kargo.shipping;

import com.kargo.model.Parcel;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * Mevcut Parcel nesnesini değiştirmeden fiyat ve hacim hesabı ekler.
 * Sadece gösterim ve tahsilat tutarı yuvarlanır, kapasite değerleri yuvarlanmaz.
 */
public abstract class ShippingParcel {
    private final Parcel parcel;
    private final ServiceType service;

    protected ShippingParcel(Parcel parcel, ServiceType service) {
        this.parcel = Objects.requireNonNull(parcel);
        this.service = Objects.requireNonNull(service);
    }

    public static ShippingParcel of(Parcel p, ServiceType type) {
        ShippingParcel rate = switch (type) {
            case STANDARD -> new StandardParcel(p);
            case EXPRESS -> new ExpressParcel(p);
            case FRAGILE -> new FragileParcel(p);
        };
        return p.isHeavy() ? new HeavyParcel(rate) : rate;
    }

    public final Parcel parcel() { return parcel; }
    public final ServiceType service() { return service; }
    public final String label() { return service + (parcel.isHeavy() ? " + Ağır" : ""); }
    public final BigDecimal weightKg() { return BigDecimal.valueOf(parcel.getWeightKg()); }

    public final BigDecimal volumeM3() { return volumeOf(parcel); }

    public static BigDecimal volumeOf(Parcel parcel) {
        // 1 m³ = 1.000.000 cm³
        return BigDecimal.valueOf(parcel.getWidthCm())
                .multiply(BigDecimal.valueOf(parcel.getHeightCm()))
                .multiply(BigDecimal.valueOf(parcel.getLengthCm())).movePointLeft(6);
    }

    protected final BigDecimal basePrice() {
        return BigDecimal.valueOf(50).add(weightKg().multiply(BigDecimal.TEN));
    }

    protected abstract BigDecimal rawPrice();

    public final BigDecimal calculatePrice() {
        return rawPrice().setScale(2, RoundingMode.HALF_UP);
    }
}
