package com.example.appbanhang.smartcard.model;

import java.io.Serializable;

/**
 * Model đại diện cho Thẻ thành viên ảo (Virtual Smart Card).
 * Tuân thủ đặc tả an toàn thông tin đồ án:
 * - Applet quản lý PIN; pinHash/pinSalt chỉ để đọc dữ liệu thẻ cũ khi chuyển.
 * - Kiểm soát số lần nhập sai (failedAttempts / maxAttempts).
 * - Lưu trạng thái thẻ (ACTIVE, BLOCKED, REVOKED).
 * - Tích hợp ví số dư mô phỏng và khóa công khai RSA.
 */
public class VirtualCard implements Serializable {
    public static final String STATUS_ACTIVE = "ACTIVE";
    public static final String STATUS_BLOCKED = "BLOCKED";
    public static final String STATUS_REVOKED = "REVOKED";

    public static final String TIER_STANDARD = "STANDARD";
    public static final String TIER_SILVER = "SILVER";
    public static final String TIER_GOLD = "GOLD";
    public static final String TIER_PLATINUM = "PLATINUM";

    private String cardId;           // Mã thẻ duy nhất (e.g. CARD-2026-XXXX)
    private String customerId;       // UID tài khoản người dùng
    private String customerName;     // Họ tên hiển thị trên thẻ
    private String status;           // ACTIVE, BLOCKED, REVOKED
    private String memberTier;       // Hạng thành viên
    private long balance;            // Số dư ví mô phỏng (VND)
    private int rewardPoints;        // Điểm thưởng tích lũy

    // Mật mã & Xác thực PIN (Không bao giờ lưu PIN thô)
    private String pinHash;          // PBKDF2-HMAC-SHA256 verifier (Base64)
    private String pinSalt;          // Salt ngẫu nhiên dạng Base64
    // Legacy records used 10,000 PBKDF2 rounds. Persist the parameter so existing
    // cards remain decryptable/verifiable after the security baseline increases.
    private int pinKdfIterations = 10000;
    private int failedAttempts;      // Số lần nhập sai PIN liên tiếp
    private int maxAttempts;         // Giới hạn nhập sai (mặc định 3)
    private long lockedAt;           // Thời điểm bị khóa (nếu có)

    // Khóa công khai RSA của thẻ (phục vụ xác thực giao dịch)
    private String rsaPublicKey;     // RSA Public Key (Base64/PEM)

    // Dữ liệu cá nhân mã hóa AES (Hồ sơ nhạy cảm)
    private String encryptedProfile; // Ciphertext Base64; profileAlgorithm xác định định dạng applet.
    private String aesNonce;         // Nonce/IV của AES (Base64)
    private String aesSalt;          // Salt cho KDF của AES (Base64)
    private int aesKdfIterations = 10000;

    private long issuedAt;           // Ngày phát hành
    private long updatedAt;          // Ngày cập nhật gần nhất
    private boolean simulationMode;
    private String lastTransactionId = "";

    private String cardEngine = "";
    private String runtimeEngine = "";
    private String keyFingerprint = "";
    private String profileMac = "";
    private String profileAlgorithm = "";
    private String pinKdf = "";
    private String predecessorCardId = "";
    private String lastOperationId = "";
    private long pinRevision;
    private long cardSequence;
    private long profileVersion;

    @com.google.firebase.firestore.Exclude
    public boolean isJavaCard() { return "JAVACARD".equals(cardEngine); }

    public String getCardEngine() { return cardEngine; }
    public void setCardEngine(String value) { cardEngine = value; }
    public String getRuntimeEngine() { return runtimeEngine; }
    public void setRuntimeEngine(String value) { runtimeEngine = value; }
    public String getKeyFingerprint() { return keyFingerprint; }
    public void setKeyFingerprint(String value) { keyFingerprint = value; }
    public String getProfileMac() { return profileMac; }
    public void setProfileMac(String value) { profileMac = value; }
    public String getProfileAlgorithm() { return profileAlgorithm; }
    public void setProfileAlgorithm(String value) { profileAlgorithm = value; }
    public String getPinKdf() { return pinKdf; }
    public void setPinKdf(String value) { pinKdf = value; }
    public String getPredecessorCardId() { return predecessorCardId; }
    public void setPredecessorCardId(String value) { predecessorCardId = value; }
    public String getLastOperationId() { return lastOperationId; }
    public void setLastOperationId(String value) { lastOperationId = value; }
    public long getPinRevision() { return pinRevision; }
    public void setPinRevision(long value) { pinRevision = value; }
    public long getCardSequence() { return cardSequence; }
    public void setCardSequence(long value) { cardSequence = value; }
    public long getProfileVersion() { return profileVersion; }
    public void setProfileVersion(long value) { profileVersion = value; }

    public void copyFrom(VirtualCard source) {
        cardId = source.cardId;
        customerId = source.customerId;
        customerName = source.customerName;
        status = source.status;
        memberTier = source.memberTier;
        balance = source.balance;
        rewardPoints = source.rewardPoints;
        pinHash = source.pinHash;
        pinSalt = source.pinSalt;
        pinKdfIterations = source.pinKdfIterations;
        failedAttempts = source.failedAttempts;
        maxAttempts = source.maxAttempts;
        lockedAt = source.lockedAt;
        rsaPublicKey = source.rsaPublicKey;
        encryptedProfile = source.encryptedProfile;
        aesNonce = source.aesNonce;
        aesSalt = source.aesSalt;
        aesKdfIterations = source.aesKdfIterations;
        issuedAt = source.issuedAt;
        updatedAt = source.updatedAt;
        simulationMode = source.simulationMode;
        lastTransactionId = source.lastTransactionId;
        cardEngine = source.cardEngine;
        runtimeEngine = source.runtimeEngine;
        keyFingerprint = source.keyFingerprint;
        profileMac = source.profileMac;
        profileAlgorithm = source.profileAlgorithm;
        pinKdf = source.pinKdf;
        predecessorCardId = source.predecessorCardId;
        lastOperationId = source.lastOperationId;
        pinRevision = source.pinRevision;
        cardSequence = source.cardSequence;
        profileVersion = source.profileVersion;
    }

    public VirtualCard() {
        this.status = STATUS_ACTIVE;
        this.memberTier = TIER_STANDARD;
        this.balance = 0L;
        this.rewardPoints = 0;
        this.failedAttempts = 0;
        this.maxAttempts = 3;
        this.issuedAt = System.currentTimeMillis();
        this.updatedAt = System.currentTimeMillis();
    }

    public VirtualCard(String cardId, String customerId, String customerName) {
        this();
        this.cardId = cardId;
        this.customerId = customerId;
        this.customerName = customerName;
    }

    public String getCardId() {
        return cardId;
    }

    public void setCardId(String cardId) {
        this.cardId = cardId;
    }

    public String getCustomerId() {
        return customerId;
    }

    public void setCustomerId(String customerId) {
        this.customerId = customerId;
    }

    public String getCustomerName() {
        return customerName;
    }

    public void setCustomerName(String customerName) {
        this.customerName = customerName;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getMemberTier() {
        return memberTier;
    }

    public void setMemberTier(String memberTier) {
        this.memberTier = memberTier;
    }

    public long getBalance() {
        return balance;
    }

    public void setBalance(long balance) {
        this.balance = balance;
    }

    public int getRewardPoints() {
        return rewardPoints;
    }

    public void setRewardPoints(int rewardPoints) {
        this.rewardPoints = rewardPoints;
    }

    public String getPinHash() {
        return pinHash;
    }

    public void setPinHash(String pinHash) {
        this.pinHash = pinHash;
    }

    public String getPinSalt() {
        return pinSalt;
    }

    public void setPinSalt(String pinSalt) {
        this.pinSalt = pinSalt;
    }

    public int getPinKdfIterations() {
        return pinKdfIterations;
    }

    public void setPinKdfIterations(int pinKdfIterations) {
        this.pinKdfIterations = pinKdfIterations;
    }

    public int getFailedAttempts() {
        return failedAttempts;
    }

    public void setFailedAttempts(int failedAttempts) {
        this.failedAttempts = failedAttempts;
    }

    public int getMaxAttempts() {
        return maxAttempts;
    }

    public void setMaxAttempts(int maxAttempts) {
        this.maxAttempts = maxAttempts;
    }

    public long getLockedAt() {
        return lockedAt;
    }

    public void setLockedAt(long lockedAt) {
        this.lockedAt = lockedAt;
    }

    public String getRsaPublicKey() {
        return rsaPublicKey;
    }

    public void setRsaPublicKey(String rsaPublicKey) {
        this.rsaPublicKey = rsaPublicKey;
    }

    public String getEncryptedProfile() {
        return encryptedProfile;
    }

    public void setEncryptedProfile(String encryptedProfile) {
        this.encryptedProfile = encryptedProfile;
    }

    public String getAesNonce() {
        return aesNonce;
    }

    public void setAesNonce(String aesNonce) {
        this.aesNonce = aesNonce;
    }

    public String getAesSalt() {
        return aesSalt;
    }

    public void setAesSalt(String aesSalt) {
        this.aesSalt = aesSalt;
    }

    public int getAesKdfIterations() {
        return aesKdfIterations;
    }

    public void setAesKdfIterations(int aesKdfIterations) {
        this.aesKdfIterations = aesKdfIterations;
    }

    public long getIssuedAt() {
        return issuedAt;
    }

    public void setIssuedAt(long issuedAt) {
        this.issuedAt = issuedAt;
    }

    public long getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(long updatedAt) {
        this.updatedAt = updatedAt;
    }

    public boolean isBlocked() {
        return STATUS_BLOCKED.equalsIgnoreCase(this.status);
    }

    public boolean isActive() {
        return STATUS_ACTIVE.equalsIgnoreCase(this.status);
    }

    public boolean isSimulationMode() {
        return simulationMode;
    }

    public void setSimulationMode(boolean simulationMode) {
        this.simulationMode = simulationMode;
    }

    public String getLastTransactionId() {
        return lastTransactionId;
    }

    public void setLastTransactionId(String lastTransactionId) {
        this.lastTransactionId = lastTransactionId;
    }
}
