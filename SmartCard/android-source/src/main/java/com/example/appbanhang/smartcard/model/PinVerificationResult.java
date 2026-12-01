package com.example.appbanhang.smartcard.model;

/** Display-only result returned by the applet; Android does not verify or mutate a card PIN. */
public final class PinVerificationResult {
    public enum Status { SUCCESS, WRONG_PIN, CARD_LOCKED }
    private final Status status;
    private final int remainingAttempts;
    private final String message;

    public PinVerificationResult(Status status, int remainingAttempts, String message) {
        this.status = status;
        this.remainingAttempts = remainingAttempts;
        this.message = message;
    }
    public Status getStatus() { return status; }
    public int getRemainingAttempts() { return remainingAttempts; }
    public String getMessage() { return message; }
    public boolean isSuccess() { return status == Status.SUCCESS; }
    public boolean isLocked() { return status == Status.CARD_LOCKED; }
}
