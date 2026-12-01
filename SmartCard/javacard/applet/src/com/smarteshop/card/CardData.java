package com.smarteshop.card;

import javacard.framework.ISO7816;
import javacard.framework.ISOException;
import javacard.framework.Util;
import javacard.security.Signature;

/**
 * Shared request digests, byte encoding and unsigned eight-byte money operations.
 * Stateless helpers; all persistent and transient fields stay in MemberCardApplet.
 */
final class CardData {
    private CardData() {}

    static void digest(MemberCardApplet card, byte[] data, short offset, short length, byte command) {
        card.work[400] = command;
        if (card.initialized && command != MemberCardApplet.INS_INITIALIZE) {
            // A public receipt must never expose an offline verifier for old/new PINs.
            try {
                if (card.issuerKey.getKey(card.work, (short) 352) != 32) {
                    ISOException.throwIt(ISO7816.SW_SECURITY_STATUS_NOT_SATISFIED);
                }
                card.issuerSessionKey.setKey(card.work, (short) 352, (short) 32);
                card.issuerMac.init(card.issuerSessionKey, Signature.MODE_SIGN);
                card.issuerMac.update(card.work, (short) 400, (short) 1);
                card.issuerMac.sign(data, offset, length, card.requestHash, (short) 0);
            } finally {
                Util.arrayFillNonAtomic(card.work, (short) 352, (short) 32, (byte) 0);
                card.issuerSessionKey.clearKey();
            }
        } else {
            card.sha.reset(); card.sha.update(card.work, (short) 400, (short) 1);
            card.sha.doFinal(data, offset, length, card.requestHash, (short) 0);
        }
    }

    static boolean same(byte[] a, short x, byte[] b, short y, short n) {
        byte difference = 0;
        for (short i = 0; i < n; i++) difference |= (byte) (a[(short) (x + i)] ^ b[(short) (y + i)]);
        return difference == 0;
    }

    static int readInt(byte[] b, short o) { return ((b[o] & 255) << 24) | ((b[(short) (o + 1)] & 255) << 16) | ((b[(short) (o + 2)] & 255) << 8) | (b[(short) (o + 3)] & 255); }

    static void putInt(byte[] b, short o, int v) { b[o] = (byte) (v >> 24); b[(short) (o + 1)] = (byte) (v >> 16); b[(short) (o + 2)] = (byte) (v >> 8); b[(short) (o + 3)] = (byte) v; }

    static int compare(byte[] a, short x, byte[] b, short y, short n) {
        for (short i = 0; i < n; i++) { int left = a[(short) (x + i)] & 255; int right = b[(short) (y + i)] & 255; if (left != right) return left < right ? -1 : 1; }
        return 0;
    }

    static void checkMoney(MemberCardApplet card, byte[] b, short o, boolean transaction) {
        // 9,000,000,000,000 = 00 00 08 2F 79 CD 90 00; transaction <= 1,000,000,000.
        if (transaction) {
            for (short i = 0; i < 4; i++) if (b[(short) (o + i)] != 0) ISOException.throwIt(ISO7816.SW_WRONG_DATA);
            int amount = CardData.readInt(b, (short) (o + 4));
            if (amount <= 0 || amount > 1000000000) ISOException.throwIt(ISO7816.SW_WRONG_DATA);
        } else {
            card.work[416] = 0; card.work[417] = 0; card.work[418] = 8; card.work[419] = 0x2f;
            card.work[420] = 0x79; card.work[421] = (byte) 0xcd; card.work[422] = (byte) 0x90; card.work[423] = 0;
            if (CardData.compare(b, o, card.work, (short) 416, (short) 8) > 0) ISOException.throwIt(ISO7816.SW_WRONG_DATA);
        }
    }

    static void add(byte[] target, short o, byte[] value, short v) {
        short carry = 0;
        for (short i = 7; i >= 0; i--) { short sum = (short) ((target[(short) (o + i)] & 255) + (value[(short) (v + i)] & 255) + carry); target[(short) (o + i)] = (byte) sum; carry = (short) (sum >> 8); }
        if (carry != 0) ISOException.throwIt(ISO7816.SW_WRONG_DATA);
    }

    static void subtract(byte[] target, short o, byte[] value, short v) {
        short borrow = 0;
        for (short i = 7; i >= 0; i--) { short diff = (short) ((target[(short) (o + i)] & 255) - (value[(short) (v + i)] & 255) - borrow); target[(short) (o + i)] = (byte) diff; borrow = diff < 0 ? (short) 1 : (short) 0; }
    }
}
