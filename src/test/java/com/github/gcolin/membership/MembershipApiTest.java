package com.github.gcolin.membership;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.gcolin.club.ClubSeasonDao;
import com.github.gcolin.club.ClubSeasonFilter;
import com.github.gcolin.club.SeasonScope;
import com.github.gcolin.platform.Caches;
import com.github.gcolin.platform.MustacheHtml;
import com.github.gcolin.platform.TestContext;
import com.github.gcolin.player.Find;
import com.github.gcolin.player.IPlayer;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriBuilder;
import jakarta.ws.rs.core.UriInfo;
import java.net.URI;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class MembershipApiTest {

    // --- list ---

    @Test
    void listShouldReturnMembershipsSortedByIdDescAndGroupSubscriptions() throws Exception {
        MembershipApi api = new MembershipApi();

        MembershipDao membershipDao = mock(MembershipDao.class);
        MembershipOptionSubscriptionDao subscriptionDao = mock(MembershipOptionSubscriptionDao.class);
        MembershipOptionDao membershipOptionDao = mock(MembershipOptionDao.class);

        Membership m1 = new Membership();
        m1.setId(1);
        Membership m2 = new Membership();
        m2.setId(5);

        when(membershipDao.all(any(SeasonScope.class))).thenReturn(new ArrayList<>(List.of(m1, m2)));
        when(subscriptionDao.findByMembershipIds(any())).thenReturn(List.of());

        try (TestContext tc = TestContext.openRequest(ctx -> {
            ctx.setMembershipDao(membershipDao);
            ctx.setMembershipOptionSubscriptionDao(subscriptionDao);
            ctx.setMembershipOptionDao(membershipOptionDao);
            ctx.setClubSeasonFilter(mockClubSeasonFilter());
        })) {
            MustacheHtml html = api.list(null);
            Map<String, Object> model = html.getModel();

            assertEquals("membership/membership.mustache", html.getTemplate());
            @SuppressWarnings("unchecked")
            List<Membership> memberships = (List<Membership>) model.get("memberships");
            // sorted descending by id: 5, 1
            assertEquals(5, memberships.get(0).getId());
            assertEquals(1, memberships.get(1).getId());
        }
    }

    @Test
    void listShouldGroupSubscriptionsByMembershipId() throws Exception {
        MembershipApi api = new MembershipApi();

        MembershipDao membershipDao = mock(MembershipDao.class);
        MembershipOptionSubscriptionDao subscriptionDao = mock(MembershipOptionSubscriptionDao.class);
        MembershipOptionDao membershipOptionDao = mock(MembershipOptionDao.class);

        Membership m = new Membership();
        m.setId(3);

        MembershipOptionSubscription sub = new MembershipOptionSubscription();
        sub.setMembership(m);

        when(membershipDao.all(any(SeasonScope.class))).thenReturn(new ArrayList<>(List.of(m)));
        when(subscriptionDao.findByMembershipIds(any())).thenReturn(List.of(sub));

        try (TestContext tc = TestContext.openRequest(ctx -> {
            ctx.setMembershipDao(membershipDao);
            ctx.setMembershipOptionSubscriptionDao(subscriptionDao);
            ctx.setMembershipOptionDao(membershipOptionDao);
            ctx.setClubSeasonFilter(mockClubSeasonFilter());
        })) {
            MustacheHtml html = api.list(null);
            @SuppressWarnings("unchecked")
            Map<String, List<MembershipOptionSubscription>> subscriptionsByMembership =
                    (Map<String, List<MembershipOptionSubscription>>) html.getModel().get("membershipSubscriptions");

            assertTrue(subscriptionsByMembership.containsKey("3"));
            assertEquals(1, subscriptionsByMembership.get("3").size());
        }
    }

    // --- createPage ---

    @Test
    void createPageShouldReturnEmptyMembershipWithStatuses() throws Exception {
        MembershipApi api = new MembershipApi();

        LicenseDao licenseDao = mock(LicenseDao.class);
        when(licenseDao.all()).thenReturn(List.of());

        try (TestContext tc = TestContext.openRequest(ctx -> {
            ctx.setMembershipDao(mock(MembershipDao.class));
            ctx.setMembershipOptionSubscriptionDao(mock(MembershipOptionSubscriptionDao.class));
            ctx.setMembershipOptionDao(mock(MembershipOptionDao.class));
            ctx.setLicenseDao(licenseDao);
            ctx.setClubSeasonFilter(mockClubSeasonFilter());
        })) {
            MustacheHtml html = api.createPage(null);
            Map<String, Object> model = html.getModel();

            assertEquals("membership/membershipNew.mustache", html.getTemplate());
            assertTrue(model.get("membership") instanceof Membership);
            MembershipStatus[] statuses = (MembershipStatus[]) model.get("statuses");
            assertEquals(MembershipStatus.values().length, statuses.length);
        }
    }

    // --- create ---

    @Test
    void createShouldPersistMembershipAndRedirect() throws Exception {
        MembershipApi api = new MembershipApi();

        MembershipDao membershipDao = mock(MembershipDao.class);

        try (TestContext tc = TestContext.openRequest(ctx -> {
            ctx.setMembershipDao(membershipDao);
            ctx.setMembershipOptionSubscriptionDao(mock(MembershipOptionSubscriptionDao.class));
            ctx.setMembershipOptionDao(mock(MembershipOptionDao.class));
            ctx.setClubSeasonDao(mockClubSeasonDao());
            ctx.setClubSeasonFilter(mockClubSeasonFilter());
            ctx.setUriInfo(mockUriInfo(URI.create("http://localhost:8080/membership")));
        })) {
            Response response = api.create(
                    "user@test.com", "A12345", "Doe", "John", "2000-01-01", null, null, null, "Lyon", "APPROVED", 1500, null, null);

            assertEquals(303, response.getStatus());
            verify(membershipDao).persist(any(Membership.class));
        }
    }

    @Test
    void createShouldDefaultNullAmountCentsToZero() throws Exception {
        MembershipApi api = new MembershipApi();

        MembershipDao membershipDao = mock(MembershipDao.class);
        List<Membership> captured = new ArrayList<>();
        org.mockito.Mockito.doAnswer(inv -> {
            captured.add(inv.getArgument(0));
            return null;
        }).when(membershipDao).persist(any(Membership.class));

        try (TestContext tc = TestContext.openRequest(ctx -> {
            ctx.setMembershipDao(membershipDao);
            ctx.setMembershipOptionSubscriptionDao(mock(MembershipOptionSubscriptionDao.class));
            ctx.setMembershipOptionDao(mock(MembershipOptionDao.class));
            ctx.setClubSeasonDao(mockClubSeasonDao());
            ctx.setClubSeasonFilter(mockClubSeasonFilter());
            ctx.setUriInfo(mockUriInfo(URI.create("http://localhost:8080/membership")));
        })) {
            api.create("user@test.com", "A12345", "Doe", "John", "2000-01-01", null, null, null, "Lyon", null, null, null, null);

            assertEquals(1, captured.size());
            assertEquals(0, captured.get(0).getAmountCents());
            assertEquals(MembershipStatus.PENDING_APPROVAL, captured.get(0).getStatus());
        }
    }

    @Test
    void createShouldPersistLicenseType() throws Exception {
        MembershipApi api = new MembershipApi();

        MembershipDao membershipDao = mock(MembershipDao.class);
        List<Membership> captured = new ArrayList<>();
        org.mockito.Mockito.doAnswer(inv -> {
            captured.add(inv.getArgument(0));
            return null;
        }).when(membershipDao).persist(any(Membership.class));

        try (TestContext tc = TestContext.openRequest(ctx -> {
            ctx.setMembershipDao(membershipDao);
            ctx.setMembershipOptionSubscriptionDao(mock(MembershipOptionSubscriptionDao.class));
            ctx.setMembershipOptionDao(mock(MembershipOptionDao.class));
            ctx.setClubSeasonDao(mockClubSeasonDao());
            ctx.setClubSeasonFilter(mockClubSeasonFilter());
            ctx.setUriInfo(mockUriInfo(URI.create("http://localhost:8080/membership")));
        })) {
            api.create(
                    "user@test.com", "A12345", "Doe", "John", "2000-01-01", null, null, null, "Lyon", "APPROVED", 1500, "a", null);

            assertEquals(1, captured.size());
            assertEquals("A", captured.get(0).getLicenseType());
        }
    }

    @Test
    void createShouldDefaultLicenseTypeToAWhenBlank() throws Exception {
        MembershipApi api = new MembershipApi();

        MembershipDao membershipDao = mock(MembershipDao.class);
        List<Membership> captured = new ArrayList<>();
        org.mockito.Mockito.doAnswer(inv -> {
            captured.add(inv.getArgument(0));
            return null;
        }).when(membershipDao).persist(any(Membership.class));

        try (TestContext tc = TestContext.openRequest(ctx -> {
            ctx.setMembershipDao(membershipDao);
            ctx.setMembershipOptionSubscriptionDao(mock(MembershipOptionSubscriptionDao.class));
            ctx.setMembershipOptionDao(mock(MembershipOptionDao.class));
            ctx.setClubSeasonDao(mockClubSeasonDao());
            ctx.setClubSeasonFilter(mockClubSeasonFilter());
            ctx.setUriInfo(mockUriInfo(URI.create("http://localhost:8080/membership")));
        })) {
            api.create(
                    "user@test.com", "A12345", "Doe", "John", "2000-01-01", null, null, null, "Lyon", "APPROVED", 1500, "", null);

            assertEquals(1, captured.size());
            assertEquals("A", captured.get(0).getLicenseType());
        }
    }

    @Test
    void createShouldRejectBlankCommuneDuDomicile() throws Exception {
        MembershipApi api = new MembershipApi();

        try (TestContext tc = TestContext.openRequest(ctx -> {
            ctx.setMembershipDao(mock(MembershipDao.class));
            ctx.setMembershipOptionSubscriptionDao(mock(MembershipOptionSubscriptionDao.class));
            ctx.setMembershipOptionDao(mock(MembershipOptionDao.class));
            ctx.setClubSeasonDao(mockClubSeasonDao());
            ctx.setClubSeasonFilter(mockClubSeasonFilter());
        })) {
            assertThrows(
                    BadRequestException.class,
                    () -> api.create(
                            "user@test.com",
                            "A12345",
                            "Doe",
                            "John",
                            "2000-01-01",
                            null,
                            null,
                            null,
                            "  ",
                            "APPROVED",
                            1500,
                            null,
                            null));
        }
    }

    // --- editPage ---

    @Test
    void editPageShouldReturnEditTemplateWithMembership() throws Exception {
        MembershipApi api = new MembershipApi();

        MembershipDao membershipDao = mock(MembershipDao.class);
        MembershipOptionSubscriptionDao subscriptionDao = mock(MembershipOptionSubscriptionDao.class);
        MembershipOptionDao membershipOptionDao = mock(MembershipOptionDao.class);
        LicenseDao licenseDao = mock(LicenseDao.class);

        Membership m = new Membership();
        m.setId(10);

        when(membershipDao.find(10)).thenReturn(m);
        when(subscriptionDao.findByMembershipIds(any())).thenReturn(List.of());
        when(membershipOptionDao.all(any(SeasonScope.class))).thenReturn(List.of());
        when(licenseDao.all()).thenReturn(List.of());

        try (TestContext tc = TestContext.openRequest(ctx -> {
            ctx.setMembershipDao(membershipDao);
            ctx.setMembershipOptionSubscriptionDao(subscriptionDao);
            ctx.setMembershipOptionDao(membershipOptionDao);
            ctx.setLicenseDao(licenseDao);
            ctx.setClubSeasonDao(mockClubSeasonDao());
            ctx.setClubSeasonFilter(mockClubSeasonFilter());
        })) {
            MustacheHtml html = api.editPage(10);
            Map<String, Object> model = html.getModel();

            assertEquals("membership/membershipEdit.mustache", html.getTemplate());
            assertEquals(m, model.get("membership"));
        }
    }

    @Test
    void editPageShouldThrowNotFoundWhenMembershipMissing() throws Exception {
        MembershipApi api = new MembershipApi();

        MembershipDao membershipDao = mock(MembershipDao.class);
        when(membershipDao.find(99)).thenReturn(null);

        try (TestContext tc = TestContext.openRequest(ctx -> {
            ctx.setMembershipDao(membershipDao);
            ctx.setMembershipOptionSubscriptionDao(mock(MembershipOptionSubscriptionDao.class));
            ctx.setMembershipOptionDao(mock(MembershipOptionDao.class));
        })) {
            assertThrows(NotFoundException.class, () -> api.editPage(99));
        }
    }

    // --- update ---

    @Test
    void updateShouldMergeAndRedirect() throws Exception {
        MembershipApi api = new MembershipApi();

        MembershipDao membershipDao = mock(MembershipDao.class);
        Membership m = new Membership();
        m.setId(5);
        when(membershipDao.find(5)).thenReturn(m);

        try (TestContext tc = TestContext.open(app -> {
            app.setLicensePriceService(mockLicensePriceService());
            app.setCaches(mockCaches());
        }, ctx -> {
            ctx.setMembershipDao(membershipDao);
            ctx.setMembershipOptionSubscriptionDao(mock(MembershipOptionSubscriptionDao.class));
            ctx.setMembershipOptionDao(mock(MembershipOptionDao.class));
            ctx.setClubSeasonDao(mockClubSeasonDao());
            ctx.setClubSeasonFilter(mockClubSeasonFilter());
            ctx.setUriInfo(mockUriInfo(URI.create("http://localhost:8080/membership")));
        })) {
            Response response = api.update(
                    5, "user@test.com", "B99", "Smith", "Jane", "1990-05-05", null, null, null, "Lyon", "PAID", 2000, 0, "B", null);

            assertEquals(303, response.getStatus());
            verify(membershipDao).merge(m);
        }
    }

    @Test
    void updateShouldRecalculateAmountCentsApplyingReduction() throws Exception {
        MembershipApi api = new MembershipApi();

        MembershipDao membershipDao = mock(MembershipDao.class);
        Membership m = new Membership();
        m.setId(12);
        m.setAmountCents(5000);
        m.setReductionCents(0);
        when(membershipDao.find(12)).thenReturn(m);

        LicensePriceService licensePriceService = mock(LicensePriceService.class);
        when(licensePriceService.getLicensePrice(any(), any(char.class))).thenReturn(5000);

        try (TestContext tc = TestContext.open(app -> {
            app.setLicensePriceService(licensePriceService);
            app.setCaches(mockCaches());
        }, ctx -> {
            ctx.setMembershipDao(membershipDao);
            ctx.setMembershipOptionSubscriptionDao(mock(MembershipOptionSubscriptionDao.class));
            ctx.setMembershipOptionDao(mock(MembershipOptionDao.class));
            ctx.setClubSeasonDao(mockClubSeasonDao());
            ctx.setClubSeasonFilter(mockClubSeasonFilter());
            ctx.setFind(mock(Find.class));
            ctx.setUriInfo(mockUriInfo(URI.create("http://localhost:8080/membership")));
        })) {
            Response response = api.update(
                    12,
                    "user@test.com",
                    "C12",
                    "Dupont",
                    "Alice",
                    "1992-01-01",
                    null,
                    null,
                    null,
                    "Lyon",
                    "APPROVED",
                    5000,
                    1500,
                    "A",
                    null);

            assertEquals(303, response.getStatus());
            assertEquals(1500, m.getReductionCents());
            assertEquals(3500, m.getAmountCents());
            verify(membershipDao).merge(m);
        }
    }

    @Test
    void updateShouldSetAmountToZeroWhenStatusIsFree() throws Exception {
        MembershipApi api = new MembershipApi();

        MembershipDao membershipDao = mock(MembershipDao.class);
        Membership m = new Membership();
        m.setId(55);
        m.setAmountCents(17300);
        m.setStatus(MembershipStatus.PAID);
        when(membershipDao.find(55)).thenReturn(m);

        try (TestContext tc = TestContext.open(app -> {
            app.setLicensePriceService(mockLicensePriceService());
            app.setCaches(mockCaches());
        }, ctx -> {
            ctx.setMembershipDao(membershipDao);
            ctx.setMembershipOptionSubscriptionDao(mock(MembershipOptionSubscriptionDao.class));
            ctx.setMembershipOptionDao(mock(MembershipOptionDao.class));
            ctx.setClubSeasonDao(mockClubSeasonDao());
            ctx.setClubSeasonFilter(mockClubSeasonFilter());
            ctx.setUriInfo(mockUriInfo(URI.create("http://localhost:8080/membership")));
        })) {
            Response response = api.update(
                    55, "user@test.com", "Y69643", "LARGE", "Gary", "2016-06-03", null, null, null, "Lyon", "FREE", 17300, 0, "A", null);

            assertEquals(303, response.getStatus());
            assertEquals(MembershipStatus.FREE, m.getStatus());
            assertEquals(0, m.getAmountCents());
            verify(membershipDao).merge(m);
        }
    }

    @Test
    void updateShouldRecalculateAmountFromFfeCategoryWhenBirthDateMissing() throws Exception {
        MembershipApi api = new MembershipApi();

        MembershipDao membershipDao = mock(MembershipDao.class);
        Membership m = new Membership();
        m.setId(47);
        m.setNrFfe("X67015");
        m.setAmountCents(4000);
        when(membershipDao.find(47)).thenReturn(m);

        LicensePriceService licensePriceService = mock(LicensePriceService.class);
        when(licensePriceService.getLicensePrice(eq("SenM"), eq('A'))).thenReturn(8200);
        when(licensePriceService.getLicensePrice(eq("SenM"), eq('B'))).thenReturn(4000);

        IPlayer player = mock(IPlayer.class);
        when(player.getCategory()).thenReturn("SenM");
        Find find = mock(Find.class);
        when(find.player("X67015", null)).thenReturn(player);

        try (TestContext tc = TestContext.open(app -> {
            app.setLicensePriceService(licensePriceService);
            app.setCaches(mockCaches());
        }, ctx -> {
            ctx.setMembershipDao(membershipDao);
            ctx.setMembershipOptionSubscriptionDao(mock(MembershipOptionSubscriptionDao.class));
            ctx.setMembershipOptionDao(mock(MembershipOptionDao.class));
            ctx.setFind(find);
            ctx.setClubSeasonDao(mockClubSeasonDao());
            ctx.setClubSeasonFilter(mockClubSeasonFilter());
            ctx.setUriInfo(mockUriInfo(URI.create("http://localhost:8080/membership/47/edit")));
        })) {
            api.update(
                    47,
                    "daniel.guillemand@gmail.com",
                    "X67015",
                    "GUILLEMAND",
                    "Daniel",
                    "",
                    null,
                    null,
                    null,
                    "Lyon",
                    "APPROVED",
                    4000,
                    0,
                    "A",
                    null);

            assertEquals(8200, m.getAmountCents());
            verify(membershipDao).merge(m);
        }
    }

    @Test
    void updateShouldThrowNotFoundWhenMembershipMissing() throws Exception {
        MembershipApi api = new MembershipApi();

        MembershipDao membershipDao = mock(MembershipDao.class);
        when(membershipDao.find(77)).thenReturn(null);

        try (TestContext tc = TestContext.openRequest(ctx -> {
            ctx.setMembershipDao(membershipDao);
            ctx.setMembershipOptionSubscriptionDao(mock(MembershipOptionSubscriptionDao.class));
            ctx.setMembershipOptionDao(mock(MembershipOptionDao.class));
        })) {
            assertThrows(NotFoundException.class,
                    () -> api.update(77, "u", "n", "l", "f", "d", null, null, null, null, "APPROVED", 100, 0, null, null));
        }
    }

    // --- addOption ---

    @Test
    void addOptionShouldPersistSubscriptionAndRedirect() throws Exception {
        MembershipApi api = new MembershipApi();

        MembershipDao membershipDao = mock(MembershipDao.class);
        MembershipOptionDao optionDao = mock(MembershipOptionDao.class);
        MembershipOptionSubscriptionDao subscriptionDao = mock(MembershipOptionSubscriptionDao.class);

        Membership m = new Membership();
        m.setId(3);
        m.setNrFfe("A111");
        MembershipOption opt = new MembershipOption();
        opt.setId(7);

        when(membershipDao.find(3)).thenReturn(m);
        when(optionDao.find(7)).thenReturn(opt);
        when(subscriptionDao.findByMembershipIds(any())).thenReturn(List.of());

        try (TestContext tc = TestContext.open(app -> {
            app.setLicensePriceService(mockLicensePriceService());
        }, ctx -> {
            ctx.setMembershipDao(membershipDao);
            ctx.setMembershipOptionDao(optionDao);
            ctx.setMembershipOptionSubscriptionDao(subscriptionDao);
            ctx.setFind(mock(Find.class));
            ctx.setUriInfo(mockUriInfoMultiPath(URI.create("http://localhost:8080/membership/3/edit")));
        })) {
            Response response = api.addOption(3, 7);

            assertEquals(303, response.getStatus());
            verify(subscriptionDao).persist(any(MembershipOptionSubscription.class));
        }
    }

    @Test
    void addOptionShouldThrowNotFoundWhenMembershipMissing() throws Exception {
        MembershipApi api = new MembershipApi();

        MembershipDao membershipDao = mock(MembershipDao.class);
        when(membershipDao.find(1)).thenReturn(null);

        try (TestContext tc = TestContext.openRequest(ctx -> {
            ctx.setMembershipDao(membershipDao);
            ctx.setMembershipOptionDao(mock(MembershipOptionDao.class));
            ctx.setMembershipOptionSubscriptionDao(mock(MembershipOptionSubscriptionDao.class));
        })) {
            assertThrows(NotFoundException.class, () -> api.addOption(1, 2));
        }
    }

    @Test
    void addOptionShouldThrowNotFoundWhenOptionMissing() throws Exception {
        MembershipApi api = new MembershipApi();

        MembershipDao membershipDao = mock(MembershipDao.class);
        MembershipOptionDao optionDao = mock(MembershipOptionDao.class);

        Membership m = new Membership();
        m.setId(1);
        when(membershipDao.find(1)).thenReturn(m);
        when(optionDao.find(99)).thenReturn(null);

        try (TestContext tc = TestContext.openRequest(ctx -> {
            ctx.setMembershipDao(membershipDao);
            ctx.setMembershipOptionDao(optionDao);
            ctx.setMembershipOptionSubscriptionDao(mock(MembershipOptionSubscriptionDao.class));
        })) {
            assertThrows(NotFoundException.class, () -> api.addOption(1, 99));
        }
    }

    // --- removeOption ---

    @Test
    void removeOptionShouldRemoveAndRedirect() throws Exception {
        MembershipApi api = new MembershipApi();

        MembershipOptionSubscriptionDao subscriptionDao = mock(MembershipOptionSubscriptionDao.class);
        MembershipDao membershipDao = mock(MembershipDao.class);

        Membership m = new Membership();
        m.setId(4);

        MembershipOptionSubscription sub = new MembershipOptionSubscription();
        sub.setId(8);
        sub.setMembership(m);

        when(subscriptionDao.find(8)).thenReturn(sub);

        try (TestContext tc = TestContext.openRequest(ctx -> {
            ctx.setMembershipDao(membershipDao);
            ctx.setMembershipOptionDao(mock(MembershipOptionDao.class));
            ctx.setMembershipOptionSubscriptionDao(subscriptionDao);
            ctx.setUriInfo(mockUriInfoMultiPath(URI.create("http://localhost:8080/membership/4/edit")));
        })) {
            Response response = api.removeOption(4, 8);

            assertEquals(303, response.getStatus());
            verify(subscriptionDao).remove(8);
        }
    }

    @Test
    void removeOptionShouldThrowNotFoundWhenSubscriptionMissing() throws Exception {
        MembershipApi api = new MembershipApi();

        MembershipOptionSubscriptionDao subscriptionDao = mock(MembershipOptionSubscriptionDao.class);
        when(subscriptionDao.find(55)).thenReturn(null);

        try (TestContext tc = TestContext.openRequest(ctx -> {
            ctx.setMembershipDao(mock(MembershipDao.class));
            ctx.setMembershipOptionDao(mock(MembershipOptionDao.class));
            ctx.setMembershipOptionSubscriptionDao(subscriptionDao);
        })) {
            assertThrows(NotFoundException.class, () -> api.removeOption(1, 55));
        }
    }

    @Test
    void removeOptionShouldThrowBadRequestWhenMembershipMismatch() throws Exception {
        MembershipApi api = new MembershipApi();

        MembershipOptionSubscriptionDao subscriptionDao = mock(MembershipOptionSubscriptionDao.class);

        Membership wrong = new Membership();
        wrong.setId(999);

        MembershipOptionSubscription sub = new MembershipOptionSubscription();
        sub.setId(10);
        sub.setMembership(wrong);

        when(subscriptionDao.find(10)).thenReturn(sub);

        try (TestContext tc = TestContext.openRequest(ctx -> {
            ctx.setMembershipDao(mock(MembershipDao.class));
            ctx.setMembershipOptionDao(mock(MembershipOptionDao.class));
            ctx.setMembershipOptionSubscriptionDao(subscriptionDao);
        })) {
            assertThrows(BadRequestException.class, () -> api.removeOption(1, 10));
        }
    }

    // --- delete ---

    @Test
    void deleteShouldRemoveSubscriptionsAndMembershipAndRedirect() throws Exception {
        MembershipApi api = new MembershipApi();

        MembershipDao membershipDao = mock(MembershipDao.class);
        MembershipOptionSubscriptionDao subscriptionDao = mock(MembershipOptionSubscriptionDao.class);

        Membership membership = new Membership();
        membership.setId(4);

        MembershipOptionSubscription sub = new MembershipOptionSubscription();
        sub.setId(8);
        sub.setMembership(membership);

        when(membershipDao.find(4)).thenReturn(membership);
        when(subscriptionDao.findByMembershipIds(List.of(4))).thenReturn(List.of(sub));

        try (TestContext tc = TestContext.openRequest(ctx -> {
            ctx.setMembershipDao(membershipDao);
            ctx.setMembershipOptionDao(mock(MembershipOptionDao.class));
            ctx.setMembershipOptionSubscriptionDao(subscriptionDao);
            ctx.setUriInfo(mockUriInfoMultiPath(URI.create("http://localhost:8080/membership?seasonId=2")));
        })) {
            Response response = api.delete(4, 2);

            assertEquals(303, response.getStatus());
            verify(subscriptionDao).remove(8);
            verify(membershipDao).remove(4);
            assertEquals(URI.create("http://localhost:8080/membership?seasonId=2"), response.getLocation());
        }
    }

    @Test
    void deleteShouldThrowNotFoundWhenMembershipMissing() throws Exception {
        MembershipApi api = new MembershipApi();

        MembershipDao membershipDao = mock(MembershipDao.class);
        when(membershipDao.find(99)).thenReturn(null);

        try (TestContext tc = TestContext.openRequest(ctx -> {
            ctx.setMembershipDao(membershipDao);
            ctx.setMembershipOptionDao(mock(MembershipOptionDao.class));
            ctx.setMembershipOptionSubscriptionDao(mock(MembershipOptionSubscriptionDao.class));
        })) {
            assertThrows(NotFoundException.class, () -> api.delete(99, null));
        }
    }

    @Test
    void exportCsvShouldIncludeMembershipsAndOptions() throws Exception {
        MembershipApi api = new MembershipApi();

        MembershipDao membershipDao = mock(MembershipDao.class);
        MembershipOptionSubscriptionDao subscriptionDao = mock(MembershipOptionSubscriptionDao.class);

        Membership membership = new Membership();
        membership.setId(42);
        membership.setUser("user@test.com");
        membership.setNrFfe("A12345");
        membership.setLastname("Dupont");
        membership.setFirstname("Jean");
        membership.setBirthDate("2000-01-01");
        membership.setStatus(MembershipStatus.PAID);
        membership.setCreatedAt(LocalDateTime.of(2026, 1, 1, 10, 0));
        membership.setUpdatedAt(LocalDateTime.of(2026, 2, 1, 12, 30));

        MembershipOption option = new MembershipOption();
        option.setOptionValue("Licence adulte");

        MembershipOptionSubscription subscription = new MembershipOptionSubscription();
        subscription.setMembership(membership);
        subscription.setMembershipOption(option);

        when(membershipDao.all(any(SeasonScope.class))).thenReturn(List.of(membership));
        when(subscriptionDao.findByMembershipIds(any())).thenReturn(List.of(subscription));

        try (TestContext tc = TestContext.openRequest(ctx -> {
            ctx.setMembershipDao(membershipDao);
            ctx.setMembershipOptionSubscriptionDao(subscriptionDao);
            ctx.setClubSeasonFilter(mockClubSeasonFilter());
        })) {
            Response response = api.exportCsv(null);
            String csv = (String) response.getEntity();

            assertEquals("attachment; filename=memberships.csv", response.getHeaderString("Content-Disposition"));
            assertTrue(csv.startsWith(
                    "id;User;Nr FFE;Nom;Prénom;Date de naissance;Téléphone;Téléphone 2;Email 2;Commune du domicile;Status;Options;Created;Updated\n"));
            assertTrue(csv.contains(
                    "42;\"user@test.com\";\"A12345\";\"Dupont\";\"Jean\";\"2000-01-01\";;;;;\"PAID\";\"Licence adulte\";"));
        }
    }

    @Test
    void exportPdfShouldUseSelectedSeason() throws Exception {
        MembershipApi api = new MembershipApi();
        MembershipDao membershipDao = mock(MembershipDao.class);
        MembershipOptionSubscriptionDao subscriptionDao = mock(MembershipOptionSubscriptionDao.class);
        LicenseDao licenseDao = mock(LicenseDao.class);
        ClubSeasonFilter seasonFilter = mockClubSeasonFilter();
        MembershipReportService reportService = mock(MembershipReportService.class);
        SeasonScope scope = SeasonScope.all();
        byte[] pdf = "%PDF-test".getBytes(java.nio.charset.StandardCharsets.US_ASCII);

        when(seasonFilter.resolve(3)).thenReturn(scope);
        when(membershipDao.all(scope)).thenReturn(List.of());
        when(subscriptionDao.findByMembershipIds(any())).thenReturn(List.of());
        when(licenseDao.all()).thenReturn(List.of());
        when(reportService.generate(List.of(), Map.of(), List.of(), scope)).thenReturn(pdf);

        try (TestContext tc = TestContext.open(app -> {
            app.setMembershipReportService(reportService);
            app.setLicensePriceService(mock(LicensePriceService.class));
        }, ctx -> {
            ctx.setMembershipDao(membershipDao);
            ctx.setMembershipOptionSubscriptionDao(subscriptionDao);
            ctx.setLicenseDao(licenseDao);
            ctx.setClubSeasonFilter(seasonFilter);
        })) {
            Response response = api.exportPdf(3);

            assertEquals(200, response.getStatus());
            assertSame(pdf, response.getEntity());
            assertTrue(response.getHeaderString("Content-Disposition").startsWith("attachment; filename=adhesions-"));
            verify(membershipDao).all(scope);
            verify(reportService).generate(List.of(), Map.of(), List.of(), scope);
        }
    }

    @Test
    void exportPdfShouldCountPersistedLicenseType() throws Exception {
        MembershipApi api = new MembershipApi();
        MembershipDao membershipDao = mock(MembershipDao.class);
        MembershipOptionSubscriptionDao subscriptionDao = mock(MembershipOptionSubscriptionDao.class);
        LicenseDao licenseDao = mock(LicenseDao.class);
        ClubSeasonFilter seasonFilter = mockClubSeasonFilter();
        MembershipReportService reportService = mock(MembershipReportService.class);
        SeasonScope scope = SeasonScope.all();
        byte[] pdf = "%PDF-test".getBytes(java.nio.charset.StandardCharsets.US_ASCII);

        Membership membership = new Membership();
        membership.setId(1);
        membership.setLicenseType("A");
        membership.setAmountCents(4000);
        membership.setBirthDate("2000-01-01");
        membership.setStatus(MembershipStatus.APPROVED);

        when(seasonFilter.resolve(null)).thenReturn(scope);
        when(membershipDao.all(scope)).thenReturn(List.of(membership));
        when(subscriptionDao.findByMembershipIds(any())).thenReturn(List.of());
        when(licenseDao.all()).thenReturn(List.of(new License("A"), new License("B")));
        when(reportService.generate(
                        eq(List.of(membership)),
                        eq(Map.of()),
                        org.mockito.ArgumentMatchers.any(),
                        eq(scope)))
                .thenReturn(pdf);

        try (TestContext tc = TestContext.open(app -> {
            app.setMembershipReportService(reportService);
            app.setLicensePriceService(mock(LicensePriceService.class));
        }, ctx -> {
            ctx.setMembershipDao(membershipDao);
            ctx.setMembershipOptionSubscriptionDao(subscriptionDao);
            ctx.setLicenseDao(licenseDao);
            ctx.setClubSeasonFilter(seasonFilter);
        })) {
            Response response = api.exportPdf(null);

            assertEquals(200, response.getStatus());
            org.mockito.ArgumentCaptor<List<MembershipSummarySection>> summaryCaptor =
                    org.mockito.ArgumentCaptor.forClass(List.class);
            verify(reportService)
                    .generate(
                            eq(List.of(membership)),
                            eq(Map.of()),
                            summaryCaptor.capture(),
                            eq(scope));
            assertEquals(1, licenseLine(summaryCaptor.getValue(), "Licence A").count());
            assertEquals(1, licenseLine(summaryCaptor.getValue(), "Licence A").approvedCount());
            assertEquals(4000, licenseLine(summaryCaptor.getValue(), "Licence A").amountCents());
            assertEquals(4000, licenseLine(summaryCaptor.getValue(), "Licence A").approvedAmountCents());
        }
    }

    @Test
    void exportPdfShouldCountPersistedLicenseTypeB() throws Exception {
        MembershipApi api = new MembershipApi();
        MembershipDao membershipDao = mock(MembershipDao.class);
        MembershipOptionSubscriptionDao subscriptionDao = mock(MembershipOptionSubscriptionDao.class);
        LicenseDao licenseDao = mock(LicenseDao.class);
        ClubSeasonFilter seasonFilter = mockClubSeasonFilter();
        MembershipReportService reportService = mock(MembershipReportService.class);
        SeasonScope scope = SeasonScope.all();
        byte[] pdf = "%PDF-test".getBytes(java.nio.charset.StandardCharsets.US_ASCII);

        Membership membership = new Membership();
        membership.setId(1);
        membership.setLicenseType("B");
        membership.setAmountCents(2500);
        membership.setBirthDate("2000-01-01");
        membership.setStatus(MembershipStatus.APPROVED);

        when(seasonFilter.resolve(null)).thenReturn(scope);
        when(membershipDao.all(scope)).thenReturn(List.of(membership));
        when(subscriptionDao.findByMembershipIds(any())).thenReturn(List.of());
        when(licenseDao.all()).thenReturn(List.of(new License("A"), new License("B")));
        when(reportService.generate(
                        eq(List.of(membership)),
                        eq(Map.of()),
                        org.mockito.ArgumentMatchers.any(),
                        eq(scope)))
                .thenReturn(pdf);

        try (TestContext tc = TestContext.open(app -> {
            app.setMembershipReportService(reportService);
            app.setLicensePriceService(mock(LicensePriceService.class));
        }, ctx -> {
            ctx.setMembershipDao(membershipDao);
            ctx.setMembershipOptionSubscriptionDao(subscriptionDao);
            ctx.setLicenseDao(licenseDao);
            ctx.setClubSeasonFilter(seasonFilter);
        })) {
            api.exportPdf(null);

            org.mockito.ArgumentCaptor<List<MembershipSummarySection>> summaryCaptor =
                    org.mockito.ArgumentCaptor.forClass(List.class);
            verify(reportService)
                    .generate(
                            eq(List.of(membership)),
                            eq(Map.of()),
                            summaryCaptor.capture(),
                            eq(scope));
            assertEquals(1, licenseLine(summaryCaptor.getValue(), "Licence B").count());
            assertEquals(1, licenseLine(summaryCaptor.getValue(), "Licence B").approvedCount());
            assertEquals(2500, licenseLine(summaryCaptor.getValue(), "Licence B").amountCents());
            assertEquals(2500, licenseLine(summaryCaptor.getValue(), "Licence B").approvedAmountCents());
        }
    }

    @Test
    void exportPdfShouldInferLicenseBWhenTypeMissing() throws Exception {
        MembershipApi api = new MembershipApi();
        MembershipDao membershipDao = mock(MembershipDao.class);
        MembershipOptionSubscriptionDao subscriptionDao = mock(MembershipOptionSubscriptionDao.class);
        LicenseDao licenseDao = mock(LicenseDao.class);
        LicensePriceService licensePriceService = mock(LicensePriceService.class);
        ClubSeasonFilter seasonFilter = mockClubSeasonFilter();
        MembershipReportService reportService = mock(MembershipReportService.class);
        SeasonScope scope = SeasonScope.all();
        byte[] pdf = "%PDF-test".getBytes(java.nio.charset.StandardCharsets.US_ASCII);

        Membership membership = new Membership();
        membership.setId(1);
        membership.setAmountCents(2500);
        membership.setBirthDate("2000-01-01");

        when(seasonFilter.resolve(null)).thenReturn(scope);
        when(membershipDao.all(scope)).thenReturn(List.of(membership));
        when(subscriptionDao.findByMembershipIds(any())).thenReturn(List.of());
        when(licenseDao.all()).thenReturn(List.of(new License("A"), new License("B")));
        when(licensePriceService.getLicensePrice(org.mockito.ArgumentMatchers.anyString(), eq('B')))
                .thenReturn(2500);
        when(reportService.generate(
                        eq(List.of(membership)),
                        eq(Map.of()),
                        org.mockito.ArgumentMatchers.any(),
                        eq(scope)))
                .thenReturn(pdf);

        try (TestContext tc = TestContext.open(app -> {
            app.setMembershipReportService(reportService);
            app.setLicensePriceService(licensePriceService);
        }, ctx -> {
            ctx.setMembershipDao(membershipDao);
            ctx.setMembershipOptionSubscriptionDao(subscriptionDao);
            ctx.setLicenseDao(licenseDao);
            ctx.setClubSeasonFilter(seasonFilter);
        })) {
            api.exportPdf(null);

            org.mockito.ArgumentCaptor<List<MembershipSummarySection>> summaryCaptor =
                    org.mockito.ArgumentCaptor.forClass(List.class);
            verify(reportService)
                    .generate(
                            eq(List.of(membership)),
                            eq(Map.of()),
                            summaryCaptor.capture(),
                            eq(scope));
            assertEquals(1, licenseLine(summaryCaptor.getValue(), "Licence B").count());
        }
    }

    @Test
    void exportPdfShouldDefaultLicenseATypeWhenMissingAndAmountUnknown() throws Exception {
        MembershipApi api = new MembershipApi();
        MembershipDao membershipDao = mock(MembershipDao.class);
        MembershipOptionSubscriptionDao subscriptionDao = mock(MembershipOptionSubscriptionDao.class);
        LicenseDao licenseDao = mock(LicenseDao.class);
        LicensePriceService licensePriceService = mock(LicensePriceService.class);
        ClubSeasonFilter seasonFilter = mockClubSeasonFilter();
        MembershipReportService reportService = mock(MembershipReportService.class);
        SeasonScope scope = SeasonScope.all();
        byte[] pdf = "%PDF-test".getBytes(java.nio.charset.StandardCharsets.US_ASCII);

        Membership membership = new Membership();
        membership.setId(1);
        membership.setAmountCents(16400);
        membership.setBirthDate("2000-01-01");

        when(seasonFilter.resolve(null)).thenReturn(scope);
        when(membershipDao.all(scope)).thenReturn(List.of(membership));
        when(subscriptionDao.findByMembershipIds(any())).thenReturn(List.of());
        when(licenseDao.all()).thenReturn(List.of(new License("A"), new License("B")));
        when(reportService.generate(
                        eq(List.of(membership)),
                        eq(Map.of()),
                        org.mockito.ArgumentMatchers.any(),
                        eq(scope)))
                .thenReturn(pdf);

        try (TestContext tc = TestContext.open(app -> {
            app.setMembershipReportService(reportService);
            app.setLicensePriceService(licensePriceService);
        }, ctx -> {
            ctx.setMembershipDao(membershipDao);
            ctx.setMembershipOptionSubscriptionDao(subscriptionDao);
            ctx.setLicenseDao(licenseDao);
            ctx.setClubSeasonFilter(seasonFilter);
        })) {
            api.exportPdf(null);

            org.mockito.ArgumentCaptor<List<MembershipSummarySection>> summaryCaptor =
                    org.mockito.ArgumentCaptor.forClass(List.class);
            verify(reportService)
                    .generate(
                            eq(List.of(membership)),
                            eq(Map.of()),
                            summaryCaptor.capture(),
                            eq(scope));
            assertEquals(1, licenseLine(summaryCaptor.getValue(), "Licence A").count());
            assertEquals(16400, licenseLine(summaryCaptor.getValue(), "Licence A").amountCents());
            assertEquals(0, licenseLine(summaryCaptor.getValue(), "Licence A").approvedAmountCents());
        }
    }

    @Test
    void exportPdfShouldSumApprovedAmountOnly() throws Exception {
        MembershipApi api = new MembershipApi();
        MembershipDao membershipDao = mock(MembershipDao.class);
        MembershipOptionSubscriptionDao subscriptionDao = mock(MembershipOptionSubscriptionDao.class);
        LicenseDao licenseDao = mock(LicenseDao.class);
        ClubSeasonFilter seasonFilter = mockClubSeasonFilter();
        MembershipReportService reportService = mock(MembershipReportService.class);
        SeasonScope scope = SeasonScope.all();
        byte[] pdf = "%PDF-test".getBytes(java.nio.charset.StandardCharsets.US_ASCII);

        Membership approved = new Membership();
        approved.setId(1);
        approved.setLicenseType("A");
        approved.setAmountCents(4000);
        approved.setBirthDate("2000-01-01");
        approved.setStatus(MembershipStatus.APPROVED);

        Membership pending = new Membership();
        pending.setId(2);
        pending.setLicenseType("B");
        pending.setAmountCents(2500);
        pending.setBirthDate("2000-01-01");
        pending.setStatus(MembershipStatus.PENDING_APPROVAL);

        when(seasonFilter.resolve(null)).thenReturn(scope);
        when(membershipDao.all(scope)).thenReturn(List.of(approved, pending));
        when(subscriptionDao.findByMembershipIds(any())).thenReturn(List.of());
        when(licenseDao.all()).thenReturn(List.of(new License("A"), new License("B")));
        when(reportService.generate(
                        eq(List.of(approved, pending)),
                        eq(Map.of()),
                        org.mockito.ArgumentMatchers.any(),
                        eq(scope)))
                .thenReturn(pdf);

        try (TestContext tc = TestContext.open(app -> {
            app.setMembershipReportService(reportService);
            app.setLicensePriceService(mock(LicensePriceService.class));
        }, ctx -> {
            ctx.setMembershipDao(membershipDao);
            ctx.setMembershipOptionSubscriptionDao(subscriptionDao);
            ctx.setLicenseDao(licenseDao);
            ctx.setClubSeasonFilter(seasonFilter);
        })) {
            api.exportPdf(null);

            org.mockito.ArgumentCaptor<List<MembershipSummarySection>> summaryCaptor =
                    org.mockito.ArgumentCaptor.forClass(List.class);
            verify(reportService)
                    .generate(
                            eq(List.of(approved, pending)),
                            eq(Map.of()),
                            summaryCaptor.capture(),
                            eq(scope));
            assertEquals(4000, licenseLine(summaryCaptor.getValue(), "Licence A").approvedAmountCents());
            assertEquals(0, licenseLine(summaryCaptor.getValue(), "Licence A").paidAmountCents());
            assertEquals(1, licenseLine(summaryCaptor.getValue(), "Licence A").approvedCount());
            assertEquals(2500, licenseLine(summaryCaptor.getValue(), "Licence B").amountCents());
            assertEquals(0, licenseLine(summaryCaptor.getValue(), "Licence B").approvedAmountCents());
            assertEquals(0, licenseLine(summaryCaptor.getValue(), "Licence B").approvedCount());
            assertEquals(0, licenseLine(summaryCaptor.getValue(), "Licence B").paidAmountCents());
        }
    }

    @Test
    void exportPdfShouldSumPaidAmountOnly() throws Exception {
        MembershipApi api = new MembershipApi();
        MembershipDao membershipDao = mock(MembershipDao.class);
        MembershipOptionSubscriptionDao subscriptionDao = mock(MembershipOptionSubscriptionDao.class);
        LicenseDao licenseDao = mock(LicenseDao.class);
        ClubSeasonFilter seasonFilter = mockClubSeasonFilter();
        MembershipReportService reportService = mock(MembershipReportService.class);
        SeasonScope scope = SeasonScope.all();
        byte[] pdf = "%PDF-test".getBytes(java.nio.charset.StandardCharsets.US_ASCII);

        Membership paid = new Membership();
        paid.setId(1);
        paid.setLicenseType("A");
        paid.setAmountCents(4000);
        paid.setBirthDate("2000-01-01");
        paid.setStatus(MembershipStatus.PAID);

        Membership approved = new Membership();
        approved.setId(2);
        approved.setLicenseType("B");
        approved.setAmountCents(2500);
        approved.setBirthDate("2000-01-01");
        approved.setStatus(MembershipStatus.APPROVED);

        when(seasonFilter.resolve(null)).thenReturn(scope);
        when(membershipDao.all(scope)).thenReturn(List.of(paid, approved));
        when(subscriptionDao.findByMembershipIds(any())).thenReturn(List.of());
        when(licenseDao.all()).thenReturn(List.of(new License("A"), new License("B")));
        when(reportService.generate(
                        eq(List.of(paid, approved)),
                        eq(Map.of()),
                        org.mockito.ArgumentMatchers.any(),
                        eq(scope)))
                .thenReturn(pdf);

        try (TestContext tc = TestContext.open(app -> {
            app.setMembershipReportService(reportService);
            app.setLicensePriceService(mock(LicensePriceService.class));
        }, ctx -> {
            ctx.setMembershipDao(membershipDao);
            ctx.setMembershipOptionSubscriptionDao(subscriptionDao);
            ctx.setLicenseDao(licenseDao);
            ctx.setClubSeasonFilter(seasonFilter);
        })) {
            api.exportPdf(null);

            org.mockito.ArgumentCaptor<List<MembershipSummarySection>> summaryCaptor =
                    org.mockito.ArgumentCaptor.forClass(List.class);
            verify(reportService)
                    .generate(
                            eq(List.of(paid, approved)),
                            eq(Map.of()),
                            summaryCaptor.capture(),
                            eq(scope));
            assertEquals(4000, licenseLine(summaryCaptor.getValue(), "Licence A").paidAmountCents());
            assertEquals(0, licenseLine(summaryCaptor.getValue(), "Licence A").approvedAmountCents());
            assertEquals(2500, licenseLine(summaryCaptor.getValue(), "Licence B").approvedAmountCents());
            assertEquals(0, licenseLine(summaryCaptor.getValue(), "Licence B").paidAmountCents());
        }
    }

    @Test
    void exportPdfShouldExcludeFreeAmountsFromSummary() throws Exception {
        MembershipApi api = new MembershipApi();
        MembershipDao membershipDao = mock(MembershipDao.class);
        MembershipOptionSubscriptionDao subscriptionDao = mock(MembershipOptionSubscriptionDao.class);
        LicenseDao licenseDao = mock(LicenseDao.class);
        ClubSeasonFilter seasonFilter = mockClubSeasonFilter();
        MembershipReportService reportService = mock(MembershipReportService.class);
        SeasonScope scope = SeasonScope.all();
        byte[] pdf = "%PDF-test".getBytes(java.nio.charset.StandardCharsets.US_ASCII);

        Membership free = new Membership();
        free.setId(1);
        free.setLicenseType("A");
        free.setAmountCents(17300);
        free.setBirthDate("2000-01-01");
        free.setStatus(MembershipStatus.FREE);

        Membership paid = new Membership();
        paid.setId(2);
        paid.setLicenseType("A");
        paid.setAmountCents(4000);
        paid.setBirthDate("2000-01-01");
        paid.setStatus(MembershipStatus.PAID);

        when(seasonFilter.resolve(null)).thenReturn(scope);
        when(membershipDao.all(scope)).thenReturn(List.of(free, paid));
        when(subscriptionDao.findByMembershipIds(any())).thenReturn(List.of());
        when(licenseDao.all()).thenReturn(List.of(new License("A")));
        when(reportService.generate(
                        eq(List.of(free, paid)),
                        eq(Map.of()),
                        org.mockito.ArgumentMatchers.any(),
                        eq(scope)))
                .thenReturn(pdf);

        try (TestContext tc = TestContext.open(app -> {
            app.setMembershipReportService(reportService);
            app.setLicensePriceService(mock(LicensePriceService.class));
        }, ctx -> {
            ctx.setMembershipDao(membershipDao);
            ctx.setMembershipOptionSubscriptionDao(subscriptionDao);
            ctx.setLicenseDao(licenseDao);
            ctx.setClubSeasonFilter(seasonFilter);
        })) {
            api.exportPdf(null);

            org.mockito.ArgumentCaptor<List<MembershipSummarySection>> summaryCaptor =
                    org.mockito.ArgumentCaptor.forClass(List.class);
            verify(reportService)
                    .generate(
                            eq(List.of(free, paid)),
                            eq(Map.of()),
                            summaryCaptor.capture(),
                            eq(scope));
            MembershipSummaryLine licenceA = licenseLine(summaryCaptor.getValue(), "Licence A");
            assertEquals(2, licenceA.count());
            assertEquals(4000, licenceA.amountCents());
            assertEquals(0, licenceA.approvedAmountCents());
            assertEquals(4000, licenceA.paidAmountCents());
        }
    }

    // --- helpers ---

    private static MembershipSummaryLine licenseLine(List<MembershipSummarySection> sections, String label) {
        return sections.stream()
                .filter(section -> MembershipSummarySection.LICENSES_KEY.equals(section.sectionKey()))
                .map(MembershipSummarySection::lines)
                .map(lines -> lines.get(label))
                .filter(line -> line != null)
                .findFirst()
                .orElseThrow(() -> new AssertionError("Missing license line: " + label));
    }

    private static ClubSeasonFilter mockClubSeasonFilter() {
        ClubSeasonFilter filter = mock(ClubSeasonFilter.class);
        when(filter.resolve(any())).thenReturn(SeasonScope.all());
        doAnswer(invocation -> {
            Map<String, Object> model = invocation.getArgument(0);
            model.put("seasons", List.of());
            model.put("seasonId", invocation.getArgument(1));
            return null;
        }).when(filter).addToModel(any(), any());
        return filter;
    }

    private static ClubSeasonDao mockClubSeasonDao() {
        ClubSeasonDao dao = mock(ClubSeasonDao.class);
        when(dao.findCurrent()).thenReturn(null);
        return dao;
    }

    private static LicensePriceService mockLicensePriceService() {
        LicensePriceService service = mock(LicensePriceService.class);
        when(service.getLicensePrice(any(), any(char.class))).thenReturn(0);
        return service;
    }

    private static Caches mockCaches() {
        Caches caches = mock(Caches.class);
        @SuppressWarnings("unchecked")
        Cache<String, Double> debtCache = mock(Cache.class);
        when(caches.getDebtCache()).thenReturn(debtCache);
        return caches;
    }

    private static UriInfo mockUriInfo(URI target) {
        UriInfo uriInfo = mock(UriInfo.class);
        UriBuilder uriBuilder = mock(UriBuilder.class);
        when(uriInfo.getBaseUriBuilder()).thenReturn(uriBuilder);
        when(uriBuilder.path(any(String.class))).thenReturn(uriBuilder);
        when(uriBuilder.build()).thenReturn(target);
        return uriInfo;
    }

    private static UriInfo mockUriInfoMultiPath(URI target) {
        UriInfo uriInfo = mock(UriInfo.class);
        UriBuilder uriBuilder = mock(UriBuilder.class);
        when(uriInfo.getBaseUriBuilder()).thenReturn(uriBuilder);
        when(uriBuilder.path(any(String.class))).thenReturn(uriBuilder);
        when(uriBuilder.build()).thenReturn(target);
        return uriInfo;
    }
}
