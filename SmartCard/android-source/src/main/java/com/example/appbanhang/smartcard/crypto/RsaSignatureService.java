package com.example.appbanhang.smartcard.crypto;

import com.example.appbanhang.smartcard.model.CardTransaction;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/** Public-key verification of Applet receipts and immutable legacy transaction history. */
public final class RsaSignatureService {
    public static final String KEY_ALGORITHM = "RSA";
    public static final String SIGNATURE_ALGORITHM = "SHA256withRSA";
    public static final int RSA_KEY_SIZE = 2048;
    private RsaSignatureService() {}

    public static String encodePublicKey(PublicKey key) {
        return key == null ? null : Base64.getEncoder().encodeToString(key.getEncoded());
    }
    public static PublicKey decodePublicKey(String value) throws GeneralSecurityException {
        if (value == null || value.trim().isEmpty()) throw new IllegalArgumentException("Khóa công khai không được để trống");
        return KeyFactory.getInstance(KEY_ALGORITHM).generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(value)));
    }
    /** Historical signature format. New transactions use the binary Applet receipt. */
    public static String createCanonicalTransactionData(CardTransaction tx) {
        if (tx == null) return "";
        return String.format(java.util.Locale.ROOT, "%s|%s|%s|%d|%d|%s",
                tx.getTransactionId() == null ? "" : tx.getTransactionId(),
                tx.getCardId() == null ? "" : tx.getCardId(),
                tx.getType() == null ? "" : tx.getType(), tx.getAmount(), tx.getTimestamp(),
                tx.getOrderId() == null ? "" : tx.getOrderId());
    }

    public static boolean verifySignature(String data, String base64Signature, PublicKey publicKey) {
        if (data == null || base64Signature == null || publicKey == null) {
            return false;
        }
        try {
            byte[] sigBytes = Base64.getDecoder().decode(base64Signature);
            Signature signature = Signature.getInstance(SIGNATURE_ALGORITHM);
            signature.initVerify(publicKey);
            signature.update(data.getBytes(StandardCharsets.UTF_8));
            return signature.verify(sigBytes);
        } catch (Exception e) {
            // Sai định dạng Base64, lỗi giải mã hoặc chữ ký không hợp lệ
            return false;
        }
    }

    /**
     * Xác minh chữ ký số của giao dịch CardTransaction bằng PublicKey dạng Base64.
     */
    public static boolean verifyTransaction(CardTransaction tx, String base64PublicKey) {
        if (tx == null || tx.getSignature() == null || base64PublicKey == null) {
            return false;
        }
        try {
            PublicKey publicKey = decodePublicKey(base64PublicKey);
            if ("JAVACARD_RECEIPT_V1".equals(tx.getSignatureFormat())) return verifyAppletReceipt(tx, publicKey);
            String canonicalData = createCanonicalTransactionData(tx);
            return verifySignature(canonicalData, tx.getSignature(), publicKey);
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean verifyAppletReceipt(CardTransaction tx, PublicKey key) throws Exception {
        byte[] payload = Base64.getDecoder().decode(tx.getSignedPayload());
        if (payload.length < 102 || payload[0] != 1) return false;
        java.nio.ByteBuffer data = java.nio.ByteBuffer.wrap(payload);
        int instruction = payload[1] & 255;
        if (!(CardTransaction.TYPE_TOP_UP.equals(tx.getType()) && instruction == 0x30)
                && !(CardTransaction.TYPE_PAYMENT.equals(tx.getType()) && instruction == 0x40)) return false;
        if (!tx.getCardId().equals("CARD-" + hex(payload, 2, 12)) || !tx.getTransactionId().equals("TX-" + hex(payload, 14, 12))) return false;
        long before = data.getLong(62), after = data.getLong(70);
        if (before != tx.getBalanceBefore() || after != tx.getBalanceAfter() || tx.getAmount() <= 0
                || tx.getAmount() != (instruction == 0x30 ? after - before : before - after)) return false;
        int size = data.getShort(100) & 65535;
        if (size > 120 || payload.length != 102 + size || !new String(payload, 102, size, StandardCharsets.US_ASCII).equals(tx.getOrderId())) return false;
        if (Integer.toUnsignedLong(data.getInt(58)) != tx.getCardSequence() || data.getLong(82) != tx.getTimestamp()) return false;
        Signature verifier = Signature.getInstance(SIGNATURE_ALGORITHM); verifier.initVerify(key); verifier.update(payload);
        return verifier.verify(Base64.getDecoder().decode(tx.getSignature()));
    }
    private static String hex(byte[] bytes, int start, int size) {
        StringBuilder out = new StringBuilder(); for (int i = start; i < start + size; i++) out.append(String.format(java.util.Locale.ROOT, "%02X", bytes[i] & 255)); return out.toString();
    }
}
