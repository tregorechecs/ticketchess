package com.github.gcolin.platform;

import com.github.gcolin.auth.RequireRole;
import com.github.gcolin.auth.RoleCode;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.FormParam;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.net.URI;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Path("admin/crons")
@RequireRole(value = RoleCode.ADMIN, platformOnly = true)
public class AdminCronsApi {

    private static final DateTimeFormatter LAST_RUN =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    @GET
    public MustacheHtml page() {
        Map<String, Object> model = new HashMap<>();
        CronJobDao dao = new CronJobDao();
        dao.seedDefaults();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (CronJob job : dao.allOrdered()) {
            Map<String, Object> row = new HashMap<>();
            row.put("id", job.getId());
            // Mustache section key must not be a bare falsey/truthy collision; mirror pointageChecked.
            if (job.isEnabled()) {
                row.put("enabledChecked", true);
            }
            row.put("hourOfDay", job.getHourOfDay());
            row.put("scheduleKind", job.getScheduleKind() == null ? "" : job.getScheduleKind().name());
            row.put(
                    "scheduleLabelKey",
                    job.getScheduleKind() == CronScheduleKind.MONTHLY_DAY1
                            ? "cron.schedule.monthlyDay1"
                            : "cron.schedule.daily");
            row.put("lastStatus", job.getLastStatus() == null ? "" : job.getLastStatus());
            row.put("lastMessage", job.getLastMessage() == null ? "" : job.getLastMessage());
            row.put(
                    "lastRunAt",
                    job.getLastRunAt() == null ? "" : LAST_RUN.format(job.getLastRunAt()));
            row.put("nameKey", "cron.job." + job.getId());
            row.put("descKey", "cron.job." + job.getId() + ".desc");
            rows.add(row);
        }
        model.put("jobs", rows);
        model.put("timezone", CronScheduler.ZONE.getId());
        return new MustacheHtml(model, "platform/adminCrons.mustache");
    }

    @POST
    @Path("{id}/settings")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Response saveSettings(
            @PathParam("id") String id,
            @FormParam("enabled") String enabled,
            @FormParam("hourOfDay") String hourOfDay) {
        CronJobDao dao = new CronJobDao();
        CronJob job = dao.findById(id);
        if (job == null) {
            return Response.status(Response.Status.NOT_FOUND).build();
        }
        job.setEnabled("true".equalsIgnoreCase(enabled) || "1".equals(enabled) || "on".equalsIgnoreCase(enabled));
        try {
            int hour = Integer.parseInt(hourOfDay == null ? "3" : hourOfDay.trim());
            if (hour < 0 || hour > 23) {
                hour = 3;
            }
            job.setHourOfDay(hour);
        } catch (NumberFormatException e) {
            job.setHourOfDay(3);
        }
        dao.merge(job);
        return redirectToCrons();
    }

    @POST
    @Path("{id}/run")
    public Response runNow(@PathParam("id") String id) {
        CronScheduler scheduler = AppContext.get().cronScheduler();
        if (scheduler == null) {
            return Response.status(Response.Status.SERVICE_UNAVAILABLE)
                    .entity("Cron scheduler not started")
                    .type(MediaType.TEXT_PLAIN)
                    .build();
        }
        scheduler.runNow(id);
        return redirectToCrons();
    }

    private static Response redirectToCrons() {
        URI redirect = Redirects.toSameOriginRelative(RequestContext.require()
                .uriInfo()
                .getBaseUriBuilder()
                .path("admin")
                .path("crons")
                .build());
        return Response.seeOther(redirect).build();
    }
}
