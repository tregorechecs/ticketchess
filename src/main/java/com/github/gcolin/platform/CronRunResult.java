package com.github.gcolin.platform;

public record CronRunResult(String status, String message) {

    public static final String OK = "ok";
    public static final String SKIPPED = "skipped";
    public static final String ERROR = "error";

    public static CronRunResult ok(String message) {
        return new CronRunResult(OK, message);
    }

    public static CronRunResult skipped(String message) {
        return new CronRunResult(SKIPPED, message);
    }

    public static CronRunResult error(String message) {
        return new CronRunResult(ERROR, message);
    }
}
