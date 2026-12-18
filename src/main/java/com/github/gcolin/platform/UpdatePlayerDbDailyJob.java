package com.github.gcolin.platform;

import com.github.gcolin.player.FfeIncrementalStats;
import com.github.gcolin.player.LuceneDb;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Daily FFE download (conditional HTTP); incremental Lucene upsert when the archive changed. */
public class UpdatePlayerDbDailyJob implements CronRunnable {

    private static final Logger logger = LoggerFactory.getLogger(UpdatePlayerDbDailyJob.class);

    @Override
    public String id() {
        return CronJobIds.UPDATE_PLAYER_DB_DAILY;
    }

    @Override
    public CronRunResult run() throws Exception {
        LuceneDb luceneDb = AppContext.get().luceneDb();
        if (luceneDb == null) {
            return CronRunResult.error("LuceneDb not available");
        }
        boolean downloaded = luceneDb.downloadAndExtractFFeDb();
        if (!downloaded) {
            logger.info("FFE PapiData not modified; skipping Lucene update");
            return CronRunResult.skipped("PapiData not modified (304)");
        }
        FfeIncrementalStats stats = luceneDb.applyIncrementalFfeUpdate();
        invalidateEventCaches();
        return CronRunResult.ok("FFE incremental update: " + stats.summary());
    }

    static void invalidateEventCaches() {
        Caches caches = AppContext.get().caches();
        if (caches != null && caches.getEvent() != null) {
            caches.getEvent().invalidateAll();
        }
    }
}
