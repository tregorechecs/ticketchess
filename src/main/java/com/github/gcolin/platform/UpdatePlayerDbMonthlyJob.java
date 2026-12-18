package com.github.gcolin.platform;

import com.github.gcolin.player.LuceneDb;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Beginning-of-month full refresh: FFE + FIDE + Lucene rebuild. */
public class UpdatePlayerDbMonthlyJob implements CronRunnable {

    private static final Logger logger = LoggerFactory.getLogger(UpdatePlayerDbMonthlyJob.class);

    @Override
    public String id() {
        return CronJobIds.UPDATE_PLAYER_DB_MONTHLY;
    }

    @Override
    public CronRunResult run() throws Exception {
        LuceneDb luceneDb = AppContext.get().luceneDb();
        if (luceneDb == null) {
            return CronRunResult.error("LuceneDb not available");
        }
        logger.info("Monthly player DB refresh: FFE + FIDE + Lucene reload");
        luceneDb.downloadAndExtractFFeDb();
        luceneDb.downloadFideDB();
        luceneDb.load(true);
        UpdatePlayerDbDailyJob.invalidateEventCaches();
        return CronRunResult.ok("FFE + FIDE downloaded and Lucene reloaded");
    }
}
