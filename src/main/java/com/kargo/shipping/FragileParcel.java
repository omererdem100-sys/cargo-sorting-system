package com.kargo.shipping;

import com.kargo.model.Parcel;
import java.math.BigDecimal;

public final class FragileParcel extends ShippingParcel {
    FragileParcel(Parcel p) { super(p, ServiceType.FRAGILE); }

    @Override protected BigDecimal rawPrice() {
        return basePrice().add(BigDecimal.valueOf(75));
    }
}
