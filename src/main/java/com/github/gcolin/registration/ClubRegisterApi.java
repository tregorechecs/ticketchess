package com.github.gcolin.registration;

import com.github.gcolin.auth.LoggedOnly;
import com.github.gcolin.platform.RequestContext;
import com.github.gcolin.platform.AppContext;
import com.github.gcolin.club.ClubSeason;
import com.github.gcolin.club.ClubSeasonDao;
import com.github.gcolin.club.SeasonScope;
import com.github.gcolin.membership.Membership;
import com.github.gcolin.membership.MembershipOption;
import com.github.gcolin.membership.MembershipOptionAccessRule;
import com.github.gcolin.membership.MembershipOptionFile;
import com.github.gcolin.membership.MembershipOptionFileDao;
import com.github.gcolin.membership.MembershipOptionFileService;
import com.github.gcolin.membership.MembershipOptionSubscription;
import com.github.gcolin.membership.MembershipStatus;
import com.github.gcolin.platform.Transactional;
import com.github.gcolin.membership.License;
import com.github.gcolin.player.LuceneDb;
import com.github.gcolin.player.IPlayer;
import com.github.gcolin.player.Player;
import com.github.gcolin.platform.ModelUtils;
import com.github.gcolin.player.Find;
import com.github.gcolin.auth.LoggedUser;
import com.github.gcolin.membership.LicensePriceService;
import com.github.gcolin.membership.LicenseDao;
import com.github.gcolin.membership.MembershipDao;
import com.github.gcolin.membership.MembershipOptionDao;
import com.github.gcolin.membership.MembershipOptionSubscriptionDao;
import com.github.gcolin.payment.DebtService;
import com.github.gcolin.payment.PaymentDao;
import com.github.gcolin.platform.Caches;
import com.github.gcolin.platform.Config;
import com.github.gcolin.platform.BroadcastMail;
import com.github.gcolin.platform.SendMail;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.FormParam;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.StreamingOutput;
import jakarta.ws.rs.core.UriInfo;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.WebApplicationException;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Collectors;
import org.apache.lucene.queryparser.classic.ParseException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.github.gcolin.platform.MustacheHtml;

@Path("club-register")
public class ClubRegisterApi {

    private static final LocalDate LICENSE_REFERENCE_DATE = LocalDate.of(2026, 9, 30);
    private static final Logger logger = LoggerFactory.getLogger(ClubRegisterApi.class);

    @GET
    public MustacheHtml page(
            @QueryParam("query") String query,
            @QueryParam("success") String success,
            @QueryParam("error") String error) {
        Map<String, Object> model = new HashMap<>();
        model.put("page", "clubregister");
        model.put("titleKey", "page.clubRegister");
        model.put("clubRegisterTitleKey", "clubRegister.title");
        model.put("clubRegisterDescriptionKey", "clubRegister.description");
        model.put("query", query);
        model.put("success", success);
        model.put("error", error);
        ClubSeason currentSeason = RequestContext.require().clubSeasonDao().findCurrent();
        SeasonScope scope = currentSeason != null ? SeasonScope.of(currentSeason) : SeasonScope.all();
        model.put("clubSeasonName", currentSeason != null ? currentSeason.getName() : "");

        boolean isLogged = RequestContext.require().loggedUser() != null && RequestContext.require().loggedUser().getEmail() != null;
        if (isLogged) {
            List<Membership> memberships = RequestContext.require().membershipDao().findByUser(RequestContext.require().loggedUser().getEmail(), scope);
            model.put("memberships", memberships);
            model.put("membershipDebt", RequestContext.require().debtService().calculateMembershipDebt(RequestContext.require().loggedUser().getEmail(), scope));
            model.put("stripePublic", Config.getStripePublicKey(AppContext.get().config().getProperties()));
            model.put("stripeSimulated", Config.isStripeSimulated(AppContext.get().config().getProperties()));
            model.put("stripeCardMembershipsEnabled", Config.isStripeCardEnabledForMemberships(AppContext.get().config().getProperties()));
            model.put("bankTransferMembershipsEnabled", Config.isBankTransferEnabledForMemberships(AppContext.get().config().getProperties()));
            model.put("paidMembershipPayments", RequestContext.require().paymentDao().findAllPaidWithMembershipsByUser(RequestContext.require().loggedUser().getEmail()));
            model.put("paidDonationPayments", RequestContext.require().paymentDao().findAllPaidDonationsByUser(RequestContext.require().loggedUser().getEmail()));
            List<Integer> membershipIds = memberships.stream().map(Membership::getId).collect(Collectors.toList());
            Map<String, List<MembershipOptionSubscription>> subscriptionsByMembership =
                RequestContext.require().membershipOptionSubscriptionDao().findByMembershipIds(membershipIds).stream()
                    .collect(Collectors.groupingBy(s -> s.getMembership().getId().toString()));
            model.put("membershipSubscriptions", subscriptionsByMembership);

            List<MembershipOptionSubscription> allSubscriptions = RequestContext.require().membershipOptionSubscriptionDao().findByMembershipIds(membershipIds);
            Map<Integer, MembershipOption> optionsById = new LinkedHashMap<>();
            for (MembershipOptionSubscription sub : allSubscriptions) {
                MembershipOption option = sub.getMembershipOption();
                if (option != null && option.getId() != null) {
                    optionsById.putIfAbsent(option.getId(), option);
                }
            }
            List<Integer> optionIds = new ArrayList<>(optionsById.keySet());
            List<MembershipOptionFile> optionFiles = RequestContext.require().membershipOptionFileDao().findByOptionIds(optionIds);
            Map<String, List<MembershipOptionFile>> filesByOptionId = optionFiles.stream()
                    .collect(Collectors.groupingBy(
                            f -> f.getMembershipOption().getId().toString(), LinkedHashMap::new, Collectors.toList()));
            model.put("sharedOptionFilesByOptionId", filesByOptionId);
            model.put("sharedOptions", new ArrayList<>(optionsById.values()));
        }
        if (isLogged && query != null) {
            if (query.isBlank()) {
                model.put("players", Collections.emptyList());
            } else {
                List<Player> players;
                try {
                    players = AppContext.get().luceneDb().searchJoueur(query, 20, null);
                } catch (ParseException | IOException e) {
                    throw new WebApplicationException(e);
                }
                model.put("players", players);
            }
        }

        return new MustacheHtml(model, "registration/clubRegister.mustache");
    }

    @POST
    @Path("select-player")
    @LoggedOnly
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Response selectPlayer(@FormParam("nrffe") String nrffe) {
        return redirectToMembershipOptions(nrffe, null, null, null, null, null);
    }

    @GET
    @Path("membership-options")
    @LoggedOnly
    public MustacheHtml membershipOptionsPage(
            @QueryParam("nrffe") String nrffe,
            @QueryParam("error") String error,
            @QueryParam("licenseType") String selectedLicenseType,
            @QueryParam("lastname") String lastname,
            @QueryParam("firstname") String firstname,
            @QueryParam("birthdate") String birthdate,
            @QueryParam("phone") String phone,
            @QueryParam("phone2") String phone2,
            @QueryParam("email2") String email2,
            @QueryParam("communeDuDomicile") String communeDuDomicile) {
        IPlayer player = null;
        boolean manualPlayer = nrffe == null || nrffe.isBlank();
        if (!manualPlayer) {
            player = RequestContext.require().find().player(nrffe, null);
            if (player == null) {
                throw new WebApplicationException(Response.Status.NOT_FOUND);
            }
        } else if (isBlank(lastname) || isBlank(firstname) || isBlank(birthdate)) {
            throw new WebApplicationException(Response.Status.BAD_REQUEST);
        }

        boolean young = manualPlayer ? ModelUtils.isYoung(calculateCategory(birthdate)) : player.isYoung();

        ClubSeason currentSeason = RequestContext.require().clubSeasonDao().findCurrent();
        List<MembershipOption> options = currentSeason != null
                ? RequestContext.require().membershipOptionDao().all(SeasonScope.of(currentSeason))
                : RequestContext.require().membershipOptionDao().all(SeasonScope.all());
        options.sort(Comparator.comparing(MembershipOption::getOptionType).thenComparing(MembershipOption::getOptionValue));

        // Build licenses list with prices (filtered by access rule)
        String category = manualPlayer ? calculateCategory(birthdate) : player.getCategory();
        List<License> allLicenses = RequestContext.require().licenseDao().all();
        allLicenses.sort(Comparator.comparing(License::getName));
        
        List<Map<String, Object>> licensesWithPrices = new ArrayList<>();
        for (License license : allLicenses) {
            // Filter licenses by access rule
            if (!isLicenseAccessible(license.getAccessRule(), young)) {
                continue;
            }
            Integer price = AppContext.get().licensePriceService().getLicensePrice(category, license.getName().charAt(0));
            Map<String, Object> licenseData = new HashMap<>();
            licenseData.put("name", license.getName());
            licenseData.put("id", license.getId());
            licenseData.put("priceCents", price != null ? price : 0);
            licensesWithPrices.add(licenseData);
        }

        // Build options with license ID for filtering
        List<Map<String, Object>> optionsWithLicenses = new ArrayList<>();
        for (MembershipOption option : options) {
            if (!isOptionAccessible(option, young)) {
                continue;
            }
            Map<String, Object> optionData = new HashMap<>();
            optionData.put("id", option.getId());
            optionData.put("optionType", option.getOptionType());
            optionData.put("optionValue", option.getOptionValue());
            optionData.put("amountCents", option.getAmountCents());
            optionData.put("accessRule", option.getAccessRule());
            // If option.license is null, it applies to all licenses (use 0 as marker)
            optionData.put("licenseId", option.getLicense() != null ? option.getLicense().getId() : 0);
            optionsWithLicenses.add(optionData);
        }

        Map<String, Object> model = new HashMap<>();
        model.put("nrffe", nrffe == null ? "" : nrffe);
        model.put("player", player);
        model.put("manualPlayer", manualPlayer);
        model.put("lastname", lastname);
        model.put("firstname", firstname);
        model.put("birthdate", birthdate);
        model.put("phone", phone == null ? "" : phone);
        model.put("phone2", phone2 == null ? "" : phone2);
        model.put("email2", email2 == null ? "" : email2);
        model.put("communeDuDomicile", communeDuDomicile == null ? "" : communeDuDomicile);
        model.put("options", optionsWithLicenses);
        model.put("playerYoung", young);
        model.put("error", error);
        model.put("selectedLicenseType", selectedLicenseType);
        model.put("licenses", licensesWithPrices);
        if (manualPlayer) {
            model.put("category", calculateCategory(birthdate));
        }
        return new MustacheHtml(model, "registration/clubMembershipOptions.mustache");
    }

    @POST
    @Path("membership-options")
    @LoggedOnly
    @Transactional
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Response saveMembershipOptions(
            @FormParam("nrffe") String nrffe,
            @FormParam("licenseType") String licenseType,
            @FormParam("lastname") String lastname,
            @FormParam("firstname") String firstname,
            @FormParam("birthdate") String birthdate,
            @FormParam("phone") String phone,
            @FormParam("phone2") String phone2,
            @FormParam("email2") String email2,
            @FormParam("communeDuDomicile") String communeDuDomicile,
            @FormParam("optionIds") List<String> optionIds) {
        boolean manualPlayer = nrffe == null || nrffe.isBlank();
        if (manualPlayer && (isBlank(lastname) || isBlank(firstname) || isBlank(birthdate))) {
            throw new WebApplicationException(Response.Status.BAD_REQUEST);
        }
        if (isBlank(phone)) {
            return redirectToMembershipOptions(
                    nrffe,
                    "phoneRequired",
                    licenseType,
                    lastname,
                    firstname,
                    birthdate,
                    phone,
                    phone2,
                    email2,
                    communeDuDomicile);
        }
        if (isBlank(communeDuDomicile)) {
            return redirectToMembershipOptions(
                    nrffe,
                    "communeRequired",
                    licenseType,
                    lastname,
                    firstname,
                    birthdate,
                    phone,
                    phone2,
                    email2,
                    communeDuDomicile);
        }

        List<Integer> ids = new ArrayList<>();
        if (optionIds != null) {
            for (String optionId : optionIds) {
                if (optionId != null && !optionId.isBlank()) {
                    ids.add(Integer.valueOf(optionId));
                }
            }
        }

        String membershipRef = manualPlayer ? "" : nrffe;

        Membership membership = new Membership();
        membership.setUser(RequestContext.require().loggedUser().getEmail());
        membership.setNrFfe(membershipRef);
        membership.setLastname(lastname);
        membership.setFirstname(firstname);
        membership.setBirthDate(birthdate);
        membership.setPhone(phone.trim());
        membership.setPhone2(isBlank(phone2) ? null : phone2.trim());
        membership.setEmail2(isBlank(email2) ? null : email2.trim());
        membership.setCommuneDuDomicile(communeDuDomicile.trim());
        membership.setClubRef(0);
        membership.setStatus(MembershipStatus.PENDING_APPROVAL);
        membership.setLicenseType(Membership.normalizeLicenseType(licenseType));
        membership.setSeason(RequestContext.require().clubSeasonDao().findCurrent());

        int totalAmountCents = 0;
        if (manualPlayer) {
            Integer licensePrice = calculateLicensePriceCents(birthdate, licenseType.charAt(0));
            totalAmountCents += licensePrice == null ? 0 : licensePrice;
        } else {
            IPlayer player = RequestContext.require().find().player(nrffe, null);
            if (player != null) {
                membership.setLastname(player.getName());
                membership.setFirstname(player.getFirstname());
                membership.setBirthDate(player.getBirthDate());
                Integer licensePrice = calculateLicensePriceCents(player, licenseType.charAt(0));
                totalAmountCents += licensePrice == null ? 0 : licensePrice;
            }
        }

        boolean young = manualPlayer
                ? ModelUtils.isYoung(calculateCategory(birthdate))
                : RequestContext.require().find().player(nrffe, null) != null && RequestContext.require().find().player(nrffe, null).isYoung();

        List<MembershipOption> selectedOptions = new ArrayList<>();
        for (Integer id : ids) {
            MembershipOption option = RequestContext.require().membershipOptionDao().find(id);
            if (option != null && isOptionAccessible(option, young)) {
                selectedOptions.add(option);
                totalAmountCents += option.getAmountCents() == null ? 0 : option.getAmountCents();
            }
        }
        // Persist an explicit computed amount (license + selected options), never negative.
        membership.setAmountCents(Math.max(0, totalAmountCents));
        RequestContext.require().membershipDao().persist(membership);

        for (MembershipOption option : selectedOptions) {
            MembershipOptionSubscription sub = new MembershipOptionSubscription();
            sub.setMembership(membership);
            sub.setMembershipOption(option);
            sub.setNrFfe(membershipRef);
            RequestContext.require().membershipOptionSubscriptionDao().persist(sub);
        }

        notifyMembershipSubmission(membership, licenseType, selectedOptions);
        AppContext.get().caches().getDebtCache().invalidateAll();

        URI redirect = RequestContext.require().uriInfo().getBaseUriBuilder()
                .path("club-register")
                .queryParam("success", "membership")
                .build();
        return Response.seeOther(redirect).build();
    }

    @GET
    @Path("files/{fileId}/download")
    @LoggedOnly
    public Response downloadSharedFile(@PathParam("fileId") Integer fileId) {
        MembershipOptionFile file = RequestContext.require().membershipOptionFileDao().findWithOption(fileId);
        if (file == null || file.getMembershipOption() == null || file.getMembershipOption().getId() == null) {
            throw new WebApplicationException(Response.Status.NOT_FOUND);
        }
        if (!userHasAccessToOption(file.getMembershipOption().getId())) {
            throw new WebApplicationException(Response.Status.FORBIDDEN);
        }
        try {
            var path = AppContext.get().membershipOptionFileService().resolveStoredFile(file);
            if (!Files.isRegularFile(path)) {
                throw new WebApplicationException(Response.Status.NOT_FOUND);
            }
            String contentType = file.getContentType() != null ? file.getContentType() : "application/octet-stream";
            String encodedName = URLEncoder.encode(file.getOriginalName(), StandardCharsets.UTF_8).replace("+", "%20");
            StreamingOutput stream = output -> Files.copy(path, output);
            return Response.ok(stream)
                    .type(contentType)
                    .header("Content-Disposition", "attachment; filename*=UTF-8''" + encodedName)
                    .build();
        } catch (WebApplicationException e) {
            throw e;
        } catch (Exception e) {
            logger.error("cannot download shared membership option file {}", fileId, e);
            throw new WebApplicationException("Cannot download file", 500);
        }
    }

    private boolean userHasAccessToOption(Integer optionId) {
        if (RequestContext.require().loggedUser() == null || RequestContext.require().loggedUser().getEmail() == null || optionId == null) {
            return false;
        }
        List<Membership> memberships = RequestContext.require().membershipDao().findByUser(RequestContext.require().loggedUser().getEmail());
        List<Integer> membershipIds = memberships.stream()
                .map(Membership::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toList());
        return RequestContext.require().membershipOptionSubscriptionDao().findByMembershipIds(membershipIds).stream()
                .anyMatch(sub -> sub.getMembershipOption() != null
                        && optionId.equals(sub.getMembershipOption().getId()));
    }

    @POST
    @Path("{id}/confirm")
    @LoggedOnly
    @Transactional
    public Response confirmMembership(@PathParam("id") Integer id) {
        Membership membership = RequestContext.require().membershipDao().find(id);
        if (membership == null) {
            throw new WebApplicationException(Response.Status.NOT_FOUND);
        }
        if (!RequestContext.require().loggedUser().getEmail().equals(membership.getUser())) {
            throw new WebApplicationException(Response.Status.FORBIDDEN);
        }
        if (membership.getStatus() == MembershipStatus.PENDING_CONFIRMATION) {
            membership.setStatus(MembershipStatus.APPROVED);
            RequestContext.require().membershipDao().merge(membership);
            AppContext.get().caches().getDebtCache().invalidateAll();
        }

        URI redirect = RequestContext.require().uriInfo().getBaseUriBuilder()
                .path("club-register")
                .queryParam("success", "confirmation")
                .build();
        return Response.seeOther(redirect).build();
    }

    @GET
    @Path("{id}/edit")
    @LoggedOnly
    public MustacheHtml editMembershipPage(@PathParam("id") Integer id, @QueryParam("error") String error) {
        Membership membership = requireOwnedMembership(id);
        Map<String, Object> model = new HashMap<>();
        model.put("membership", membership);
        model.put("error", error);
        model.put("titleKey", "clubRegister.membership.editTitle");
        return new MustacheHtml(model, "registration/clubMembershipEdit.mustache");
    }

    @POST
    @Path("{id}/edit")
    @LoggedOnly
    @Transactional
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Response updateMembershipDetails(
            @PathParam("id") Integer id,
            @FormParam("lastname") String lastname,
            @FormParam("firstname") String firstname,
            @FormParam("phone") String phone,
            @FormParam("phone2") String phone2,
            @FormParam("email2") String email2,
            @FormParam("communeDuDomicile") String communeDuDomicile) {
        Membership membership = requireOwnedMembership(id);
        if (isBlank(lastname) || isBlank(firstname)) {
            return redirectToMembershipEdit(id, "nameRequired");
        }
        if (isBlank(phone)) {
            return redirectToMembershipEdit(id, "phoneRequired");
        }
        if (isBlank(communeDuDomicile)) {
            return redirectToMembershipEdit(id, "communeRequired");
        }
        membership.setLastname(lastname.trim());
        membership.setFirstname(firstname.trim());
        membership.setPhone(phone.trim());
        membership.setPhone2(isBlank(phone2) ? null : phone2.trim());
        membership.setEmail2(isBlank(email2) ? null : email2.trim());
        membership.setCommuneDuDomicile(communeDuDomicile.trim());
        RequestContext.require().membershipDao().merge(membership);

        URI redirect = RequestContext.require().uriInfo().getBaseUriBuilder()
                .path("club-register")
                .queryParam("success", "membershipUpdated")
                .build();
        return Response.seeOther(redirect).build();
    }

    private Membership requireOwnedMembership(Integer id) {
        Membership membership = RequestContext.require().membershipDao().find(id);
        if (membership == null) {
            throw new WebApplicationException(Response.Status.NOT_FOUND);
        }
        if (!RequestContext.require().loggedUser().getEmail().equals(membership.getUser())) {
            throw new WebApplicationException(Response.Status.FORBIDDEN);
        }
        return membership;
    }

    private Response redirectToMembershipEdit(Integer id, String error) {
        var uriBuilder = RequestContext.require().uriInfo().getBaseUriBuilder()
                .path("club-register")
                .path(String.valueOf(id))
                .path("edit");
        if (error != null && !error.isBlank()) {
            uriBuilder.queryParam("error", error);
        }
        return Response.seeOther(uriBuilder.build()).build();
    }

    private Response redirectToMembershipOptions(
            String nrffe,
            String error,
            String licenseType,
            String lastname,
            String firstname,
            String birthdate) {
        return redirectToMembershipOptions(
                nrffe, error, licenseType, lastname, firstname, birthdate, null, null, null, null);
    }

    private Response redirectToMembershipOptions(
            String nrffe,
            String error,
            String licenseType,
            String lastname,
            String firstname,
            String birthdate,
            String phone,
            String phone2,
            String email2,
            String communeDuDomicile) {
        if ((nrffe == null || nrffe.isBlank()) && (isBlank(lastname) || isBlank(firstname) || isBlank(birthdate))) {
            throw new WebApplicationException(Response.Status.BAD_REQUEST);
        }

        var uriBuilder = RequestContext.require().uriInfo().getBaseUriBuilder()
                .path("club-register")
                .path("membership-options");
        if (!isBlank(nrffe)) {
            uriBuilder.queryParam("nrffe", nrffe);
        } else {
            uriBuilder.queryParam("lastname", lastname)
                    .queryParam("firstname", firstname)
                    .queryParam("birthdate", birthdate);
        }
        if (error != null && !error.isBlank()) {
            uriBuilder.queryParam("error", error);
        }
        if (licenseType != null && !licenseType.isBlank()) {
            uriBuilder.queryParam("licenseType", licenseType);
        }
        if (!isBlank(phone)) {
            uriBuilder.queryParam("phone", phone);
        }
        if (!isBlank(phone2)) {
            uriBuilder.queryParam("phone2", phone2);
        }
        if (!isBlank(email2)) {
            uriBuilder.queryParam("email2", email2);
        }
        if (!isBlank(communeDuDomicile)) {
            uriBuilder.queryParam("communeDuDomicile", communeDuDomicile);
        }
        return Response.seeOther(uriBuilder.build()).build();
    }

    private Integer calculateLicensePriceCents(String birthDate, char licenseType) {
        Integer birthYear = extractBirthYear(birthDate);
        if (birthYear == null) {
            return null;
        }
        String category = calculateCategory(birthYear);
        Integer licensePrice = AppContext.get().licensePriceService().getLicensePrice(category, licenseType);
        if (licensePrice == null) {
            return null;
        }
        return licensePrice;
    }

    private Integer calculateLicensePriceCents(IPlayer player, char licenseType) {
        Integer birthYear = extractBirthYear(player.getBirthDate());
        if (birthYear == null) {
            return null;
        }

        String category = calculateCategory(birthYear);
        Integer licensePrice = AppContext.get().licensePriceService().getLicensePrice(category, licenseType);
        if (licensePrice == null) {
            return null;
        }
        return licensePrice;
    }

    private String calculateCategory(String birthDate) {
        Integer birthYear = extractBirthYear(birthDate);
        if (birthYear == null) {
            return null;
        }
        return calculateCategory(birthYear);
    }

    private String calculateCategory(Integer birthYear) {
        return ModelUtils.getCategory(LICENSE_REFERENCE_DATE, birthYear, true);
    }

    private Integer extractBirthYear(String birthDate) {
        if (birthDate == null || birthDate.length() < 4) {
            return null;
        }
        String first4 = birthDate.substring(0, 4);
        for (int i = 0; i < first4.length(); i++) {
            if (!Character.isDigit(first4.charAt(i))) {
                return null;
            }
        }
        return Integer.valueOf(first4);
    }

    private boolean isOptionAccessible(MembershipOption option, boolean young) {
        MembershipOptionAccessRule accessRule = option.getAccessRule();
        if (accessRule == null || accessRule == MembershipOptionAccessRule.ALL) {
            return true;
        }
        if (accessRule == MembershipOptionAccessRule.YOUNG_ONLY) {
            return young;
        }
        if (accessRule == MembershipOptionAccessRule.NON_YOUNG_ONLY) {
            return !young;
        }
        return false;
    }

    private boolean isLicenseAccessible(MembershipOptionAccessRule accessRule, boolean young) {
        if (accessRule == null || accessRule == MembershipOptionAccessRule.ALL) {
            return true;
        }
        if (accessRule == MembershipOptionAccessRule.YOUNG_ONLY) {
            return young;
        }
        if (accessRule == MembershipOptionAccessRule.NON_YOUNG_ONLY) {
            return !young;
        }
        return false;
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private void notifyMembershipSubmission(Membership membership, String licenseType, List<MembershipOption> selectedOptions) {
        notifyMembershipAdmins(membership, licenseType, selectedOptions);
        notifyMembershipRegistrant(membership);
    }

    private void notifyMembershipAdmins(Membership membership, String licenseType, List<MembershipOption> selectedOptions) {
        List<String> recipients = getMembershipNotificationEmails();
        if (recipients.isEmpty()) {
            return;
        }

        BroadcastMail mail = new BroadcastMail();
        mail.setEventName("Nouvelle demande adhesion club");
        mail.setName(buildMembershipName(membership));
        mail.setBody(buildMembershipNotificationBody(membership, licenseType, selectedOptions));

        try {
            AppContext.get().sendMail().sendBcc(mail, recipients, "Nouvelle demande adhesion club");
        } catch (Exception e) {
            logger.error(
                    "Failed to send membership notification mail for membership {}: {}",
                    membership.getId(),
                    e.getMessage());
        }
    }

    private void notifyMembershipRegistrant(Membership membership) {
        String recipient = membership.getUser() == null ? "" : membership.getUser().trim();
        if (recipient.isEmpty()) {
            return;
        }

        String firstname = membership.getFirstname() == null ? "" : membership.getFirstname().trim();
        String greeting = firstname.isEmpty() ? "Bonjour" : "Bonjour " + escapeHtml(firstname);
        String baseUrl = AppContext.get().config().getProperties().getProperty("baseurl", "");
        if (baseUrl == null) {
            baseUrl = "";
        }

        StringBuilder body = new StringBuilder();
        body.append("<p>").append(greeting).append(",</p>");
        body.append("<p>Votre demande d'adhésion au club a bien été enregistrée.</p>");
        body.append(
                "<p>Merci d'attendre la confirmation du club avant de procéder au paiement."
                        + " Vous pourrez régler une fois votre inscription validée.</p>");

        BroadcastMail mail = new BroadcastMail();
        mail.setEventName("Demande d'adhésion enregistrée");
        mail.setName(buildMembershipName(membership));
        mail.setBody(body.toString());
        mail.setHeaderBackgroundColor("#0f766e");
        mail.setHeaderTextColor("#ffffff");
        mail.setHeaderIcon("♟️");
        if (!baseUrl.isBlank()) {
            mail.setLoginUrl(baseUrl + "/club-register");
            mail.setButtonText("Voir mon inscription");
        }

        try {
            AppContext.get().sendMail().send(mail, recipient, "Votre demande d'adhésion a bien été enregistrée");
        } catch (Exception e) {
            logger.error(
                    "Failed to send membership registrant mail for membership {}: {}",
                    membership.getId(),
                    e.getMessage());
        }
    }

    private List<String> getMembershipNotificationEmails() {
        String raw = AppContext.get().config().getProperties().getProperty("membership.notif.emails", "");
        if (raw == null || raw.isBlank()) {
            return Collections.emptyList();
        }

        Set<String> recipients = new LinkedHashSet<>();
        for (String value : raw.split(",")) {
            String email = value.trim();
            if (!email.isEmpty()) {
                recipients.add(email);
            }
        }
        return new ArrayList<>(recipients);
    }

    private String buildMembershipNotificationBody(
            Membership membership, String licenseType, List<MembershipOption> selectedOptions) {
        StringBuilder body = new StringBuilder();
        body.append("<p>Une nouvelle demande d'adhesion club a ete enregistree.</p>");
        body.append("<p>");
        body.append("Utilisateur: ").append(escapeHtml(membership.getUser())).append("<br/>");
        body.append("Joueur: ").append(escapeHtml(buildMembershipName(membership))).append("<br/>");
        body.append("Date de naissance: ").append(escapeHtml(membership.getBirthDate())).append("<br/>");
        body.append("Telephone: ").append(escapeHtml(membership.getPhone())).append("<br/>");
        body.append("Telephone 2: ").append(escapeHtml(membership.getPhone2())).append("<br/>");
        body.append("Email 2: ").append(escapeHtml(membership.getEmail2())).append("<br/>");
        body.append("Commune du domicile: ")
                .append(escapeHtml(membership.getCommuneDuDomicile()))
                .append("<br/>");
        body.append("Nr FFE: ").append(escapeHtml(membership.getNrFfe())).append("<br/>");
        body.append("Type licence: ").append(escapeHtml(licenseType)).append("<br/>");
        body.append("Montant total: ").append(formatEuros(membership.getAmountCents())).append(" EUR");
        body.append("</p>");

        body.append("<p>Options choisies:</p>");
        if (selectedOptions == null || selectedOptions.isEmpty()) {
            body.append("<p>Aucune option supplementaire.</p>");
            return body.toString();
        }

        body.append("<ul>");
        for (MembershipOption option : selectedOptions) {
            body.append("<li>")
                    .append(escapeHtml(option.getOptionType() + " - " + option.getOptionValue()))
                    .append(" (")
                    .append(formatEuros(option.getAmountCents()))
                    .append(" EUR)")
                    .append("</li>");
        }
        body.append("</ul>");
        return body.toString();
    }

    private String buildMembershipName(Membership membership) {
        String firstname = membership.getFirstname() == null ? "" : membership.getFirstname().trim();
        String lastname = membership.getLastname() == null ? "" : membership.getLastname().trim();
        String combined = (firstname + " " + lastname).trim();
        return combined.isEmpty() ? "(inconnu)" : combined;
    }

    private String formatEuros(Integer amountCents) {
        int cents = amountCents == null ? 0 : amountCents;
        return String.format(java.util.Locale.ROOT, "%.2f", cents / 100d);
    }

    private String escapeHtml(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }
}
