package com.github.gcolin.platform;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.LocalDateTime;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;

class CronSchedulerTest {

    @Test
    void shouldRunScheduledRespectsHourDayAndLastRun() {
        CronJob job = new CronJob();
        job.setId("x");
        job.setHourOfDay(3);
        job.setScheduleKind(CronScheduleKind.DAILY);

        LocalDateTime at3 = LocalDateTime.of(2026, 5, 10, 3, 15);
        assertTrue(CronScheduler.shouldRunScheduled(job, at3));

        LocalDateTime at4 = LocalDateTime.of(2026, 5, 10, 4, 0);
        assertFalse(CronScheduler.shouldRunScheduled(job, at4));

        job.setLastRunAt(LocalDateTime.of(2026, 5, 10, 3, 5));
        assertFalse(CronScheduler.shouldRunScheduled(job, at3));

        job.setLastRunAt(LocalDateTime.of(2026, 5, 9, 3, 5));
        assertTrue(CronScheduler.shouldRunScheduled(job, at3));

        job.setScheduleKind(CronScheduleKind.MONTHLY_DAY1);
        job.setLastRunAt(null);
        assertFalse(CronScheduler.shouldRunScheduled(job, at3));
        assertTrue(CronScheduler.shouldRunScheduled(job, LocalDateTime.of(2026, 5, 1, 3, 0)));
    }

    @Test
    void monthlyRunMarksDailyCoveredForTheDay() {
        DataSource ds = TestDb.newDataSource();
        RequestContext.run(ds, () -> {
            CronJobDao dao = new CronJobDao();
            dao.seedDefaults();
            LocalDateTime when = LocalDateTime.of(2026, 5, 1, 3, 10);

            CronJob monthly = dao.findById(CronJobIds.UPDATE_PLAYER_DB_MONTHLY);
            monthly.setLastRunAt(when);
            monthly.setLastStatus(CronRunResult.OK);
            dao.merge(monthly);

            assertTrue(CronScheduler.monthlyAlreadyRanToday(dao, LocalDate.of(2026, 5, 1)));
            assertFalse(CronScheduler.monthlyAlreadyRanToday(dao, LocalDate.of(2026, 5, 2)));

            CronScheduler.markDailyCoveredByMonthly(dao, when);
            CronJob daily = dao.findById(CronJobIds.UPDATE_PLAYER_DB_DAILY);
            assertEquals(CronRunResult.SKIPPED, daily.getLastStatus());
            assertEquals(when, daily.getLastRunAt());
            assertEquals("Covered by monthly refresh", daily.getLastMessage());

            // Idempotent if daily already stamped today
            CronScheduler.markDailyCoveredByMonthly(dao, when.plusMinutes(5));
            assertEquals(when, dao.findById(CronJobIds.UPDATE_PLAYER_DB_DAILY).getLastRunAt());
            return null;
        });
    }
}
