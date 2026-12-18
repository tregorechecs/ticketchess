package com.github.gcolin.platform;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.github.gcolin.player.FfeIncrementalStats;
import com.github.gcolin.player.LuceneDb;
import org.junit.jupiter.api.Test;

class UpdatePlayerDbDailyJobTest {

    @Test
    void skipsWhenNotModified() throws Exception {
        LuceneDb luceneDb = mock(LuceneDb.class);
        when(luceneDb.downloadAndExtractFFeDb()).thenReturn(false);

        try (TestContext tc = TestContext.openApp(app -> {
            app.setLuceneDb(luceneDb);
            app.setCaches(new Caches());
        })) {
            CronRunResult result = new UpdatePlayerDbDailyJob().run();
            assertEquals(CronRunResult.SKIPPED, result.status());
            verify(luceneDb, never()).applyIncrementalFfeUpdate();
        }
    }

    @Test
    void incrementalUpdateWhenDownloaded() throws Exception {
        LuceneDb luceneDb = mock(LuceneDb.class);
        when(luceneDb.downloadAndExtractFFeDb()).thenReturn(true);
        when(luceneDb.applyIncrementalFfeUpdate()).thenReturn(new FfeIncrementalStats(1, 2, 3, 0));

        try (TestContext tc = TestContext.openApp(app -> {
            app.setLuceneDb(luceneDb);
            app.setCaches(new Caches());
        })) {
            CronRunResult result = new UpdatePlayerDbDailyJob().run();
            assertEquals(CronRunResult.OK, result.status());
            verify(luceneDb).applyIncrementalFfeUpdate();
        }
    }
}
