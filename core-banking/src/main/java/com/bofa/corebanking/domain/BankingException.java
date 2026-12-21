package com.bofa.corebanking.domain;

/** Business rule violation with a stable error code returned to channels (NSF, LIMIT_EXCEEDED, ...). */
public class BankingException extends RuntimeException {

    private final String code;
    private final int httpStatus;
    private final String transferId;

    public BankingException(String code, int httpStatus, String message) {
        this(code, httpStatus, message, null);
    }

    private BankingException(String code, int httpStatus, String message, String transferId) {
        super(message);
        this.code = code;
        this.httpStatus = httpStatus;
        this.transferId = transferId;
    }

    /** Idempotency key replay: carries the transfer that was posted for the key. */
    public static BankingException duplicate(String transferId) {
        return new BankingException("DUPLICATE", 409, "Transfer already submitted as " + transferId, transferId);
    }

    public static BankingException notFound(String what) {
        return new BankingException("ACCOUNT_NOT_FOUND", 404, what + " not found");
    }

    public String getCode() {
        return code;
    }

    public int getHttpStatus() {
        return httpStatus;
    }

    public String getTransferId() {
        return transferId;
    }
}
