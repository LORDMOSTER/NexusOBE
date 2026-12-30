package com.nandhatech.nexusobe.exception;

import java.time.OffsetDateTime;

public class PaperSealedException extends RuntimeException {
    private final String code = "PAPER_SEALED";
    private final OffsetDateTime releaseAt;
    private final String releaseAtDisplay;
    private final boolean authorizedForReasonUnlock;

    public PaperSealedException(String message,
                                OffsetDateTime releaseAt,
                                String releaseAtDisplay,
                                boolean authorizedForReasonUnlock) {
        super(message);
        this.releaseAt = releaseAt;
        this.releaseAtDisplay = releaseAtDisplay;
        this.authorizedForReasonUnlock = authorizedForReasonUnlock;
    }

    public String getCode() { return code; }
    public OffsetDateTime getReleaseAt() { return releaseAt; }
    public String getReleaseAtDisplay() { return releaseAtDisplay; }
    public boolean isAuthorizedForReasonUnlock() { return authorizedForReasonUnlock; }
}
