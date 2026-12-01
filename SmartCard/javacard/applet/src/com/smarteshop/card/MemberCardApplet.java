package com.smarteshop.card;

import javacard.framework.APDU;
import javacard.framework.Applet;
import javacard.framework.ISO7816;
import javacard.framework.ISOException;
import javacard.framework.JCSystem;
import javacard.framework.SystemException;
import javacard.framework.Util;
import javacard.security.MessageDigest;
import javacard.security.RandomData;
import javacard.security.AESKey;
import javacard.security.HMACKey;
import javacard.security.KeyBuilder;
import javacard.security.KeyPair;
import javacard.security.Signature;
import javacardx.crypto.Cipher;

/**
 * Java Card Classic 3.0.5. PIN, AES, RSA, profile and wallet live in the applet.
 * Money is unsigned eight-byte big-endian, never Java long. Profile plaintext is
 * transient; inactive EEPROM banks are prepared before small atomic pointer flips.
 * A signed pending receipt must be acknowledged by the issuer before a new mutation.
 * Functional helpers share this applet state without changing its persisted field layout.
 */
public final class MemberCardApplet extends Applet {
    public static final byte INS_INITIALIZE = (byte) 0x10;
    public static final byte INS_INFO = (byte) 0x12;
    public static final byte INS_VERIFY = (byte) 0x20;
    public static final short MAX_PROFILE = 16384;
    static final short RECEIPT_HEADER = 102;
    static final short SW_PENDING = (short) 0x6985;
    static final short SW_BLOCKED = (short) 0x6983;
    final byte[] salt = new byte[16];
    final byte[] pepper = new byte[32];
    final byte[] pinVerifier = new byte[32];
    final byte[] cardId = new byte[12];
    final byte[] work;
    final boolean[] verified;
    final byte[] plain;
    final byte[] stage;
    final short[] stageLengths;
    final byte[] requestHash;
    final byte[] lastVerifyId = new byte[12];
    final byte[] lastVerifyHash = new byte[32];
    short lastVerifyStatus;
    int lastVerifyRevision;
    boolean hasVerifyResult;
    final byte[] cipherA = new byte[MAX_PROFILE + 16];
    final byte[] cipherB = new byte[MAX_PROFILE + 16];
    final byte[] ivA = new byte[16];
    final byte[] ivB = new byte[16];
    final byte[] macA = new byte[32];
    final byte[] macB = new byte[32];
    byte profileBank;
    short profileLength;
    short cipherLength;
    int profileVersion;
    final byte[] balance = new byte[8];
    int points;
    int sequence;
    int pinRevision;
    byte status;
    final byte[] receiptA = new byte[512];
    final byte[] receiptB = new byte[512];
    short receiptLength;
    byte receiptBank;
    boolean pending;
    final byte[] initialId = new byte[12];
    final byte[] initialHash = new byte[32];
    final byte[] adminNonce;
    final boolean[] nonceValid;
    final byte[] outputSignature;
    final byte[] authMessage;
    final KeyPair rsa;
    final AESKey aesKey;
    final HMACKey profileKey;
    final HMACKey issuerKey;
    final HMACKey issuerSessionKey;
    final Cipher cipher;
    final Signature profileMac;
    final Signature issuerMac;
    final Signature rsaSigner;
    final MessageDigest sha;
    final RandomData random;
    final CardCheckpoint checkpoint;
    boolean initialized;
    byte attempts;

    private MemberCardApplet() {
        work = JCSystem.makeTransientByteArray((short) 512, JCSystem.CLEAR_ON_DESELECT);
        verified = JCSystem.makeTransientBooleanArray((short) 1, JCSystem.CLEAR_ON_DESELECT);
        plain = allocatePlainBuffer();
        stage = JCSystem.makeTransientByteArray((short) 64, JCSystem.CLEAR_ON_DESELECT);
        stageLengths = JCSystem.makeTransientShortArray((short) 3, JCSystem.CLEAR_ON_DESELECT);
        requestHash = JCSystem.makeTransientByteArray((short) 32, JCSystem.CLEAR_ON_DESELECT);
        adminNonce = JCSystem.makeTransientByteArray((short) 16, JCSystem.CLEAR_ON_DESELECT);
        nonceValid = JCSystem.makeTransientBooleanArray((short) 1, JCSystem.CLEAR_ON_DESELECT);
        outputSignature = JCSystem.makeTransientByteArray((short) 256, JCSystem.CLEAR_ON_DESELECT);
        authMessage = JCSystem.makeTransientByteArray((short) 64, JCSystem.CLEAR_ON_DESELECT);
        sha = MessageDigest.getInstance(MessageDigest.ALG_SHA_256, false);
        random = RandomData.getInstance(RandomData.ALG_SECURE_RANDOM);
        rsa = new KeyPair(KeyPair.ALG_RSA_CRT, KeyBuilder.LENGTH_RSA_2048);
        aesKey = (AESKey) KeyBuilder.buildKey(KeyBuilder.TYPE_AES_TRANSIENT_DESELECT, KeyBuilder.LENGTH_AES_256, false);
        profileKey = (HMACKey) KeyBuilder.buildKey(KeyBuilder.TYPE_HMAC_TRANSIENT_DESELECT, (short) 256, false);
        issuerKey = (HMACKey) KeyBuilder.buildKey(KeyBuilder.TYPE_HMAC, (short) 256, false);
        issuerSessionKey = (HMACKey) KeyBuilder.buildKey(KeyBuilder.TYPE_HMAC_TRANSIENT_DESELECT, (short) 256, false);
        cipher = Cipher.getInstance(Cipher.ALG_AES_BLOCK_128_CBC_NOPAD, false);
        profileMac = Signature.getInstance(Signature.ALG_HMAC_SHA_256, false);
        issuerMac = Signature.getInstance(Signature.ALG_HMAC_SHA_256, false);
        rsaSigner = Signature.getInstance(Signature.ALG_RSA_SHA_256_PKCS1, false);
        checkpoint = new CardCheckpoint(this);
        attempts = (byte) 3;
        register();
    }

    private static byte[] allocatePlainBuffer() {
        try {
            return JCSystem.makeTransientByteArray((short) (MAX_PROFILE + 16), JCSystem.CLEAR_ON_DESELECT);
        } catch (SystemException error) {
            if (error.getReason() != SystemException.NO_TRANSIENT_SPACE) throw error;
            return JCSystem.makeTransientByteArray((short) 1040, JCSystem.CLEAR_ON_DESELECT);
        }
    }

    public static void install(byte[] data, short offset, byte length) {
        MemberCardApplet card = new MemberCardApplet();
        card.checkpoint.installParameters(data, offset, length);
    }

    public boolean select() {
        verified[0] = false;
        nonceValid[0] = false;
        stageLengths[2] = 0;
        return true;
    }

    public void process(APDU apdu) {
        if (selectingApplet()) return;
        CardApdu.process(this, apdu);
    }

    void requireLength(short actual, short expected) { if (actual != expected) ISOException.throwIt(ISO7816.SW_WRONG_LENGTH); }
    void requireInitialized() { if (!initialized) ISOException.throwIt(SW_PENDING); }
    void requireNoPending() { if (pending) ISOException.throwIt(SW_PENDING); }
    void requireAuthorized() {
        requireInitialized();
        if (status != 1 || attempts == 0) ISOException.throwIt(SW_BLOCKED);
        if (!verified[0]) ISOException.throwIt(ISO7816.SW_SECURITY_STATUS_NOT_SATISFIED);
    }
    void clearPlain() { Util.arrayFillNonAtomic(plain, (short) 0, (short) plain.length, (byte) 0); }
    byte[] activeCipher() { return profileBank == 0 ? cipherA : cipherB; }
    byte[] activeIv() { return profileBank == 0 ? ivA : ivB; }
    byte[] activeMac() { return profileBank == 0 ? macA : macB; }
    byte[] activeReceipt() { return receiptBank == 0 ? receiptA : receiptB; }
}
