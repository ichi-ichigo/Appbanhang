package com.example.appbanhang.models;

public enum OrderStatus {
    PENDING("Chờ xác nhận"),
    PENDING_PAYMENT("Chờ thanh toán"),
    CONFIRMED("Đã xác nhận"),
    PACKING("Đang đóng gói"),
    PROCESSING("Đang xử lý"),
    SHIPPED("Đang giao hàng"),
    DELIVERED("Giao thành công"),
    CANCELLED("Đã hủy"),
    RETURN_REQUESTED("Yêu cầu trả hàng"),
    RETURNED("Đã trả hàng");

    private final String label;
    OrderStatus(String label) { this.label = label; }
    public String getLabel() { return label; }

    public static OrderStatus fromFirestore(String str) {
        if (str == null) return PENDING;
        for (OrderStatus status : values()) {
            if (status.name().equals(str) || status.getLabel().equals(str)) return status;
        }
        return PENDING;
    }
    public static OrderStatus fromLegacyVietnamese(String str) { return fromFirestore(str); }

    public boolean canTransitionTo(OrderStatus other) {
        if (this == CANCELLED || this == RETURN_REQUESTED || this == RETURNED || this == DELIVERED) return false;
        if (this == other) return false; // Không cho phép chuyển sang trạng thái hiện tại
        
        // Cho phép nhảy tùy ý sang các trạng thái tiến tới hoặc hủy
        if (other == CONFIRMED) return this == PENDING || this == PENDING_PAYMENT;
        if (other == PACKING) return this == PENDING || this == PENDING_PAYMENT || this == CONFIRMED;
        if (other == SHIPPED) return this == PENDING || this == PENDING_PAYMENT || this == CONFIRMED || this == PACKING || this == PROCESSING;
        if (other == DELIVERED) return this == PENDING || this == PENDING_PAYMENT || this == CONFIRMED || this == PACKING || this == PROCESSING || this == SHIPPED;
        if (other == CANCELLED) return true;
        
        return false;
    }
}
