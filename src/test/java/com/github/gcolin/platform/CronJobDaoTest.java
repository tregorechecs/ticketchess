package com.github.gcolin.platform;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import javax.sql.DataSource;
import org.junit.jupiter.api.Test;

class CronJobDaoTest {

    @Test
    void seedDefaultsInsertsThreeJobsOnce() {
        DataSource ds = TestDb.newDataSource();
        RequestContext.run(ds, () -> {
            CronJobDao dao = new CronJobDao();
            dao.seedDefaults();
            assertEquals(3, dao.allOrdered().size());
            CronJob daily = dao.findById(CronJobIds.UPDATE_PLAYER_DB_DAILY);
            assertNotNull(daily);
            assertFalse(daily.isEnabled());
            assertEquals(3, daily.getHourOfDay());
            assertEquals(CronScheduleKind.DAILY, daily.getScheduleKind());

            CronJob monthly = dao.findById(CronJobIds.UPDATE_PLAYER_DB_MONTHLY);
            assertEquals(CronScheduleKind.MONTHLY_DAY1, monthly.getScheduleKind());

            dao.seedDefaults();
            assertEquals(3, dao.allOrdered().size());

            daily.setEnabled(true);
            daily.setHourOfDay(5);
            dao.merge(daily);
            CronJob reloaded = dao.findById(CronJobIds.UPDATE_PLAYER_DB_DAILY);
            assertTrue(reloaded.isEnabled());
            assertEquals(5, reloaded.getHourOfDay());
            return null;
        });
    }

    @Test
    void seedDefaultsLeavesUserEnabledJobsAlone() {
        DataSource ds = TestDb.newDataSource();
        RequestContext.run(ds, () -> {
            CronJobDao dao = new CronJobDao();
            dao.seedDefaults();
            for (CronJob job : dao.allOrdered()) {
                job.setEnabled(true);
                dao.merge(job);
            }
            dao.seedDefaults();
            for (CronJob job : dao.allOrdered()) {
                assertTrue(job.isEnabled());
            }
            return null;
        });
    }
}
