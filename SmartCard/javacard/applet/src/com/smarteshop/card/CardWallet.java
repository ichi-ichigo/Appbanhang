package com.smarteshop.card;

import javacard.framework.ISO7816;
import javacard.framework.ISOException;
import javacard.framework.JCSystem;
import javacard.framework.Util;

/**
 * Updates balance and points, and publishes replay-safe transaction receipts.
 * Stateless helpers; all persistent and transient fields stay in MemberCardApplet.
 */
final class CardWallet {
    private CardWallet() {}

    // WALLET: operationId(12), expectedSequence(4), amount(8), timestamp(8), orderLength(1), order.
    static void wallet(MemberCardApplet card, byte[] b, short length, byte ins) {
        if (length < 33) ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        short o = ISO7816.OFFSET_CDATA;
        short orderLength = (short) (b[(short) (o + 32)] & 0xff);
        if (length != 33 + orderLength || orderLength > 120 || (ins == (byte) 0x30 && orderLength != 0)
                || (ins == (byte) 0x40 && orderLength == 0)) ISOException.throwIt(ISO7816.SW_WRONG_DATA);
        CardData.digest(card, b, o, length, ins);
        if (CardWallet.replayed(card, b, o, ins)) return;
        card.requireNoPending(); card.requireAuthorized();
        if (card.profileVersion == 0) ISOException.throwIt(MemberCardApplet.SW_PENDING);
        if (CardData.readInt(b, (short) (o + 12)) != card.sequence) ISOException.throwIt((short) 0x6a88);
        CardData.checkMoney(card, b, (short) (o + 16), true);
        Util.arrayCopyNonAtomic(card.balance, (short) 0, card.work, (short) 256, (short) 8);
        if (ins == (byte) 0x40) {
            if (CardData.compare(card.balance, (short) 0, b, (short) (o + 16), (short) 8) < 0) ISOException.throwIt((short) 0x6a85);
            CardData.subtract(card.work, (short) 256, b, (short) (o + 16));
        } else CardData.add(card.work, (short) 256, b, (short) (o + 16));
        CardData.checkMoney(card, card.work, (short) 256, false);
        int newPoints = card.points;
        if (ins == (byte) 0x40) {
            int amount = CardData.readInt(b, (short) (o + 20));
            int earned = amount / 100000;
            if (card.points > 2147483647 - earned) ISOException.throwIt(ISO7816.SW_WRONG_DATA);
            newPoints += earned;
        }
        CardWallet.prepareReceipt(card, ins, b, o, card.requestHash, card.work, newPoints, b, (short) (o + 24), orderLength, card.pinRevision, (short) 256);
        JCSystem.beginTransaction();
        Util.arrayCopy(card.work, (short) 256, card.balance, (short) 0, (short) 8);
        card.points = newPoints;
        CardWallet.publishReceipt(card, orderLength);
        JCSystem.commitTransaction();
        // One successful PIN authorization permits one financial mutation.
        card.verified[0] = false; card.aesKey.clearKey(); card.profileKey.clearKey();
    }

    static void prepareReceipt(MemberCardApplet card, byte ins, byte[] op, short opOffset, byte[] hash, byte[] after, int nextPoints,
                                byte[] time, short timeOffset, short extraLength, int revision, short afterOffset) {
        byte[] next = card.receiptBank == 0 ? card.receiptB : card.receiptA;
        next[0] = 1; next[1] = ins;
        Util.arrayCopyNonAtomic(card.cardId, (short) 0, next, (short) 2, (short) 12);
        Util.arrayCopyNonAtomic(op, opOffset, next, (short) 14, (short) 12);
        Util.arrayCopyNonAtomic(hash, (short) 0, next, (short) 26, (short) 32);
        CardData.putInt(next, (short) 58, card.sequence + 1);
        Util.arrayCopyNonAtomic(card.balance, (short) 0, next, (short) 62, (short) 8);
        Util.arrayCopyNonAtomic(after, afterOffset, next, (short) 70, (short) 8);
        CardData.putInt(next, (short) 78, nextPoints);
        Util.arrayFillNonAtomic(next, (short) 82, (short) 8, (byte) 0);
        if (time != null) Util.arrayCopyNonAtomic(time, timeOffset, next, (short) 82, (short) 8);
        CardData.putInt(next, (short) 90, revision);
        CardData.putInt(next, (short) 94, card.profileVersion + ((ins == (byte) 0x76 || ins == (byte) 0x24) ? 1 : 0));
        next[98] = card.status; next[99] = card.attempts;
        Util.setShort(next, (short) 100, extraLength);
        if (extraLength > 0) Util.arrayCopyNonAtomic(op, (short) (opOffset + 33), next, MemberCardApplet.RECEIPT_HEADER, extraLength);
    }

    static void publishReceipt(MemberCardApplet card, short extraLength) {
        card.receiptBank = (byte) (1 - card.receiptBank);
        card.receiptLength = (short) (MemberCardApplet.RECEIPT_HEADER + extraLength);
        card.sequence++; card.pending = true;
    }

    static boolean replayed(MemberCardApplet card, byte[] b, short o, byte ins) {
        if (card.receiptLength == 0 || !CardData.same(card.activeReceipt(), (short) 14, b, o, (short) 12)) return false;
        if (card.activeReceipt()[1] != ins || !CardData.same(card.activeReceipt(), (short) 26, card.requestHash, (short) 0, (short) 32)) ISOException.throwIt(MemberCardApplet.SW_PENDING);
        return true;
    }
}
