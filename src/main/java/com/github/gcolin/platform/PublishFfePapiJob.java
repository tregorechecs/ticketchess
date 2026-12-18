package com.github.gcolin.platform;

import com.github.gcolin.event.Event;
import com.github.gcolin.event.EventDao;
import com.github.gcolin.event.EventOptionType;
import com.github.gcolin.event.EventStatus;
import com.github.gcolin.event.FfePapiPublishService;
import com.github.gcolin.event.FfePapiPublishService.PublishOutcome;
import com.github.gcolin.event.FfePapiPublishService.PublishResult;
import com.github.gcolin.organisation.Organisation;
import com.github.gcolin.organisation.OrganisationDao;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Uploads PAPI to FFE for events that opted in, when the participant fingerprint changed. */
public class PublishFfePapiJob implements CronRunnable {

    private static final Logger logger = LoggerFactory.getLogger(PublishFfePapiJob.class);

    @Override
    public String id() {
        return CronJobIds.PUBLISH_FFE_PAPI;
    }

    @Override
    public CronRunResult run() throws Exception {
        List<Organisation> orgs = new OrganisationDao().findActive();
        if (orgs.isEmpty()) {
            return CronRunResult.skipped("No active organisations");
        }

        FfePapiPublishService publishService = new FfePapiPublishService();
        int uploaded = 0;
        int skipped = 0;
        int errors = 0;
        List<String> messages = new ArrayList<>();

        for (Organisation org : orgs) {
            RequestContext ctx = RequestContext.require();
            Organisation previous = ctx.organisation();
            ctx.setOrganisation(org);
            try {
                EventDao eventDao = RequestContext.require().eventDao();
                List<Event> events = new ArrayList<>();
                events.addAll(eventDao.findAllByStatus(EventStatus.ACTIVE));
                events.addAll(eventDao.findAllByStatus(EventStatus.ONGOING));
                for (Event event : events) {
                    if (!"1".equals(option(event.getId(), EventOptionType.AUTO_UPLOAD_PAPI))) {
                        continue;
                    }
                    try {
                        PublishResult result = publishService.publishIfNeeded(event.getId(), false);
                        if (result.outcome() == PublishOutcome.UPLOADED) {
                            uploaded++;
                            messages.add("event " + event.getId() + ": uploaded");
                        } else {
                            skipped++;
                        }
                    } catch (Exception e) {
                        errors++;
                        logger.error("PAPI publish failed for event {}", event.getId(), e);
                        messages.add("event " + event.getId() + ": " + e.getMessage());
                    }
                }
            } finally {
                ctx.setOrganisation(previous);
            }
        }

        String summary = "uploaded=" + uploaded + " skipped=" + skipped + " errors=" + errors;
        if (!messages.isEmpty() && messages.size() <= 10) {
            summary = summary + " (" + String.join("; ", messages) + ")";
        }
        if (errors > 0) {
            return CronRunResult.error(summary);
        }
        if (uploaded == 0) {
            return CronRunResult.skipped(summary);
        }
        return CronRunResult.ok(summary);
    }

    private static String option(Integer eventId, EventOptionType type) {
        var opt = RequestContext.require().eventOptionDao().findByEventIdAndOptionType(eventId, type);
        return opt == null ? null : opt.getValue();
    }
}
