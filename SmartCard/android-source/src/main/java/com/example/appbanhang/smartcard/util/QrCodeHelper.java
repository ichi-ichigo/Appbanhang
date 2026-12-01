package com.example.appbanhang.smartcard.util;

import android.graphics.Bitmap;
import com.google.zxing.common.BitMatrix;

/** Renders an offline, standards-compliant QR containing only the card ID. */
public final class QrCodeHelper {
    private QrCodeHelper() {}

    public static Bitmap generateQrBitmap(String cardId, int size) {
        BitMatrix matrix = CardQrCode.encode(cardId, size <= 0 ? 400 : size);
        return Bitmap.createBitmap(CardQrCode.pixels(matrix), matrix.getWidth(),
                matrix.getHeight(), Bitmap.Config.ARGB_8888);
    }
}

