package com.smarteshop.card;

import javacard.framework.APDU;
import javacard.framework.ISO7816;
import javacard.framework.ISOException;
import javacard.framework.JCSystem;
import javacard.framework.Util;
import javacard.security.AESKey;
import javacard.security.KeyBuilder;
import javacard.security.RSAPublicKey;
import javacard.security.RSAPrivateCrtKey;
import javacard.security.Signature;
import javacardx.crypto.Cipher;

/** Authenticated encrypted simulator EEPROM backup. Never part of member-facing APDUs. */
final class CardCheckpoint {
    private static final byte[] DOMAIN = {'S', 'C', 'C', 'H', 'K', '1'};
    private static final short CHUNK = 112;
    private static final short END_TAG = 42;
    private final MemberCardApplet card;
    private final byte[] secret = new byte[64];
    private final byte[] nonce;
    private final boolean[] valid;
    private final AESKey encryptionKey;
    private final Cipher encryption;
    private final short[] rsaLengths = new short[7];
    private boolean configured;
    private boolean importing;
    private boolean restoredInitialized;
    private boolean hasRsa;
    private boolean hasIssuer;
    private short nextTag;
    private short nextOffset;

    CardCheckpoint(MemberCardApplet owner) {
        card = owner;
        nonce = JCSystem.makeTransientByteArray((short) 16, JCSystem.CLEAR_ON_DESELECT);
        valid = JCSystem.makeTransientBooleanArray((short) 1, JCSystem.CLEAR_ON_DESELECT);
        encryptionKey = (AESKey) KeyBuilder.buildKey(KeyBuilder.TYPE_AES_TRANSIENT_DESELECT,
                KeyBuilder.LENGTH_AES_256, false);
        encryption = Cipher.getInstance(Cipher.ALG_AES_BLOCK_128_CBC_NOPAD, false);
    }

    boolean restoring() { return importing; }

    void installParameters(byte[] data, short offset, byte length) {
        short count = (short) (length & 0xff);
        if (count == 0) return;
        short end = (short) (offset + count);
        short cursor = offset;
        cursor = (short) (cursor + 1 + (data[cursor] & 0xff));
        if (cursor >= end) ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        cursor = (short) (cursor + 1 + (data[cursor] & 0xff));
        if (cursor >= end) ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        short supplied = (short) (data[cursor++] & 0xff);
        if (cursor + supplied != end) ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        if (supplied != 0) configure(data, cursor, supplied);
    }

    private void configure(byte[] source, short offset, short length) {
        if (configured || importing || card.initialized) ISOException.throwIt(MemberCardApplet.SW_PENDING);
        card.requireLength(length, (short) 64);
        JCSystem.beginTransaction();
        Util.arrayCopy(source, offset, secret, (short) 0, (short) 64);
        configured = true;
        JCSystem.commitTransaction();
    }

    void process(APDU apdu, short length) {
        byte[] b = apdu.getBuffer();
        byte operation = b[ISO7816.OFFSET_P1];
        if (operation == 0) {
            configure(b, ISO7816.OFFSET_CDATA, length);
            return;
        }
        if (!configured) ISOException.throwIt(ISO7816.SW_SECURITY_STATUS_NOT_SATISFIED);
        if (operation == 1) {
            card.requireLength(length, (short) 0);
            card.random.generateData(nonce, (short) 0, (short) 16);
            valid[0] = true;
            Util.arrayCopyNonAtomic(nonce, (short) 0, b, (short) 0, (short) 16);
            apdu.setOutgoingAndSend((short) 0, (short) 16);
            return;
        }
        if (!valid[0]) ISOException.throwIt(ISO7816.SW_SECURITY_STATUS_NOT_SATISFIED);
        try {
            if (operation == 2) exportChunk(apdu, length);
            else if (operation == 3) importChunk(b, length);
            else if (operation == 4) finish(b, length);
            else ISOException.throwIt(ISO7816.SW_INCORRECT_P1P2);
        } finally {
            Util.arrayFillNonAtomic(card.work, (short) 0, (short) card.work.length, (byte) 0);
            card.issuerSessionKey.clearKey();
            encryptionKey.clearKey();
        }
    }

    private void authenticate(byte mode, byte[] data, short offset, short length, byte[] expected, short macOffset) {
        sign(mode, data, offset, length);
        if (!CardData.same(card.work, (short) 416, expected, macOffset, (short) 32)) {
            ISOException.throwIt(ISO7816.SW_SECURITY_STATUS_NOT_SATISFIED);
        }
    }

    private void sign(byte mode, byte[] data, short offset, short length) {
        Util.arrayCopyNonAtomic(secret, (short) 32, card.work, (short) 384, (short) 32);
        card.issuerSessionKey.setKey(card.work, (short) 384, (short) 32);
        card.issuerMac.init(card.issuerSessionKey, Signature.MODE_SIGN);
        card.issuerMac.update(DOMAIN, (short) 0, (short) DOMAIN.length);
        card.issuerMac.update(nonce, (short) 0, (short) nonce.length);
        card.work[351] = mode;
        card.issuerMac.update(card.work, (short) 351, (short) 1);
        card.issuerMac.sign(data, offset, length, card.work, (short) 416);
    }

    private void crypt(byte mode, byte[] iv, short ivOffset, short length) {
        Util.arrayCopyNonAtomic(secret, (short) 0, card.work, (short) 352, (short) 32);
        encryptionKey.setKey(card.work, (short) 352);
        encryption.init(encryptionKey, mode, iv, ivOffset, (short) 16);
        if (mode == Cipher.MODE_ENCRYPT) encryption.doFinal(card.work, (short) 0, length, card.work, (short) 128);
        else encryption.doFinal(card.work, (short) 128, length, card.work, (short) 0);
    }

    private void exportChunk(APDU apdu, short length) {
        if (importing) ISOException.throwIt(MemberCardApplet.SW_PENDING);
        card.requireLength(length, (short) 38);
        byte[] b = apdu.getBuffer();
        short o = ISO7816.OFFSET_CDATA;
        authenticate((byte) 2, b, o, (short) 6, b, (short) (o + 6));
        short tag = (short) (b[o] & 0xff);
        short total = Util.getShort(b, (short) (o + 1));
        short offset = Util.getShort(b, (short) (o + 3));
        short count = (short) (b[(short) (o + 5)] & 0xff);
        checkRange(tag, total, offset, count);
        readField(tag, offset, count);
        short padded = (short) (((count / 16) + 1) * 16);
        card.work[count] = (byte) 0x80;
        Util.arrayFillNonAtomic(card.work, (short) (count + 1), (short) (padded - count - 1), (byte) 0);
        card.random.generateData(card.work, (short) 256, (short) 16);
        crypt(Cipher.MODE_ENCRYPT, card.work, (short) 256, padded);
        Util.arrayCopyNonAtomic(b, o, b, (short) 0, (short) 6);
        Util.arrayCopyNonAtomic(card.work, (short) 256, b, (short) 6, (short) 16);
        Util.arrayCopyNonAtomic(card.work, (short) 128, b, (short) 22, padded);
        short bodyLength = (short) (22 + padded);
        sign((byte) 0x12, b, (short) 0, bodyLength);
        Util.arrayCopyNonAtomic(card.work, (short) 416, b, bodyLength, (short) 32);
        apdu.setOutgoingAndSend((short) 0, (short) (bodyLength + 32));
    }

    private void importChunk(byte[] b, short length) {
        if (card.initialized) ISOException.throwIt(MemberCardApplet.SW_PENDING);
        short o = ISO7816.OFFSET_CDATA;
        if (length < 70) ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        short tag = (short) (b[o] & 0xff);
        short total = Util.getShort(b, (short) (o + 1));
        short offset = Util.getShort(b, (short) (o + 3));
        short count = (short) (b[(short) (o + 5)] & 0xff);
        short padded = (short) (((count / 16) + 1) * 16);
        if (count <= 0 || count > CHUNK || length != 54 + padded) ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        authenticate((byte) 3, b, o, (short) (22 + padded), b, (short) (o + 22 + padded));
        boolean restart = tag == 0 && offset == 0;
        if (!restart && (tag != nextTag || offset != nextOffset)) ISOException.throwIt(MemberCardApplet.SW_PENDING);
        checkRange(tag, total, offset, count);
        Util.arrayCopyNonAtomic(b, (short) (o + 22), card.work, (short) 128, padded);
        crypt(Cipher.MODE_DECRYPT, b, (short) (o + 6), padded);
        if (card.work[count] != (byte) 0x80) ISOException.throwIt(ISO7816.SW_WRONG_DATA);
        for (short i = (short) (count + 1); i < padded; i++) if (card.work[i] != 0) ISOException.throwIt(ISO7816.SW_WRONG_DATA);
        if (restart) {
            importing = true;
            restoredInitialized = false;
            nextTag = 0;
            nextOffset = 0;
            card.rsa.getPublic().clearKey();
            card.rsa.getPrivate().clearKey();
            card.issuerKey.clearKey();
            card.clearPlain();
        }
        writeField(tag, offset, count, total);
        nextOffset += count;
        if (nextOffset == total) {
            nextOffset = 0;
            nextTag++;
            if (nextTag == 34 && !hasRsa) nextTag = hasIssuer ? (short) 41 : END_TAG;
            if (nextTag == 41 && !hasIssuer) nextTag = END_TAG;
        }
    }

    private void finish(byte[] b, short length) {
        card.requireLength(length, (short) 32);
        authenticate((byte) 4, b, ISO7816.OFFSET_CDATA, (short) 0, b, ISO7816.OFFSET_CDATA);
        if (!importing || nextTag != END_TAG || nextOffset != 0) ISOException.throwIt(MemberCardApplet.SW_PENDING);
        if (card.profileLength < 0 || card.profileLength > MemberCardApplet.MAX_PROFILE
                || card.cipherLength < 0 || card.cipherLength > card.cipherA.length
                || card.profileBank < 0 || card.profileBank > 1 || card.receiptBank < 0 || card.receiptBank > 1
                || card.receiptLength < 0 || card.receiptLength > card.receiptA.length
                || card.attempts < 0 || card.attempts > 3
                || (restoredInitialized && (!hasRsa || !hasIssuer))) ISOException.throwIt(ISO7816.SW_WRONG_DATA);
        card.clearPlain();
        JCSystem.beginTransaction();
        card.initialized = restoredInitialized;
        importing = false;
        JCSystem.commitTransaction();
        valid[0] = false;
    }

    private void checkRange(short tag, short total, short offset, short count) {
        if (count <= 0 || count > CHUNK || offset < 0 || total <= 0 || offset + count > total) ISOException.throwIt(ISO7816.SW_WRONG_DATA);
        short expected = fieldLength(tag);
        if (total != expected) ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        if (tag > 0 && tag <= 33 && array(tag) == null && (offset != 0 || count != total)) {
            ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        }
    }

    private short fieldLength(short tag) {
        if (tag == 0) return 17;
        if (tag >= 34 && tag <= 40) {
            if (importing) return rsaLengths[(short) (tag - 34)];
            return rsaPart(tag);
        }
        if (tag == 41) return 32;
        switch (tag) {
            case 1: return 16;
            case 2: return 32;
            case 3: return 32;
            case 4: return 12;
            case 5: return 12;
            case 6: return 32;
            case 7: return 2;
            case 8: return 4;
            case 9: return 1;
            case 10: return 16400;
            case 11: return 16400;
            case 12: return 16;
            case 13: return 16;
            case 14: return 32;
            case 15: return 32;
            case 16: return 1;
            case 17: return 2;
            case 18: return 2;
            case 19: return 4;
            case 20: return 8;
            case 21: return 4;
            case 22: return 4;
            case 23: return 4;
            case 24: return 1;
            case 25: return 512;
            case 26: return 512;
            case 27: return 2;
            case 28: return 1;
            case 29: return 1;
            case 30: return 12;
            case 31: return 32;
            case 32: return 1;
            case 33: return 1;
            default: ISOException.throwIt(ISO7816.SW_WRONG_DATA); return 0;
        }
    }

    private byte[] array(short tag) {
        switch (tag) {
            case 1: return card.salt;
            case 2: return card.pepper;
            case 3: return card.pinVerifier;
            case 4: return card.cardId;
            case 5: return card.lastVerifyId;
            case 6: return card.lastVerifyHash;
            case 10: return card.cipherA;
            case 11: return card.cipherB;
            case 12: return card.ivA;
            case 13: return card.ivB;
            case 14: return card.macA;
            case 15: return card.macB;
            case 20: return card.balance;
            case 25: return card.receiptA;
            case 26: return card.receiptB;
            case 30: return card.initialId;
            case 31: return card.initialHash;
            default: return null;
        }
    }

    private void readField(short tag, short offset, short count) {
        if (tag == 0) {
            card.work[464] = 1;
            boolean ready = card.rsa.getPublic().isInitialized() && card.rsa.getPrivate().isInitialized();
            card.work[465] = ready ? (byte) 1 : (byte) 0;
            card.work[466] = card.issuerKey.isInitialized() ? (byte) 1 : (byte) 0;
            for (short i = 0; i < 7; i++) {
                short size = ready ? rsaPart((short) (34 + i)) : 0;
                Util.setShort(card.work, (short) (467 + i * 2), size);
            }
            Util.arrayCopyNonAtomic(card.work, (short) (464 + offset), card.work, (short) 0, count);
            return;
        }
        if (tag >= 34 && tag <= 40) {
            rsaPart(tag);
            Util.arrayCopyNonAtomic(card.work, offset, card.work, (short) 0, count);
            return;
        }
        if (tag == 41) {
            card.issuerKey.getKey(card.work, (short) 0);
            Util.arrayCopyNonAtomic(card.work, offset, card.work, (short) 0, count);
            return;
        }
        byte[] source = array(tag);
        if (source != null) {
            Util.arrayCopyNonAtomic(source, offset, card.work, (short) 0, count);
            return;
        }
        switch (tag) {
            case 7: Util.setShort(card.work, (short) 0, card.lastVerifyStatus); return;
            case 8: CardData.putInt(card.work, (short) 0, card.lastVerifyRevision); return;
            case 9: card.work[0] = card.hasVerifyResult ? (byte) 1 : (byte) 0; return;
            case 16: card.work[0] = card.profileBank; return;
            case 17: Util.setShort(card.work, (short) 0, card.profileLength); return;
            case 18: Util.setShort(card.work, (short) 0, card.cipherLength); return;
            case 19: CardData.putInt(card.work, (short) 0, card.profileVersion); return;
            case 21: CardData.putInt(card.work, (short) 0, card.points); return;
            case 22: CardData.putInt(card.work, (short) 0, card.sequence); return;
            case 23: CardData.putInt(card.work, (short) 0, card.pinRevision); return;
            case 24: card.work[0] = card.status; return;
            case 27: Util.setShort(card.work, (short) 0, card.receiptLength); return;
            case 28: card.work[0] = card.receiptBank; return;
            case 29: card.work[0] = card.pending ? (byte) 1 : (byte) 0; return;
            case 32: card.work[0] = card.initialized ? (byte) 1 : (byte) 0; return;
            case 33: card.work[0] = card.attempts; return;
            default: ISOException.throwIt(ISO7816.SW_WRONG_DATA);
        }
    }

    private void writeField(short tag, short offset, short count, short total) {
        if (tag == 0) {
            if (offset != 0 || count != 17 || card.work[0] != 1
                    || card.work[1] < 0 || card.work[1] > 1 || card.work[2] < 0 || card.work[2] > 1) ISOException.throwIt(ISO7816.SW_WRONG_DATA);
            hasRsa = card.work[1] == 1;
            hasIssuer = card.work[2] == 1;
            for (short i = 0; i < 7; i++) {
                short size = Util.getShort(card.work, (short) (3 + i * 2));
                if (hasRsa && (size <= 0 || size > 256)) ISOException.throwIt(ISO7816.SW_WRONG_DATA);
                rsaLengths[i] = size;
            }
            return;
        }
        if (tag >= 34 && tag <= 40) {
            Util.arrayCopyNonAtomic(card.work, (short) 0, card.plain, offset, count);
            if (offset + count == total) {
                putRsa(tag, total);
                Util.arrayFillNonAtomic(card.plain, (short) 0, total, (byte) 0);
            }
            return;
        }
        if (tag == 41) {
            if (offset != 0 || count != 32) ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
            card.issuerKey.setKey(card.work, (short) 0, (short) 32);
            return;
        }
        byte[] target = array(tag);
        if (target != null) {
            Util.arrayCopyNonAtomic(card.work, (short) 0, target, offset, count);
            return;
        }
        if (offset != 0 || count != total) ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        switch (tag) {
            case 7: card.lastVerifyStatus = Util.getShort(card.work, (short) 0); return;
            case 8: card.lastVerifyRevision = CardData.readInt(card.work, (short) 0); return;
            case 9: card.hasVerifyResult = card.work[0] != 0; return;
            case 16: card.profileBank = card.work[0]; return;
            case 17: card.profileLength = Util.getShort(card.work, (short) 0); return;
            case 18: card.cipherLength = Util.getShort(card.work, (short) 0); return;
            case 19: card.profileVersion = CardData.readInt(card.work, (short) 0); return;
            case 21: card.points = CardData.readInt(card.work, (short) 0); return;
            case 22: card.sequence = CardData.readInt(card.work, (short) 0); return;
            case 23: card.pinRevision = CardData.readInt(card.work, (short) 0); return;
            case 24: card.status = card.work[0]; return;
            case 27: card.receiptLength = Util.getShort(card.work, (short) 0); return;
            case 28: card.receiptBank = card.work[0]; return;
            case 29: card.pending = card.work[0] != 0; return;
            case 32: restoredInitialized = card.work[0] != 0; return;
            case 33: card.attempts = card.work[0]; return;
            default: ISOException.throwIt(ISO7816.SW_WRONG_DATA);
        }
    }

    private short rsaPart(short tag) {
        RSAPublicKey pub = (RSAPublicKey) card.rsa.getPublic();
        RSAPrivateCrtKey key = (RSAPrivateCrtKey) card.rsa.getPrivate();
        switch (tag) {
            case 34: return pub.getModulus(card.work, (short) 0);
            case 35: return pub.getExponent(card.work, (short) 0);
            case 36: return key.getP(card.work, (short) 0);
            case 37: return key.getQ(card.work, (short) 0);
            case 38: return key.getDP1(card.work, (short) 0);
            case 39: return key.getDQ1(card.work, (short) 0);
            case 40: return key.getPQ(card.work, (short) 0);
            default: ISOException.throwIt(ISO7816.SW_WRONG_DATA); return 0;
        }
    }

    private void putRsa(short tag, short total) {
        RSAPublicKey pub = (RSAPublicKey) card.rsa.getPublic();
        RSAPrivateCrtKey key = (RSAPrivateCrtKey) card.rsa.getPrivate();
        switch (tag) {
            case 34: pub.setModulus(card.plain, (short) 0, total); return;
            case 35: pub.setExponent(card.plain, (short) 0, total); return;
            case 36: key.setP(card.plain, (short) 0, total); return;
            case 37: key.setQ(card.plain, (short) 0, total); return;
            case 38: key.setDP1(card.plain, (short) 0, total); return;
            case 39: key.setDQ1(card.plain, (short) 0, total); return;
            case 40: key.setPQ(card.plain, (short) 0, total); return;
            default: ISOException.throwIt(ISO7816.SW_WRONG_DATA);
        }
    }
}
