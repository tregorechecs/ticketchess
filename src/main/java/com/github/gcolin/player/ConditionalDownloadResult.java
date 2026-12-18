package com.github.gcolin.player;

/** Outcome of a conditional HTTP download (ETag / Last-Modified). */
public record ConditionalDownloadResult(Status status, String etag, String lastModified) {

    public enum Status {
        NOT_MODIFIED,
        DOWNLOADED
    }

    public static ConditionalDownloadResult notModified(String etag, String lastModified) {
        return new ConditionalDownloadResult(Status.NOT_MODIFIED, etag, lastModified);
    }

    public static ConditionalDownloadResult downloaded(String etag, String lastModified) {
        return new ConditionalDownloadResult(Status.DOWNLOADED, etag, lastModified);
    }

    public boolean downloaded() {
        return status == Status.DOWNLOADED;
    }
}
