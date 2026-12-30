package com.kargo.shipping;

import com.kargo.model.Parcel;
import java.math.BigDecimal;

public final class StandardParcel extends ShippingParcel {
    StandardParcel(Parcel p) { super(p, ServiceType.STANDARD); }

    @Override protected BigDecimal rawPrice() { return basePrice(); }
}
