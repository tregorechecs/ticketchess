package com.github.gcolin.event;

public enum EventOptionType {
    FFE_ID,
    FFE_PASSWORD,
    MAX_ELO,
    MIN_ELO,
    MAX_SUBSCRIPTIONS,
    ROUNDS,
    CADENCE,
    CLUB_REF,
    PAIRING,
    POINTAGE,
    SCHOOL_DEPARTMENT,
    SCHOOL_TYPE,
    /** Opt-in for daily PAPI upload cron. */
    AUTO_UPLOAD_PAPI,
    /** SHA-256 fingerprint of last successfully uploaded participant list. */
    PAPI_FINGERPRINT
}
