package com.kargo.shipping;

public enum ServiceType {
    STANDARD("Standart"), EXPRESS("Ekspres"), FRAGILE("Kırılabilir");

    public static ServiceType parse(String value) {
        for (ServiceType item : values()) {
            if (item.name().equalsIgnoreCase(value.strip()) || item.label.equalsIgnoreCase(value.strip())) return item;
        }
        throw new IllegalArgumentException("Geçersiz hizmet türü.");
    }

    private final String label;

    ServiceType(String label) { this.label = label; }
    @Override public String toString() { return label; }
}
