package com.example.appbanhang.smartcard.model;

import java.io.Serializable;

/**
 * Model đại diện cho giao dịch thẻ ảo:
 * - TOP_UP: Nạp tiền vào ví
 * - PAYMENT: Thanh toán đơn hàng giày
 * - REFUND: Hoàn tiền đơn hàng
 */
public class CardTransaction implements Serializable {
    public static final String TYPE_TOP_UP = "TOP_UP";
    public static final String TYPE_PAYMENT = "PAYMENT";
    public static final String TYPE_REFUND = "REFUND";

    public static final String STATUS_SUCCESS = "SUCCESS";
    public static final String STATUS_FAILED = "FAILED";

    private String transactionId;   // Mã giao dịch (TX-YYYYMMDD-XXXX)
    private String cardId;          // Mã thẻ thực hiện
    private String customerId;      // UID chủ thẻ
    private String type;            // TOP_UP, PAYMENT, REFUND
    private long amount;            // Số tiền giao dịch (VND)
    private long balanceBefore;     // Số dư trước giao dịch
    private long balanceAfter;      // Số dư sau giao dịch
    private String orderId;         // Mã đơn hàng liên quan (nếu là PAYMENT)
    private String status;          // SUCCESS, FAILED
    private String signature;       // Chữ ký số RSA (Base64) của nội dung giao dịch
    private String note;            // Ghi chú giao dịch
    private long timestamp;         // Thời điểm giao dịch

    private String signedPayload;
    private String signatureFormat;
    private long cardSequence;
    public String getSignedPayload() { return signedPayload; }
    public void setSignedPayload(String value) { signedPayload = value; }
    public String getSignatureFormat() { return signatureFormat; }
    public void setSignatureFormat(String value) { signatureFormat = value; }
    public long getCardSequence() { return cardSequence; }
    public void setCardSequence(long value) { cardSequence = value; }

    public CardTransaction() {
        this.status = STATUS_SUCCESS;
        this.timestamp = System.currentTimeMillis();
    }

    public CardTransaction(String transactionId, String cardId, String customerId, String type, long amount) {
        this();
        this.transactionId = transactionId;
        this.cardId = cardId;
        this.customerId = customerId;
        this.type = type;
        this.amount = amount;
    }

    public String getTransactionId() {
        return transactionId;
    }

    public void setTransactionId(String transactionId) {
        this.transactionId = transactionId;
    }

    public String getCardId() {
        return cardId;
    }

    public void setCardId(String cardId) {
        this.cardId = cardId;
    }

    public String getCustomerId() {
        return customerId;
    }

    public void setCustomerId(String customerId) {
        this.customerId = customerId;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public long getAmount() {
        return amount;
    }

    public void setAmount(long amount) {
        this.amount = amount;
    }

    public long getBalanceBefore() {
        return balanceBefore;
    }

    public void setBalanceBefore(long balanceBefore) {
        this.balanceBefore = balanceBefore;
    }

    public long getBalanceAfter() {
        return balanceAfter;
    }

    public void setBalanceAfter(long balanceAfter) {
        this.balanceAfter = balanceAfter;
    }

    public String getOrderId() {
        return orderId;
    }

    public void setOrderId(String orderId) {
        this.orderId = orderId;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getSignature() {
        return signature;
    }

    public void setSignature(String signature) {
        this.signature = signature;
    }

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
    }

    public long getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(long timestamp) {
        this.timestamp = timestamp;
    }
}

