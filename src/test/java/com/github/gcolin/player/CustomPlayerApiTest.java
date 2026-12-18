package com.github.gcolin.player;

import com.github.gcolin.platform.ApiTestBase;

import com.github.gcolin.platform.RequestContext;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.github.gcolin.platform.TestContext;
import com.github.gcolin.player.CustomPlayer;
import com.github.gcolin.event.Event;
import com.github.gcolin.event.EventType;
import com.github.gcolin.registration.PlayerSubscription;
import com.github.gcolin.platform.PagedList;
import com.github.gcolin.registration.PlayerSubscriptionStatus;
import com.github.gcolin.platform.Caches;
import com.github.gcolin.player.Find;
import com.github.gcolin.auth.LoggedUser;
import com.github.gcolin.auth.RoleCode;
import com.github.gcolin.registration.RegisterService;
import com.github.gcolin.player.CustomPlayerDao;
import com.github.gcolin.event.EventDao;
import com.github.gcolin.school.School;
import com.github.gcolin.school.SchoolDao;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriBuilder;
import jakarta.ws.rs.core.UriInfo;
import java.lang.reflect.Field;
import java.net.URI;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import com.github.gcolin.platform.MustacheHtml;

class CustomPlayerApiTest extends ApiTestBase {

    @Test
    void playersShouldPaginateAndReturnModel() throws Exception {
        CustomPlayerApi api = new CustomPlayerApi();
        CustomPlayerDao dao = mock(CustomPlayerDao.class);

        CustomPlayer p = new CustomPlayer();
        p.setName("Test");

        PagedList<CustomPlayer> paged = new PagedList<>(List.of(p), 0, 50);
        when(dao.pageSorted(0, 25)).thenReturn(paged);

        try (TestContext tc = TestContext.openRequest(ctx -> {
            ctx.setCustomPlayerDao(dao);
        })) {

            MustacheHtml html = api.players(1, 25);
            Map<String, Object> model = html.getModel();

            assertEquals("player/players.mustache", html.getTemplate());
            assertEquals(1, model.get("currentPage"));
            assertEquals(25, model.get("pageSize"));
            assertEquals(50L, model.get("totalItems"));
            assertTrue((Boolean) model.get("hasNext"));
            assertFalse((Boolean) model.get("hasPrev"));
            assertFalse((Boolean) model.get("playersEmpty"));
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> rows = (List<Map<String, Object>>) model.get("playerRows");
            assertEquals(1, rows.size());
            assertEquals("Test", rows.get(0).get("name"));
        }
    }

    @Test
    void newplayerShouldReturnTemplateWithDefaultPlayer() throws Exception {
        CustomPlayerApi api = new CustomPlayerApi();

        try (TestContext tc = TestContext.openRequest(ctx -> {
            ctx.setLoggedUser(mock(LoggedUser.class));
        })) {
            MustacheHtml html = api.newplayer(null, null);

            assertEquals("player/customplayer.mustache", html.getTemplate());
            CustomPlayer player = (CustomPlayer) html.getModel().get("player");
            assertEquals("", player.getName());
            assertEquals("", player.getElo());
            assertFalse((Boolean) html.getModel().get("eventIsScolaire"));
        }
    }

    @Test
    void newplayerForScolaireEventShouldExposeSchoolFields() throws Exception {
        CustomPlayerApi api = new CustomPlayerApi();
        EventDao eventDao = mock(EventDao.class);
        Event event = new Event();
        event.setId(19);
        event.setEventType(EventType.SCOLAIRE);
        when(eventDao.find(19)).thenReturn(event);

        try (TestContext tc = TestContext.openRequest(ctx -> {
            ctx.setLoggedUser(mock(LoggedUser.class));
            ctx.setEventDao(eventDao);
            ctx.setEventOptionDao(mock(com.github.gcolin.event.EventOptionDao.class));
        })) {
            MustacheHtml html = api.newplayer(19, null);
            Map<String, Object> model = html.getModel();
            assertTrue((Boolean) model.get("eventIsScolaire"));
            assertEquals("", model.get("schoolIdValue"));
        }
    }

    @Test
    void editWithIdShouldReturnPlayerFromDao() throws Exception {
        CustomPlayerApi api = new CustomPlayerApi();
        CustomPlayerDao dao = mock(CustomPlayerDao.class);
        LoggedUser user = mock(LoggedUser.class);

        CustomPlayer player = new CustomPlayer();
        player.setId(3);
        player.setName("Doe");
        player.setCreationUser("owner@test.com");

        when(dao.find(3)).thenReturn(player);
        when(user.getEmail()).thenReturn("owner@test.com");

        try (TestContext tc = TestContext.openRequest(ctx -> {
            ctx.setCustomPlayerDao(dao);
            ctx.setLoggedUser(user);
        })) {

            MustacheHtml html = api.edit(3, null, null);

            assertEquals("player/customplayer.mustache", html.getTemplate());
            assertEquals(player, html.getModel().get("player"));
            assertTrue((Boolean) html.getModel().get("hasPlayerId"));
        }
    }

    @Test
    void editShouldForbidOtherUsers() throws Exception {
        CustomPlayerApi api = new CustomPlayerApi();
        CustomPlayerDao dao = mock(CustomPlayerDao.class);
        LoggedUser user = mock(LoggedUser.class);

        CustomPlayer player = new CustomPlayer();
        player.setId(3);
        player.setCreationUser("owner@test.com");
        when(dao.find(3)).thenReturn(player);
        when(user.getEmail()).thenReturn("other@test.com");
        when(user.hasRole(RoleCode.ARBITRE)).thenReturn(false);

        try (TestContext tc = TestContext.openRequest(ctx -> {
            ctx.setCustomPlayerDao(dao);
            ctx.setLoggedUser(user);
        })) {
            WebApplicationException ex = assertThrows(WebApplicationException.class, () -> api.edit(3, null, null));
            assertEquals(403, ex.getResponse().getStatus());
        }
    }

    @Test
    void saveShouldForbidOtherUsersAndPreserveCreationUserForArbitre() throws Exception {
        CustomPlayerApi api = new CustomPlayerApi();
        CustomPlayerDao dao = mock(CustomPlayerDao.class);
        LoggedUser other = mock(LoggedUser.class);
        LoggedUser arbitre = mock(LoggedUser.class);

        CustomPlayer existing = new CustomPlayer();
        existing.setId(9);
        existing.setCreationUser("owner@test.com");
        when(dao.find(9)).thenReturn(existing);

        when(other.getEmail()).thenReturn("other@test.com");
        when(other.hasRole(RoleCode.ARBITRE)).thenReturn(false);
        when(arbitre.getEmail()).thenReturn("arb@test.com");
        when(arbitre.hasRole(RoleCode.ARBITRE)).thenReturn(true);

        try (TestContext tc = TestContext.open(app -> app.setCaches(new Caches()), ctx -> {
            ctx.setCustomPlayerDao(dao);
            ctx.setLoggedUser(other);
            ctx.setRegisterService(mock(RegisterService.class));
            ctx.setEventDao(mock(EventDao.class));
        })) {
            WebApplicationException ex = assertThrows(
                    WebApplicationException.class,
                    () -> api.save(9, null, "LIC", "Smith", "1990", "John", "true", "1800", null));
            assertEquals(403, ex.getResponse().getStatus());
        }

        try (TestContext tc = TestContext.open(app -> app.setCaches(new Caches()), ctx -> {
            ctx.setCustomPlayerDao(dao);
            ctx.setLoggedUser(arbitre);
            ctx.setRegisterService(mock(RegisterService.class));
            ctx.setEventDao(mock(EventDao.class));
        })) {
            RequestContext.require().setUriInfo(mockUriInfo(URI.create("http://localhost:8080/event/my?success=register")));
            Response response = api.save(9, null, "LIC", "Smith", "1990", "John", "true", "1800", null);
            assertEquals(303, response.getStatus());
            verify(dao).merge(org.mockito.ArgumentMatchers.argThat(
                    p -> p instanceof CustomPlayer cp
                            && Integer.valueOf(9).equals(cp.getId())
                            && "owner@test.com".equals(cp.getCreationUser())));
        }
    }

    @Test
    void saveShouldPersistNewCustomPlayerAndRedirectToMyEvents() throws Exception {
        CustomPlayerApi api = new CustomPlayerApi();
        CustomPlayerDao dao = mock(CustomPlayerDao.class);
        LoggedUser user = mock(LoggedUser.class);

        when(user.getEmail()).thenReturn("user@test.com");
        when(user.isAdmin()).thenReturn(false);

        try (TestContext tc = TestContext.open(app -> {
            app.setCaches(new Caches());
        }, ctx -> {
            ctx.setCustomPlayerDao(dao);
            ctx.setLoggedUser(user);
            ctx.setRegisterService(mock(RegisterService.class));
            ctx.setEventDao(mock(EventDao.class));
        })) {
            RequestContext.require().setUriInfo(mockUriInfo(URI.create("http://localhost:8080/event/my?success=register")));

            Response response = api.save(null, null, "LIC", "Smith", "1990", "John", "true", "1800", null);

            assertEquals(303, response.getStatus());
            verify(dao).persist(org.mockito.ArgumentMatchers.any(CustomPlayer.class));
        }
    }

    @Test
    void saveShouldRegisterToEventWhenEventIdProvided() throws Exception {
        CustomPlayerApi api = new CustomPlayerApi();
        CustomPlayerDao dao = mock(CustomPlayerDao.class);
        LoggedUser user = mock(LoggedUser.class);
        RegisterService registerService = mock(RegisterService.class);
        EventDao eventDao = mock(EventDao.class);

        Event event = new Event();
        event.setId(5);

        PlayerSubscription sub = new PlayerSubscription();
        sub.setStatus(PlayerSubscriptionStatus.PAID);

        when(user.getEmail()).thenReturn("user@test.com");
        when(user.isAdmin()).thenReturn(false);
        when(eventDao.find(5)).thenReturn(event);
        when(registerService.registerPlayerToEvent(
                        org.mockito.ArgumentMatchers.eq(event),
                        org.mockito.ArgumentMatchers.any(CustomPlayer.class),
                        org.mockito.ArgumentMatchers.eq("user@test.com"),
                        org.mockito.ArgumentMatchers.isNull()))
                .thenReturn(sub);

        try (TestContext tc = TestContext.open(app -> {
            app.setCaches(new Caches());
        }, ctx -> {
            ctx.setCustomPlayerDao(dao);
            ctx.setLoggedUser(user);
            ctx.setRegisterService(registerService);
            ctx.setEventDao(eventDao);
            ctx.setFind(mock(Find.class));
        })) {
            RequestContext.require().setUriInfo(mockUriInfo(URI.create("http://localhost:8080/event/5?success=register")));

            Response response = api.save(null, 5, "LIC", "Smith", "1990", "John", "false", "1600", null);

            assertEquals(303, response.getStatus());
        }
    }

    @Test
    void saveToScolaireEventWithoutSchoolIdShouldReturn400() throws Exception {
        CustomPlayerApi api = new CustomPlayerApi();
        CustomPlayerDao dao = mock(CustomPlayerDao.class);
        LoggedUser user = mock(LoggedUser.class);
        EventDao eventDao = mock(EventDao.class);

        Event event = new Event();
        event.setId(19);
        event.setEventType(EventType.SCOLAIRE);

        when(user.getEmail()).thenReturn("user@test.com");
        when(eventDao.find(19)).thenReturn(event);

        try (TestContext tc = TestContext.open(app -> {
            app.setCaches(new Caches());
        }, ctx -> {
            ctx.setCustomPlayerDao(dao);
            ctx.setLoggedUser(user);
            ctx.setRegisterService(mock(RegisterService.class));
            ctx.setEventDao(eventDao);
            ctx.setFind(mock(Find.class));
        })) {
            WebApplicationException ex = assertThrows(
                    WebApplicationException.class,
                    () -> api.save(null, 19, "0", "test", "2026-12-10", "test", "true", "0", null));
            assertEquals(400, ex.getResponse().getStatus());
        }
    }

    @Test
    void saveToScolaireEventWithSchoolIdShouldAssignAtIdLicenceAndRegister() throws Exception {
        CustomPlayerApi api = new CustomPlayerApi();
        CustomPlayerDao dao = mock(CustomPlayerDao.class);
        LoggedUser user = mock(LoggedUser.class);
        RegisterService registerService = mock(RegisterService.class);
        EventDao eventDao = mock(EventDao.class);
        SchoolDao schoolDao = mock(SchoolDao.class);
        Find find = mock(Find.class);

        Event event = new Event();
        event.setId(19);
        event.setEventType(EventType.SCOLAIRE);

        School school = new School();
        school.setId(7);
        school.setCodeDepartement("22");

        PlayerSubscription sub = new PlayerSubscription();
        sub.setStatus(PlayerSubscriptionStatus.PAID);

        when(user.getEmail()).thenReturn("user@test.com");
        when(eventDao.find(19)).thenReturn(event);
        when(schoolDao.find(7)).thenReturn(school);
        org.mockito.Mockito.doAnswer(invocation -> {
                    CustomPlayer p = invocation.getArgument(0);
                    p.setId(42);
                    return null;
                })
                .when(dao)
                .persist(org.mockito.ArgumentMatchers.any(CustomPlayer.class));
        when(registerService.registerPlayerToEvent(
                        org.mockito.ArgumentMatchers.eq(event),
                        org.mockito.ArgumentMatchers.argThat(p ->
                                p instanceof CustomPlayer cp
                                        && Integer.valueOf(42).equals(cp.getId())
                                        && "@42".equals(cp.getLicence())),
                        org.mockito.ArgumentMatchers.eq("user@test.com"),
                        org.mockito.ArgumentMatchers.eq(7)))
                .thenReturn(sub);

        try (TestContext tc = TestContext.open(app -> {
            app.setCaches(new Caches());
        }, ctx -> {
            ctx.setCustomPlayerDao(dao);
            ctx.setLoggedUser(user);
            ctx.setRegisterService(registerService);
            ctx.setEventDao(eventDao);
            ctx.setSchoolDao(schoolDao);
            ctx.setEventOptionDao(mock(com.github.gcolin.event.EventOptionDao.class));
            ctx.setFind(find);
        })) {
            RequestContext.require().setUriInfo(mockUriInfo(URI.create("http://localhost:8080/event/19?success=register")));

            Response response = api.save(null, 19, "0", "test", "2026-12-10", "test", "true", "0", 7);

            assertEquals(303, response.getStatus());
            // Must not resolve "0" as an FFE/FIDE player.
            org.mockito.Mockito.verify(find, org.mockito.Mockito.never())
                    .player(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any());
            verify(dao).merge(org.mockito.ArgumentMatchers.argThat(
                    p -> p instanceof CustomPlayer cp && "@42".equals(cp.getLicence())));
        }
    }

    @Test
    void placeholderLicenceHelpers() {
        assertTrue(CustomPlayerApi.isPlaceholderLicence(null));
        assertTrue(CustomPlayerApi.isPlaceholderLicence(""));
        assertTrue(CustomPlayerApi.isPlaceholderLicence("0"));
        assertTrue(CustomPlayerApi.isPlaceholderLicence("@12"));
        assertFalse(CustomPlayerApi.isPlaceholderLicence("12345"));
        assertFalse(CustomPlayerApi.isRealFfeLicence("0"));
        assertTrue(CustomPlayerApi.isRealFfeLicence("M12345"));
    }

}
