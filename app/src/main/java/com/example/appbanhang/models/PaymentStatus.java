package com.example.appbanhang.models;

public enum PaymentStatus {
    PENDING("Chờ thanh toán"),
    PAID("Đã thanh toán"),
    FAILED("Thất bại"),
    REFUNDED("Đã hoàn tiền");

    private final String label;
    PaymentStatus(String label) { this.label = label; }
    public String getLabel() { return label; }
    public static PaymentStatus fromFirestore(String str) {
        if (str == null) return PENDING;
        for (PaymentStatus s : values()) if (s.name().equals(str) || s.getLabel().equals(str)) return s;
        return PENDING;
    }
}
