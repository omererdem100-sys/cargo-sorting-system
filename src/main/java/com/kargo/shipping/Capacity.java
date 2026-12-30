package com.kargo.shipping;

import java.math.BigDecimal;

public record Capacity(int count, BigDecimal kg, BigDecimal m3) {
    public Capacity {
        if (count <= 0 || count > 500 || kg == null || m3 == null || kg.signum() <= 0 || m3.signum() <= 0) {
            throw new IllegalArgumentException("Koli sınırı 1–500, ağırlık ve hacim pozitif olmalı.");
        }
    }
}
