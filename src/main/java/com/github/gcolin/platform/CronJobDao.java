package com.github.gcolin.platform;

import java.util.List;

public class CronJobDao extends AbstractDao<CronJob> {

    public CronJobDao() {
        super(CronJob.class, "cron_job");
    }

    public CronJob findById(String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        return selectOne("SELECT * FROM cron_job WHERE id = ?", id);
    }

    public List<CronJob> allOrdered() {
        return select("SELECT * FROM cron_job ORDER BY id");
    }

    /** Inserts the job when missing; leaves existing rows untouched. */
    public void ensureSeed(String id, CronScheduleKind kind, int hourOfDay) {
        if (findById(id) != null) {
            return;
        }
        CronJob job = new CronJob();
        job.setId(id);
        job.setEnabled(false);
        job.setHourOfDay(hourOfDay);
        job.setScheduleKind(kind);
        persist(job);
    }

    public void seedDefaults() {
        ensureSeed(CronJobIds.UPDATE_PLAYER_DB_DAILY, CronScheduleKind.DAILY, 3);
        ensureSeed(CronJobIds.UPDATE_PLAYER_DB_MONTHLY, CronScheduleKind.MONTHLY_DAY1, 3);
        ensureSeed(CronJobIds.PUBLISH_FFE_PAPI, CronScheduleKind.DAILY, 3);
    }

    @Override
    public void persist(CronJob job) {
        CronJob existing = findById(job.getId());
        if (existing == null) {
            Db.update(
                    "INSERT INTO cron_job (id, enabled, hour_of_day, schedule_kind, last_run_at, last_status, last_message)"
                            + " VALUES (?, ?, ?, ?, ?, ?, ?)",
                    job.getId(),
                    job.isEnabled(),
                    job.getHourOfDay(),
                    job.getScheduleKind(),
                    job.getLastRunAt(),
                    job.getLastStatus(),
                    job.getLastMessage());
        } else {
            Db.update(
                    "UPDATE cron_job SET enabled = ?, hour_of_day = ?, schedule_kind = ?, last_run_at = ?,"
                            + " last_status = ?, last_message = ? WHERE id = ?",
                    job.isEnabled(),
                    job.getHourOfDay(),
                    job.getScheduleKind(),
                    job.getLastRunAt(),
                    job.getLastStatus(),
                    job.getLastMessage(),
                    job.getId());
        }
    }

    @Override
    public CronJob merge(CronJob job) {
        persist(job);
        return job;
    }
}
