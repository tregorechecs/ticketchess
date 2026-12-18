package com.github.gcolin.platform;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.github.gcolin.auth.LoggedUser;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AdminNavEnricherTest {

    @Test
    void resolveActive_hubAndSections() {
        assertEquals("adminNavDashboard", AdminNavEnricher.resolveActive("/admin"));
        assertEquals("adminNavDashboard", AdminNavEnricher.resolveActive("/dashboard"));
        assertEquals("adminNavDashboard", AdminNavEnricher.resolveActive("/statistics"));
        assertEquals("adminNavEvents", AdminNavEnricher.resolveActive("/admin/events"));
        assertEquals("adminNavEvents", AdminNavEnricher.resolveActive("/event/12/edit"));
        assertEquals("adminNavSchools", AdminNavEnricher.resolveActive("/school-admin"));
        assertEquals("adminNavPayments", AdminNavEnricher.resolveActive("/payment"));
        assertEquals("adminNavPayments", AdminNavEnricher.resolveActive("/payment/3"));
        assertEquals("adminNavMembershipOptions", AdminNavEnricher.resolveActive("/membership-option-admin"));
        assertEquals("adminNavMemberships", AdminNavEnricher.resolveActive("/membership"));
        assertEquals("adminNavCurrentOrg", AdminNavEnricher.resolveActive("/admin/organisations/7"));
        assertEquals("adminNavOrganisations", AdminNavEnricher.resolveActive("/admin/organisations"));
        assertEquals("adminNavPlatform", AdminNavEnricher.resolveActive("/admin/org"));
        assertEquals("adminNavCrons", AdminNavEnricher.resolveActive("/admin/crons"));
        assertEquals("adminNavSeasons", AdminNavEnricher.resolveActive("/admin/seasons"));
        assertNull(AdminNavEnricher.resolveActive("/event"));
        assertNull(AdminNavEnricher.resolveActive("/club-register"));
    }

    @Test
    void enrich_hidesUserSectionForArbiterWhenCustomPlayerPluginIsOff() {
        LoggedUser user = mock(LoggedUser.class);
        when(user.canSeeAdminMenu()).thenReturn(true);
        when(user.canManageEvents()).thenReturn(true);
        when(user.isAdmin()).thenReturn(false);

        Page page = new Page();
        page.setEventsEnabled(true);
        page.setCustomPlayerEnabled(false);
        page.setPlayerIndexEnabled(false);
        page.setEmailEnabled(true);

        Map<String, Object> model = new HashMap<>();
        AdminNavEnricher.enrich(model, user, page, "/admin", "");

        assertFalse((Boolean) model.get("adminSectionUsers"));
        assertTrue((Boolean) model.get("featureEvents"));
        assertFalse((Boolean) model.get("featureCustomPlayer"));
        assertFalse((Boolean) model.get("featurePlayerIndex"));
        assertTrue((Boolean) model.get("featureEmail"));
    }

    @Test
    void enrich_keepsAdminUserSectionWhenPlayerPluginsAreOff() {
        LoggedUser user = mock(LoggedUser.class);
        when(user.canSeeAdminMenu()).thenReturn(true);
        when(user.isAdmin()).thenReturn(true);

        Page page = new Page();
        page.setCustomPlayerEnabled(false);
        page.setPlayerIndexEnabled(false);

        Map<String, Object> model = new HashMap<>();
        AdminNavEnricher.enrich(model, user, page, "/admin", "");

        assertTrue((Boolean) model.get("adminSectionUsers"));
        assertFalse((Boolean) model.get("featureCustomPlayer"));
        assertFalse((Boolean) model.get("featurePlayerIndex"));
    }
}
