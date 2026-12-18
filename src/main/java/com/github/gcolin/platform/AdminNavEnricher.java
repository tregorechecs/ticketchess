package com.github.gcolin.platform;

import com.github.gcolin.auth.LoggedUser;
import com.github.gcolin.organisation.Organisation;
import com.github.gcolin.organisation.OrgScope;
import java.util.Map;

/** Shared Mustache flags for the collapsible admin sidebar. */
final class AdminNavEnricher {

    private AdminNavEnricher() {}

    static void enrich(Map<String, Object> model, LoggedUser user, Page page, String requestUri, String contextPath) {
        if (user == null || !user.canSeeAdminMenu() || page == null) {
            return;
        }

        boolean eventsOn = page.isEventsEnabled();
        boolean membershipsOn = page.isMembershipsEnabled();
        boolean paymentsOn = page.isPaymentsEnabled();
        boolean playerIndexOn = page.isPlayerIndexEnabled();
        boolean customPlayerOn = page.isCustomPlayerEnabled();
        boolean emailOn = page.isEmailEnabled();

        if (!model.containsKey("adminSectionEvent")) {
            model.put(
                    "adminSectionEvent",
                    (eventsOn || paymentsOn)
                            && (user.canManageEvents() || user.isAdmin() || user.canManagePayments()));
        }
        if (!model.containsKey("adminSectionMembership")) {
            model.put("adminSectionMembership", membershipsOn && user.canManageMemberships());
        }
        if (!model.containsKey("adminSectionUsers")) {
            model.put(
                    "adminSectionUsers",
                    user.isAdmin() || (customPlayerOn && user.canManageEvents()));
        }
        if (!model.containsKey("featureEvents")) {
            model.put("featureEvents", eventsOn);
        }
        if (!model.containsKey("featureMemberships")) {
            model.put("featureMemberships", membershipsOn);
        }
        if (!model.containsKey("featurePayments")) {
            model.put("featurePayments", paymentsOn);
        }
        if (!model.containsKey("featurePlayerIndex")) {
            model.put("featurePlayerIndex", playerIndexOn);
        }
        if (!model.containsKey("featureCustomPlayer")) {
            model.put("featureCustomPlayer", customPlayerOn);
        }
        if (!model.containsKey("featureEmail")) {
            model.put("featureEmail", emailOn);
        }

        if (!model.containsKey("currentOrgId")) {
            Organisation currentOrg = OrgScope.currentOrg();
            if (currentOrg != null && currentOrg.getId() != null) {
                model.put("currentOrgId", currentOrg.getId());
                model.put("currentOrgName", currentOrg.getName());
            }
        }

        String path = normalizePath(requestUri, contextPath);
        String active = resolveActive(path);
        if (active != null) {
            model.put(active, true);
        }
    }

    private static String normalizePath(String requestUri, String contextPath) {
        String path = requestUri == null ? "" : requestUri;
        int query = path.indexOf('?');
        if (query >= 0) {
            path = path.substring(0, query);
        }
        if (contextPath != null && !contextPath.isBlank() && path.startsWith(contextPath)) {
            path = path.substring(contextPath.length());
        }
        if (path.isEmpty()) {
            return "/";
        }
        if (!path.startsWith("/")) {
            path = "/" + path;
        }
        if (path.length() > 1 && path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        return path;
    }

    static String resolveActive(String path) {
        if (path == null || path.isBlank()) {
            return null;
        }
        if ("/admin".equals(path) || path.startsWith("/dashboard") || path.startsWith("/statistics")) {
            return "adminNavDashboard";
        }
        if (path.startsWith("/admin/events")
                || path.startsWith("/eventgroup")
                || path.startsWith("/eventcollection")
                || path.matches("/event/\\d+/edit.*")
                || path.matches("/event/\\d+/mail.*")
                || path.matches("/event/new.*")
                || (path.startsWith("/event/") && path.contains("/edit"))) {
            return "adminNavEvents";
        }
        if (path.startsWith("/playersubscription-admin")) {
            return "adminNavPlayerSubscriptions";
        }
        if (path.startsWith("/school-admin")) {
            return "adminNavSchools";
        }
        if (path.startsWith("/payment")) {
            return "adminNavPayments";
        }
        if (path.startsWith("/customplayer") || path.startsWith("/players")) {
            return "adminNavPlayers";
        }
        if (path.startsWith("/database/manual-players")) {
            return "adminNavDatabasePlayers";
        }
        if (path.startsWith("/database")) {
            return "adminNavDatabase";
        }
        if (path.startsWith("/logged-users")) {
            return "adminNavLoggedUsers";
        }
        if (path.startsWith("/user-authorization")) {
            return "adminNavUserAuthorizations";
        }
        if (path.startsWith("/logas")) {
            return "adminNavLogas";
        }
        if (path.startsWith("/membership-option-admin")) {
            return "adminNavMembershipOptions";
        }
        if (path.startsWith("/membership-option-files") || path.startsWith("/membership-option-file")) {
            return "adminNavMembershipOptionFiles";
        }
        if (path.startsWith("/membership")) {
            return "adminNavMemberships";
        }
        if (path.startsWith("/license-admin")) {
            return "adminNavLicenses";
        }
        if (path.startsWith("/admin/organisations/") && path.length() > "/admin/organisations/".length()) {
            return "adminNavCurrentOrg";
        }
        if (path.startsWith("/admin/organisations")) {
            return "adminNavOrganisations";
        }
        if (path.startsWith("/admin/org")) {
            return "adminNavPlatform";
        }
        if (path.startsWith("/admin/mail")) {
            return "adminNavMail";
        }
        if (path.startsWith("/admin/crons")) {
            return "adminNavCrons";
        }
        if (path.startsWith("/admin/seasons") || path.startsWith("/season")) {
            return "adminNavSeasons";
        }
        return null;
    }
}
