package com.github.gcolin.platform;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import java.net.URI;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;

class AdminCronsApiTest extends ApiTestBase {

    @Test
    void pageListsSeededJobs() {
        DataSource ds = TestDb.newDataSource();
        AdminCronsApi api = new AdminCronsApi();
        try (TestContext tc = TestContext.open(app -> {}, ctx -> {})) {
            RequestContext.run(ds, () -> {
                MustacheHtml html = api.page();
                assertEquals("platform/adminCrons.mustache", html.getTemplate());
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> jobs = (List<Map<String, Object>>) html.getModel().get("jobs");
                assertEquals(3, jobs.size());
                assertNotNull(html.getModel().get("timezone"));
                return null;
            });
        }
    }

    @Test
    void runNowDelegatesToScheduler() {
        DataSource ds = TestDb.newDataSource();
        CronScheduler scheduler = mock(CronScheduler.class);
        when(scheduler.runNow(CronJobIds.UPDATE_PLAYER_DB_DAILY))
                .thenReturn(CronRunResult.ok("done"));

        UriInfo uriInfo = mockUriInfo(URI.create("http://localhost:8080/admin/crons"));

        AdminCronsApi api = new AdminCronsApi();
        try (TestContext tc = TestContext.openApp(app -> app.setCronScheduler(scheduler))) {
            RequestContext.run(ds, () -> {
                RequestContext.require().setUriInfo(uriInfo);
                Response response = api.runNow(CronJobIds.UPDATE_PLAYER_DB_DAILY);
                assertEquals(303, response.getStatus());
                verify(scheduler).runNow(CronJobIds.UPDATE_PLAYER_DB_DAILY);
                return null;
            });
        }
    }

    @Test
    void saveSettingsUpdatesJob() {
        DataSource ds = TestDb.newDataSource();
        UriInfo uriInfo = mockUriInfo(URI.create("http://localhost:8080/admin/crons"));
        AdminCronsApi api = new AdminCronsApi();
        try (TestContext tc = TestContext.open(app -> {}, ctx -> {})) {
            RequestContext.run(ds, () -> {
                new CronJobDao().seedDefaults();
                RequestContext.require().setUriInfo(uriInfo);
                Response response =
                        api.saveSettings(CronJobIds.PUBLISH_FFE_PAPI, "true", "7");
                assertEquals(303, response.getStatus());
                CronJob job = new CronJobDao().findById(CronJobIds.PUBLISH_FFE_PAPI);
                assertEquals(7, job.getHourOfDay());
                assertTrue(job.isEnabled());
                return null;
            });
        }
    }
}
