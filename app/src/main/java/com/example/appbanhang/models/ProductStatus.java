package com.example.appbanhang.models;

public enum ProductStatus {
    DRAFT("Bản nháp"),
    ACTIVE("Hoạt động"),
    ARCHIVED("Lưu trữ"),
    AVAILABLE("Còn hàng"),
    OUT_OF_STOCK("Hết hàng"),
    HIDDEN("Đã ẩn");

    private final String label;
    ProductStatus(String label) { this.label = label; }
    public String getLabel() { return label; }

    public static ProductStatus fromFirestore(String str) {
        if (str == null) return ACTIVE;
        for (ProductStatus status : values()) {
            if (status.name().equals(str) || status.getLabel().equals(str)) return status;
        }
        return ACTIVE;
    }
}
