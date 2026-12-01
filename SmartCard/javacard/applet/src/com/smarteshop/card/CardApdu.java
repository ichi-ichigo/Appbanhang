package com.smarteshop.card;

import javacard.framework.APDU;
import javacard.framework.ISO7816;
import javacard.framework.ISOException;
import javacard.framework.Util;
import javacard.security.RSAPublicKey;
import javacard.security.Signature;

/**
 * Receives APDU commands, dispatches operations and encodes responses.
 * Stateless helpers; all persistent and transient fields stay in MemberCardApplet.
 */
final class CardApdu {
    private CardApdu() {}

    static void process(MemberCardApplet card, APDU apdu) {
        byte[] buffer = apdu.getBuffer();
        if (buffer[ISO7816.OFFSET_CLA] != (byte) 0x80) ISOException.throwIt(ISO7816.SW_CLA_NOT_SUPPORTED);
        if (buffer[ISO7816.OFFSET_P2] != 0) ISOException.throwIt(ISO7816.SW_INCORRECT_P1P2);
        short length = apdu.setIncomingAndReceive();
        short expected = (short) (buffer[ISO7816.OFFSET_LC] & 0xff);
        while (length < expected) {
            short part = apdu.receiveBytes((short) (ISO7816.OFFSET_CDATA + length));
            if (part <= 0) ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
            length += part;
        }
        if (length != expected) ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        byte ins = buffer[ISO7816.OFFSET_INS];
        if (card.checkpoint.restoring() && ins != (byte) 0xe0) ISOException.throwIt(MemberCardApplet.SW_PENDING);
        if (buffer[ISO7816.OFFSET_P1] != 0 && ins != (byte) 0x14 && ins != (byte) 0x62 && ins != (byte) 0xe0) ISOException.throwIt(ISO7816.SW_INCORRECT_P1P2);
        switch (buffer[ISO7816.OFFSET_INS]) {
            case (byte) 0xe0:
                card.checkpoint.process(apdu, length);
                return;
            case MemberCardApplet.INS_INITIALIZE:
                CardPin.initialize(card, buffer, length);
                return;
            case MemberCardApplet.INS_INFO:
                CardApdu.info(card, apdu);
                return;
            case MemberCardApplet.INS_VERIFY:
                card.requireLength(length, (short) 18);
                CardPin.verify(card, buffer, ISO7816.OFFSET_CDATA, (short) (ISO7816.OFFSET_CDATA + 12), ins);
                return;
            case (byte) 0x14:
                card.requireInitialized();
                card.requireLength(length, (short) 4);
                short keyLength = buffer[ISO7816.OFFSET_P1] == 0
                        ? ((RSAPublicKey) card.rsa.getPublic()).getModulus(card.work, (short) 0)
                        : ((RSAPublicKey) card.rsa.getPublic()).getExponent(card.work, (short) 0);
                CardApdu.sendChunk(card, apdu, card.work, keyLength);
                return;
            case (byte) 0x1A:
                card.requireInitialized();
                card.requireLength(length, (short) 4);
                CardApdu.sendChunk(card, apdu, card.activeCipher(), card.cipherLength);
                return;
            case (byte) 0x24:
                CardPin.changePin(card, buffer, length);
                return;
            case (byte) 0x30:
            case (byte) 0x40:
                CardWallet.wallet(card, buffer, length, ins);
                return;
            case (byte) 0x50:
                card.requireAuthorized();
                Util.arrayCopyNonAtomic(card.balance, (short) 0, buffer, (short) 0, (short) 8);
                apdu.setOutgoingAndSend((short) 0, (short) 8);
                return;
            case (byte) 0x60:
                card.requireAuthorized();
                card.requireLength(length, (short) 32);
                card.authMessage[0] = 'S'; card.authMessage[1] = 'C'; card.authMessage[2] = 'A'; card.authMessage[3] = 1;
                Util.arrayCopyNonAtomic(card.cardId, (short) 0, card.authMessage, (short) 4, (short) 12);
                Util.arrayCopyNonAtomic(buffer, ISO7816.OFFSET_CDATA, card.authMessage, (short) 16, (short) 32);
                card.rsaSigner.init(card.rsa.getPrivate(), Signature.MODE_SIGN);
                card.rsaSigner.sign(card.authMessage, (short) 0, (short) 48, card.outputSignature, (short) 0);
                Util.arrayCopyNonAtomic(card.authMessage, (short) 0, buffer, (short) 0, (short) 48);
                apdu.setOutgoingAndSend((short) 0, (short) 48);
                return;
            case (byte) 0x61:
                card.requireAuthorized();
                card.requireLength(length, (short) 4);
                CardApdu.sendChunk(card, apdu, card.outputSignature, (short) 256);
                return;
            case (byte) 0x62:
                card.requireInitialized();
                card.requireLength(length, (short) 4);
                if (card.receiptLength == 0) ISOException.throwIt(ISO7816.SW_RECORD_NOT_FOUND);
                if (buffer[ISO7816.OFFSET_P1] == 0) CardApdu.sendChunk(card, apdu, card.activeReceipt(), card.receiptLength);
                else {
                    card.rsaSigner.init(card.rsa.getPrivate(), Signature.MODE_SIGN);
                    card.rsaSigner.sign(card.activeReceipt(), (short) 0, card.receiptLength, card.outputSignature, (short) 0);
                    CardApdu.sendChunk(card, apdu, card.outputSignature, (short) 256);
                }
                return;
            case (byte) 0x70:
                card.requireAuthorized();
                card.requireLength(length, (short) 4);
                CardProfile.decryptProfile(card);
                CardApdu.sendChunk(card, apdu, card.plain, card.profileLength);
                card.clearPlain();
                return;
            case (byte) 0x72:
                CardProfile.beginProfile(card, buffer, length);
                return;
            case (byte) 0x74:
                CardProfile.appendProfile(card, buffer, length);
                return;
            case (byte) 0x76:
                CardProfile.commitProfile(card, buffer, length);
                return;
            case (byte) 0x82:
                card.requireInitialized();
                card.random.generateData(card.adminNonce, (short) 0, (short) 16);
                card.nonceValid[0] = true;
                Util.arrayCopyNonAtomic(card.adminNonce, (short) 0, buffer, (short) 0, (short) 16);
                apdu.setOutgoingAndSend((short) 0, (short) 16);
                return;
            case (byte) 0x84:
                CardAdmin.admin(card, buffer, length);
                return;
            default:
                ISOException.throwIt(ISO7816.SW_INS_NOT_SUPPORTED);
        }
    }

    static void info(MemberCardApplet card, APDU apdu) {
        byte[] b = apdu.getBuffer();
        b[0] = 1; b[1] = card.initialized ? (byte) 1 : (byte) 0; b[2] = card.status; b[3] = card.attempts;
        CardData.putInt(b, (short) 4, card.sequence); CardData.putInt(b, (short) 8, card.pinRevision);
        Util.arrayCopyNonAtomic(card.balance, (short) 0, b, (short) 12, (short) 8);
        CardData.putInt(b, (short) 20, card.points);
        Util.arrayCopyNonAtomic(card.cardId, (short) 0, b, (short) 24, (short) 12);
        Util.setShort(b, (short) 36, card.profileLength); Util.setShort(b, (short) 38, card.cipherLength);
        CardData.putInt(b, (short) 40, card.profileVersion); b[44] = card.pending ? (byte) 1 : (byte) 0;
        Util.arrayFillNonAtomic(b, (short) 45, (short) 13, (byte) 0);
        if (card.receiptLength > 0) {
            Util.arrayCopyNonAtomic(card.activeReceipt(), (short) 14, b, (short) 45, (short) 12);
            b[57] = card.activeReceipt()[1];
        }
        Util.arrayCopyNonAtomic(card.salt, (short) 0, b, (short) 58, (short) 16);
        Util.arrayCopyNonAtomic(card.activeIv(), (short) 0, b, (short) 74, (short) 16);
        Util.arrayCopyNonAtomic(card.activeMac(), (short) 0, b, (short) 90, (short) 32);
        apdu.setOutgoingAndSend((short) 0, (short) 122);
    }

    static void sendChunk(MemberCardApplet card, APDU apdu, byte[] source, short total) {
        byte[] b = apdu.getBuffer();
        short offset = Util.getShort(b, ISO7816.OFFSET_CDATA);
        short count = Util.getShort(b, (short) (ISO7816.OFFSET_CDATA + 2));
        if (offset < 0 || offset > total || count <= 0 || count > 240) ISOException.throwIt(ISO7816.SW_WRONG_DATA);
        if (offset + count > total) count = (short) (total - offset);
        Util.arrayCopyNonAtomic(source, offset, b, (short) 0, count);
        apdu.setOutgoingAndSend((short) 0, count);
    }
}
