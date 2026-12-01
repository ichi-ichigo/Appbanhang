package com.smarteshop.card;

import javacard.framework.ISO7816;
import javacard.framework.ISOException;
import javacard.framework.JCSystem;
import javacard.framework.Util;

/**
 * Initializes cards, verifies PINs, derives keys and changes PINs.
 * Stateless helpers; all persistent and transient fields stay in MemberCardApplet.
 */
final class CardPin {
    private CardPin() {}

    static void checkPinFormat(byte[] data, short offset) {
        for (short i = 0; i < 6; i++) {
            byte value = data[(short) (offset + i)];
            if (value < (byte) '0' || value > (byte) '9') ISOException.throwIt(ISO7816.SW_WRONG_DATA);
        }
    }

    static void derive(MemberCardApplet card, byte[] pin, short offset, byte[] keySalt, short saltOffset) {
        card.sha.reset();
        card.sha.update(pin, offset, (short) 6);
        card.sha.update(keySalt, saltOffset, (short) 16);
        card.sha.doFinal(card.pepper, (short) 0, (short) 32, card.work, (short) 0);
        for (short i = 0; i < 4096; i++) {
            card.sha.update(keySalt, saltOffset, (short) 16);
            card.sha.doFinal(card.work, (short) 0, (short) 32, card.work, (short) 0);
        }
        card.work[96] = 'M';
        card.sha.update(card.work, (short) 0, (short) 32);
        card.sha.doFinal(card.work, (short) 96, (short) 1, card.work, (short) 32);
        card.work[96] = 'V';
        card.sha.update(card.work, (short) 0, (short) 32);
        card.sha.doFinal(card.work, (short) 96, (short) 1, card.work, (short) 64);
        card.aesKey.setKey(card.work, (short) 0);
        card.profileKey.setKey(card.work, (short) 32, (short) 32);
    }

    // INIT: operationId(12), cardId(12), PIN(6), issuerKey(32), balance(8), points(4).
    static void initialize(MemberCardApplet card, byte[] b, short length) {
        card.requireLength(length, (short) 74);
        short o = ISO7816.OFFSET_CDATA;
        CardData.digest(card, b, o, length, MemberCardApplet.INS_INITIALIZE);
        if (card.initialized) {
            if (!CardData.same(card.initialId, (short) 0, b, o, (short) 12)
                    || !CardData.same(card.initialHash, (short) 0, card.requestHash, (short) 0, (short) 32)) ISOException.throwIt(MemberCardApplet.SW_PENDING);
            return;
        }
        CardPin.checkPinFormat(b, (short) (o + 24));
        CardData.checkMoney(card, b, (short) (o + 62), false);
        int importedPoints = CardData.readInt(b, (short) (o + 70));
        if (importedPoints < 0) ISOException.throwIt(ISO7816.SW_WRONG_DATA);
        card.random.generateData(card.salt, (short) 0, (short) 16);
        card.random.generateData(card.pepper, (short) 0, (short) 32);
        CardPin.derive(card, b, (short) (o + 24), card.salt, (short) 0);
        card.rsa.genKeyPair();
        card.issuerKey.setKey(b, (short) (o + 30), (short) 32);
        JCSystem.beginTransaction();
        Util.arrayCopy(card.work, (short) 64, card.pinVerifier, (short) 0, (short) 32);
        Util.arrayCopy(b, o, card.initialId, (short) 0, (short) 12);
        Util.arrayCopy(card.requestHash, (short) 0, card.initialHash, (short) 0, (short) 32);
        Util.arrayCopy(b, (short) (o + 12), card.cardId, (short) 0, (short) 12);
        Util.arrayCopy(b, (short) (o + 62), card.balance, (short) 0, (short) 8);
        card.points = importedPoints;
        card.attempts = 3; card.status = 1; card.pinRevision = 1; card.sequence = 1;
        card.initialized = true;
        JCSystem.commitTransaction();
        card.verified[0] = true;
        Util.arrayFillNonAtomic(card.work, (short) 0, (short) 128, (byte) 0);
    }

    static void verify(MemberCardApplet card, byte[] b, short id, short pin, byte ins) {
        card.requireInitialized();
        if (card.pending) ISOException.throwIt(MemberCardApplet.SW_PENDING);
        CardPin.checkPinFormat(b, pin);
        CardData.digest(card, b, id, (short) (pin + 6 - id), ins);
        boolean duplicate = card.hasVerifyResult && CardData.same(card.lastVerifyId, (short) 0, b, id, (short) 12);
        if (duplicate && (!CardData.same(card.lastVerifyHash, (short) 0, card.requestHash, (short) 0, (short) 32)
                || card.lastVerifyRevision != card.pinRevision)) ISOException.throwIt(MemberCardApplet.SW_PENDING);
        if (duplicate && card.lastVerifyStatus != ISO7816.SW_NO_ERROR) ISOException.throwIt(card.lastVerifyStatus);
        if (card.status != 1 || card.attempts == 0) ISOException.throwIt(MemberCardApplet.SW_BLOCKED);
        card.verified[0] = false;
        CardPin.derive(card, b, pin, card.salt, (short) 0);
        boolean correct = CardData.same(card.work, (short) 64, card.pinVerifier, (short) 0, (short) 32);
        if (!duplicate) {
            JCSystem.beginTransaction();
            card.attempts = correct ? (byte) 3 : (byte) (card.attempts - 1);
            if (card.attempts == 0) card.status = 2;
            card.lastVerifyStatus = correct ? ISO7816.SW_NO_ERROR : card.attempts == 0 ? MemberCardApplet.SW_BLOCKED : (short) (0x63c0 | card.attempts);
            Util.arrayCopy(b, id, card.lastVerifyId, (short) 0, (short) 12);
            Util.arrayCopy(card.requestHash, (short) 0, card.lastVerifyHash, (short) 0, (short) 32);
            card.lastVerifyRevision = card.pinRevision; card.hasVerifyResult = true;
            card.sequence++;
            JCSystem.commitTransaction();
        }
        Util.arrayFillNonAtomic(card.work, (short) 0, (short) 128, (byte) 0);
        if (!correct) { card.aesKey.clearKey(); card.profileKey.clearKey(); ISOException.throwIt(card.lastVerifyStatus); }
        card.verified[0] = true;
    }

    static void changePin(MemberCardApplet card, byte[] b, short length) {
        card.requireLength(length, (short) 28);
        short o = ISO7816.OFFSET_CDATA;
        CardData.digest(card, b, o, length, (byte) 0x24);
        if (CardWallet.replayed(card, b, o, (byte) 0x24)) return;
        card.requireNoPending();
        int expectedSequence = CardData.readInt(b, (short) (o + 12));
        boolean interruptedVerification = card.hasVerifyResult && card.lastVerifyStatus == ISO7816.SW_NO_ERROR
                && card.lastVerifyRevision == card.pinRevision && CardData.same(card.lastVerifyId, (short) 0, b, o, (short) 12)
                && expectedSequence >= 0 && card.sequence == expectedSequence + 1;
        if (expectedSequence != card.sequence && !interruptedVerification) ISOException.throwIt((short) 0x6a88);
        CardPin.checkPinFormat(b, (short) (o + 22));
        if (CardData.same(b, (short) (o + 16), b, (short) (o + 22), (short) 6)) ISOException.throwIt(ISO7816.SW_WRONG_DATA);
        // Successful verification may increment the sequence once; its request id is replayable.
        CardPin.verify(card, b, o, (short) (o + 16), (byte) 0x24);
        CardProfile.decryptProfile(card);
        card.random.generateData(card.work, (short) 128, (short) 16);
        CardPin.derive(card, b, (short) (o + 22), card.work, (short) 128);
        short n = CardProfile.encryptInactive(card, card.profileLength, card.work, (short) 128);
        CardData.digest(card, b, o, length, (byte) 0x24);
        CardWallet.prepareReceipt(card, (byte) 0x24, b, o, card.requestHash, card.balance, card.points, null, (short) 0, (short) 0, card.pinRevision + 1, (short) 0);
        JCSystem.beginTransaction();
        Util.arrayCopy(card.work, (short) 64, card.pinVerifier, (short) 0, (short) 32);
        Util.arrayCopy(card.work, (short) 128, card.salt, (short) 0, (short) 16);
        card.profileBank = (byte) (1 - card.profileBank); card.cipherLength = n; card.pinRevision++; card.profileVersion++;
        card.attempts = 3; card.hasVerifyResult = false;
        CardWallet.publishReceipt(card, (short) 0);
        JCSystem.commitTransaction();
        card.clearPlain(); Util.arrayFillNonAtomic(card.work, (short) 0, (short) 192, (byte) 0);
        card.verified[0] = false; card.aesKey.clearKey(); card.profileKey.clearKey();
    }
}
