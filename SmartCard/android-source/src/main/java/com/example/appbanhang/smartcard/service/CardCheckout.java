package com.example.appbanhang.smartcard.service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** UI amount validation and stable identity of the order awaiting Applet payment. */
public final class CardCheckout {
    private static final long MAX_TRANSACTION_AMOUNT = 1_000_000_000L;
    private CardCheckout() {}

    public static long amount(Map<String, Object> order) {
        long total = integer(order.get("totalAmount"));
        if (total <= 0 || total > MAX_TRANSACTION_AMOUNT) {
            throw new IllegalArgumentException("Tổng tiền thẻ phải từ 1 đến 1.000.000.000đ.");
        }
        return total;
    }
    public static String fingerprint(Map<String, Object> order) {
        Map<String, Object> relevant = new TreeMap<>();
        for (String key : new String[]{"totalAmount", "subtotal", "shippingFee", "discount", "promoCode", "deliveryAddress", "items"}) {
            relevant.put(key, order.get(key));
        }
        return hash(canonical(relevant));
    }
    private static String canonical(Object value) {
        if (value == null) return "null";
        if (value instanceof Number) return "n" + new BigDecimal(value.toString()).stripTrailingZeros().toPlainString();
        if (value instanceof Map) {
            TreeMap<String, Object> sorted = new TreeMap<>();
            ((Map<?, ?>) value).forEach((key, item) -> sorted.put(String.valueOf(key), item));
            StringBuilder out = new StringBuilder("m" + sorted.size() + ":");
            sorted.forEach((key, item) -> out.append(canonical(key)).append(canonical(item)));
            return out.toString();
        }
        if (value instanceof List) {
            List<String> rows = new ArrayList<>();
            for (Object item : (List<?>) value) rows.add(canonical(item));
            java.util.Collections.sort(rows);
            StringBuilder out = new StringBuilder("l" + rows.size() + ":");
            for (String row : rows) out.append(canonical(row));
            return out.toString();
        }
        String text = String.valueOf(value);
        return "s" + text.length() + ":" + text;
    }
    private static long integer(Object value) {
        try { return new BigDecimal(String.valueOf(value)).longValueExact(); }
        catch (RuntimeException error) { throw new IllegalArgumentException("Số tiền/số lượng phải là số nguyên hợp lệ."); }
    }
    private static String hash(String text) {
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder(64);
            for (byte value : bytes) out.append(String.format(java.util.Locale.ROOT, "%02x", value & 255));
            return out.toString();
        } catch (java.security.GeneralSecurityException error) { throw new IllegalStateException(error); }
    }
}
