package com.github.gcolin.platform;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** In-process daily/monthly job runner; state lives in {@code cron_job}. */
public class CronScheduler {

    public static final ZoneId ZONE = ZoneId.of("Europe/Paris");

    private static final Logger logger = LoggerFactory.getLogger(CronScheduler.class);

    private final Map<String, CronRunnable> jobs = new LinkedHashMap<>();
    private final ConcurrentHashMap<String, Boolean> running = new ConcurrentHashMap<>();
    private ScheduledExecutorService executor;
    private DataSource dataSource;

    public void register(CronRunnable job) {
        jobs.put(job.id(), job);
    }

    public void setDataSource(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public void start() {
        if (executor != null) {
            return;
        }
        if (dataSource == null) {
            dataSource = AppContext.get().persistence().getDataSource();
        }
        RequestContext.run(dataSource, () -> new CronJobDao().seedDefaults());
        executor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "ticketchess-cron");
            t.setDaemon(true);
            return t;
        });
        executor.scheduleWithFixedDelay(this::tickSafe, 30, 60, TimeUnit.SECONDS);
        logger.info("CronScheduler started ({} jobs)", jobs.size());
    }

    public void close() throws InterruptedException {
        if (executor == null) {
            return;
        }
        executor.shutdown();
        executor.awaitTermination(1, TimeUnit.MINUTES);
        executor = null;
    }

    private void tickSafe() {
        try {
            tick();
        } catch (Exception e) {
            logger.error("Cron tick failed", e);
        }
    }

    void tick() {
        LocalDateTime now = LocalDateTime.now(ZONE);
        RequestContext.run(dataSource, () -> {
            CronJobDao dao = new CronJobDao();
            for (CronRunnable runnable : jobs.values()) {
                CronJob job = dao.findById(runnable.id());
                if (job == null || !job.isEnabled()) {
                    continue;
                }
                if (!shouldRunScheduled(job, now)) {
                    continue;
                }
                if (CronJobIds.UPDATE_PLAYER_DB_DAILY.equals(runnable.id())
                        && monthlyAlreadyRanToday(dao, now.toLocalDate())) {
                    logger.info("Skipping {} — covered by monthly refresh today", runnable.id());
                    continue;
                }
                runJob(runnable, dao, false);
            }
        });
    }

    static boolean shouldRunScheduled(CronJob job, LocalDateTime now) {
        if (job.getHourOfDay() != now.getHour()) {
            return false;
        }
        if (job.getScheduleKind() == CronScheduleKind.MONTHLY_DAY1 && now.getDayOfMonth() != 1) {
            return false;
        }
        LocalDate today = now.toLocalDate();
        // lastRunAt stored as Paris wall-clock LocalDateTime
        return job.getLastRunAt() == null || !job.getLastRunAt().toLocalDate().equals(today);
    }

    static boolean monthlyAlreadyRanToday(CronJobDao dao, LocalDate today) {
        CronJob monthly = dao.findById(CronJobIds.UPDATE_PLAYER_DB_MONTHLY);
        return monthly != null
                && monthly.getLastRunAt() != null
                && monthly.getLastRunAt().toLocalDate().equals(today);
    }

    /** Manual run from admin UI; ignores schedule day/hour and the once-per-day guard. */
    public CronRunResult runNow(String jobId) {
        CronRunnable runnable = jobs.get(jobId);
        if (runnable == null) {
            return CronRunResult.error("Unknown job: " + jobId);
        }
        return RequestContext.run(dataSource, () -> {
            CronJobDao dao = new CronJobDao();
            return runJob(runnable, dao, true);
        });
    }

    private CronRunResult runJob(CronRunnable runnable, CronJobDao dao, boolean manual) {
        String id = runnable.id();
        if (running.putIfAbsent(id, Boolean.TRUE) != null) {
            return CronRunResult.skipped("Already running");
        }
        try {
            logger.info("Cron job {} starting (manual={})", id, manual);
            CronRunResult result;
            try {
                result = runnable.run();
            } catch (Exception e) {
                logger.error("Cron job {} failed", id, e);
                result = CronRunResult.error(e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            }
            LocalDateTime finishedAt = LocalDateTime.now(ZONE);
            CronJob job = dao.findById(id);
            if (job != null) {
                job.setLastRunAt(finishedAt);
                job.setLastStatus(result.status());
                job.setLastMessage(trimMessage(result.message()));
                dao.merge(job);
            }
            if (CronJobIds.UPDATE_PLAYER_DB_MONTHLY.equals(id)) {
                markDailyCoveredByMonthly(dao, finishedAt);
            }
            logger.info("Cron job {} finished: {} — {}", id, result.status(), result.message());
            return result;
        } finally {
            running.remove(id);
        }
    }

    /** Monthly already refreshed FFE (+ FIDE); skip the daily job for the rest of the day. */
    static void markDailyCoveredByMonthly(CronJobDao dao, LocalDateTime when) {
        CronJob daily = dao.findById(CronJobIds.UPDATE_PLAYER_DB_DAILY);
        if (daily == null) {
            return;
        }
        if (daily.getLastRunAt() != null && daily.getLastRunAt().toLocalDate().equals(when.toLocalDate())) {
            return;
        }
        daily.setLastRunAt(when);
        daily.setLastStatus(CronRunResult.SKIPPED);
        daily.setLastMessage("Covered by monthly refresh");
        dao.merge(daily);
    }

    private static String trimMessage(String message) {
        if (message == null) {
            return null;
        }
        return message.length() > 2000 ? message.substring(0, 2000) : message;
    }

    public Map<String, CronRunnable> jobs() {
        return Map.copyOf(jobs);
    }
}
