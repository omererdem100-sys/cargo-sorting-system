package com.kargo.shipping;

import java.math.BigDecimal;

/** Decorator: ağır koli ek ücreti, seçilen hizmetin üzerine bir kez eklenir. */
public final class HeavyParcel extends ShippingParcel {
    private final ShippingParcel original;

    HeavyParcel(ShippingParcel original) {
        super(original.parcel(), original.service());
        this.original = original;
    }

    @Override protected BigDecimal rawPrice() {
        return original.rawPrice().add(BigDecimal.valueOf(100));
    }
}
