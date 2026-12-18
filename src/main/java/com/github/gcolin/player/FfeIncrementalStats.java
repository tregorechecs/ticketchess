package com.github.gcolin.player;

/** Counters for an incremental FFE Lucene update (existing docs are left untouched). */
public record FfeIncrementalStats(int added, int updated, int unchanged, int clubsUpdated) {

    public int touched() {
        return added + updated + clubsUpdated;
    }

    public String summary() {
        return "players added=" + added + " updated=" + updated + " unchanged=" + unchanged
                + " clubsUpserted=" + clubsUpdated;
    }
}
