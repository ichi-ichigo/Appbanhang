package com.smarteshop.card;

import javacard.framework.ISO7816;
import javacard.framework.ISOException;
import javacard.framework.JCSystem;
import javacard.framework.Util;
import javacard.security.Signature;

/**
 * Authenticates issuer commands to lock, unlock and acknowledge receipts.
 * Stateless helpers; all persistent and transient fields stay in MemberCardApplet.
 */
final class CardAdmin {
    private CardAdmin() {}

    // Admin: freshNonce(16), requestId(12), expectedSequence(4), action(1), HMAC(32).
    // HMAC covers cardId || all preceding fields. Actions: lock=1, unlock=2, receipt ACK=3.
    static void admin(MemberCardApplet card, byte[] b, short length) {
        card.requireInitialized(); card.requireLength(length, (short) 65);
        short o = ISO7816.OFFSET_CDATA;
        if (!card.nonceValid[0] || !CardData.same(card.adminNonce, (short) 0, b, o, (short) 16)) ISOException.throwIt(ISO7816.SW_SECURITY_STATUS_NOT_SATISFIED);
        card.nonceValid[0] = false;
        try {
            if (card.issuerKey.getKey(card.work, (short) 0) != 32) {
                ISOException.throwIt(ISO7816.SW_SECURITY_STATUS_NOT_SATISFIED);
            }
            card.issuerSessionKey.setKey(card.work, (short) 0, (short) 32);
            card.issuerMac.init(card.issuerSessionKey, Signature.MODE_VERIFY);
            card.issuerMac.update(card.cardId, (short) 0, (short) 12);
            if (!card.issuerMac.verify(b, o, (short) 33, b, (short) (o + 33), (short) 32)) {
                ISOException.throwIt(ISO7816.SW_SECURITY_STATUS_NOT_SATISFIED);
            }
        } finally {
            Util.arrayFillNonAtomic(card.work, (short) 0, (short) 32, (byte) 0);
            card.issuerSessionKey.clearKey();
        }
        int expected = CardData.readInt(b, (short) (o + 28));
        byte action = b[(short) (o + 32)];
        if (expected != card.sequence) ISOException.throwIt(MemberCardApplet.SW_PENDING);
        if (action == 3) {
            if (card.receiptLength == 0 || !CardData.same(card.activeReceipt(), (short) 14, b, (short) (o + 16), (short) 12)) ISOException.throwIt(MemberCardApplet.SW_PENDING);
            card.pending = false;
            return;
        }
        if (action != 1 && action != 2) ISOException.throwIt(ISO7816.SW_WRONG_DATA);
        card.requireNoPending();
        CardData.digest(card, b, (short) (o + 16), (short) 17, (byte) 0x84);
        CardWallet.prepareReceipt(card, (byte) 0x84, b, (short) (o + 16), card.requestHash, card.balance, card.points, null, (short) 0, (short) 0, card.pinRevision, (short) 0);
        byte[] next = card.receiptBank == 0 ? card.receiptB : card.receiptA;
        next[98] = action == 1 ? (byte) 2 : (byte) 1; next[99] = 3;
        JCSystem.beginTransaction();
        card.status = next[98]; card.attempts = 3; card.hasVerifyResult = false;
        CardWallet.publishReceipt(card, (short) 0);
        JCSystem.commitTransaction();
        card.verified[0] = false; card.aesKey.clearKey(); card.profileKey.clearKey();
    }
}
