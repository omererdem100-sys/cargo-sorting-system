package com.kargo.shipping;

import com.kargo.model.Parcel;
import java.math.BigDecimal;

public final class ExpressParcel extends ShippingParcel {
    ExpressParcel(Parcel p) { super(p, ServiceType.EXPRESS); }

    @Override protected BigDecimal rawPrice() {
        return basePrice().multiply(new BigDecimal("1.5"));
    }
}
