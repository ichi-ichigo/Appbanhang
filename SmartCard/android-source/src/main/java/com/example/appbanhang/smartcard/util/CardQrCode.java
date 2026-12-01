package com.example.appbanhang.smartcard.util;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import java.util.EnumMap;
import java.util.Map;
import java.util.regex.Pattern;

/** Standard QR payload/encoding shared by the card display and scanner. No secrets. */
public final class CardQrCode {
    private static final Pattern CARD_ID = Pattern.compile("CARD-[A-F0-9]{24}");
    private static final int BLACK = 0xFF000000;
    private static final int WHITE = 0xFFFFFFFF;

    private CardQrCode() {}

    public static String parseCardId(String payload) {
        if (payload == null || payload.length() > 128) {
            throw new IllegalArgumentException("Mã QR không phải thẻ thành viên hợp lệ.");
        }
        String cardId = payload.trim();
        if (!CARD_ID.matcher(cardId).matches()) {
            throw new IllegalArgumentException("Mã QR không phải thẻ thành viên hợp lệ.");
        }
        return cardId;
    }

    public static BitMatrix encode(String cardId, int size) {
        String payload = parseCardId(cardId);
        if (size < 128 || size > 2048) {
            throw new IllegalArgumentException("Kích thước QR phải từ 128 đến 2048 pixel.");
        }
        Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
        hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");
        hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
        hints.put(EncodeHintType.MARGIN, 4);
        try {
            return new QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, size, size, hints);
        } catch (WriterException error) {
            throw new IllegalStateException("Không thể tạo QR cho thẻ.", error);
        }
    }

    public static int[] pixels(BitMatrix matrix) {
        int width = matrix.getWidth();
        int height = matrix.getHeight();
        int[] pixels = new int[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                pixels[y * width + x] = matrix.get(x, y) ? BLACK : WHITE;
            }
        }
        return pixels;
    }
}
