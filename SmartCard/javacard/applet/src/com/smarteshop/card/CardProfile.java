package com.smarteshop.card;

import javacard.framework.ISO7816;
import javacard.framework.ISOException;
import javacard.framework.JCSystem;
import javacard.framework.Util;
import javacard.security.Signature;
import javacardx.crypto.Cipher;

/**
 * Stages profile data and encrypts it with AES-CBC plus HMAC-SHA-256.
 * Stateless helpers; all persistent and transient fields stay in MemberCardApplet.
 */
final class CardProfile {
    private CardProfile() {}

    static void beginProfile(MemberCardApplet card, byte[] b, short length) {
        card.requireAuthorized();
        card.requireLength(length, (short) 50);
        card.requireNoPending();
        short o = ISO7816.OFFSET_CDATA;
        if (CardData.readInt(b, (short) (o + 12)) != card.sequence) ISOException.throwIt(MemberCardApplet.SW_PENDING);
        short n = Util.getShort(b, (short) (o + 16));
        if (n < 0 || n > MemberCardApplet.MAX_PROFILE || n > card.plain.length - 16) {
            ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        }
        card.clearPlain();
        Util.arrayCopyNonAtomic(b, o, card.stage, (short) 0, length);
        card.stageLengths[0] = n; card.stageLengths[1] = 0; card.stageLengths[2] = 1;
    }

    static void appendProfile(MemberCardApplet card, byte[] b, short length) {
        card.requireAuthorized();
        if (card.stageLengths[2] != 1 || length < 3) ISOException.throwIt(MemberCardApplet.SW_PENDING);
        short offset = Util.getShort(b, ISO7816.OFFSET_CDATA);
        short count = (short) (length - 2);
        if (offset != card.stageLengths[1] || offset < 0 || offset + count > card.stageLengths[0]) ISOException.throwIt(ISO7816.SW_WRONG_DATA);
        Util.arrayCopyNonAtomic(b, (short) (ISO7816.OFFSET_CDATA + 2), card.plain, offset, count);
        card.stageLengths[1] += count;
    }

    static void commitProfile(MemberCardApplet card, byte[] b, short length) {
        card.requireLength(length, (short) 48);
        short o = ISO7816.OFFSET_CDATA;
        CardData.digest(card, b, o, length, (byte) 0x76);
        if (CardWallet.replayed(card, b, o, (byte) 0x76)) return;
        card.requireAuthorized(); card.requireNoPending();
        if (card.stageLengths[2] != 1 || card.stageLengths[1] != card.stageLengths[0]
                || !CardData.same(card.stage, (short) 0, b, o, (short) 16)
                || !CardData.same(card.stage, (short) 18, b, (short) (o + 16), (short) 32)
                || CardData.readInt(b, (short) (o + 12)) != card.sequence) ISOException.throwIt(MemberCardApplet.SW_PENDING);
        card.sha.doFinal(card.plain, (short) 0, card.stageLengths[0], card.work, (short) 160);
        if (!CardData.same(card.work, (short) 160, card.stage, (short) 18, (short) 32)) ISOException.throwIt(ISO7816.SW_WRONG_DATA);
        short newCipherLength = CardProfile.encryptInactive(card, card.stageLengths[0], card.salt, (short) 0);
        CardWallet.prepareReceipt(card, (byte) 0x76, b, o, card.requestHash, card.balance, card.points, null, (short) 0, (short) 0, card.pinRevision, (short) 0);
        JCSystem.beginTransaction();
        card.profileBank = (byte) (1 - card.profileBank);
        card.profileLength = card.stageLengths[0]; card.cipherLength = newCipherLength; card.profileVersion++;
        CardWallet.publishReceipt(card, (short) 0);
        JCSystem.commitTransaction();
        card.stageLengths[2] = 0; card.clearPlain();
    }

    static short encryptInactive(MemberCardApplet card, short n, byte[] newSalt, short saltOffset) {
        short padded = (short) (((n / 16) + 1) * 16);
        card.plain[n] = (byte) 0x80;
        Util.arrayFillNonAtomic(card.plain, (short) (n + 1), (short) (padded - n - 1), (byte) 0);
        byte[] target = card.profileBank == 0 ? card.cipherB : card.cipherA;
        byte[] iv = card.profileBank == 0 ? card.ivB : card.ivA;
        byte[] mac = card.profileBank == 0 ? card.macB : card.macA;
        card.random.generateData(iv, (short) 0, (short) 16);
        card.cipher.init(card.aesKey, Cipher.MODE_ENCRYPT, iv, (short) 0, (short) 16);
        short result = card.cipher.doFinal(card.plain, (short) 0, padded, target, (short) 0);
        card.profileMac.init(card.profileKey, Signature.MODE_SIGN);
        card.profileMac.update(newSalt, saltOffset, (short) 16);
        card.profileMac.update(iv, (short) 0, (short) 16);
        card.profileMac.sign(target, (short) 0, result, mac, (short) 0);
        return result;
    }

    static void decryptProfile(MemberCardApplet card) {
        if (card.profileVersion == 0) { card.clearPlain(); return; }
        card.profileMac.init(card.profileKey, Signature.MODE_VERIFY);
        card.profileMac.update(card.salt, (short) 0, (short) 16);
        card.profileMac.update(card.activeIv(), (short) 0, (short) 16);
        if (!card.profileMac.verify(card.activeCipher(), (short) 0, card.cipherLength, card.activeMac(), (short) 0, (short) 32)) ISOException.throwIt(ISO7816.SW_DATA_INVALID);
        card.cipher.init(card.aesKey, Cipher.MODE_DECRYPT, card.activeIv(), (short) 0, (short) 16);
        card.cipher.doFinal(card.activeCipher(), (short) 0, card.cipherLength, card.plain, (short) 0);
        if (card.plain[card.profileLength] != (byte) 0x80) ISOException.throwIt(ISO7816.SW_DATA_INVALID);
        for (short i = (short) (card.profileLength + 1); i < card.cipherLength; i++) if (card.plain[i] != 0) ISOException.throwIt(ISO7816.SW_DATA_INVALID);
    }
}
