package com.github.gcolin.event;

import com.github.gcolin.auth.AuthTokens;
import com.github.gcolin.platform.AppContext;
import com.github.gcolin.platform.BroadcastMail;
import com.github.gcolin.platform.Mails;
import com.github.gcolin.platform.MarkdownHtml;
import com.github.gcolin.platform.RequestContext;
import com.github.gcolin.player.IPlayer;
import com.github.gcolin.registration.PlayerSubscription;
import com.github.gcolin.registration.PlayerSubscriptionStatus;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Shared preview / filter / send helpers for event and event-collection broadcast mail. */
final class SubscriptionBroadcastMail {

    private static final Logger logger = LoggerFactory.getLogger(SubscriptionBroadcastMail.class);

    private SubscriptionBroadcastMail() {}

    static boolean statusMatches(PlayerSubscription sub, String subscriptionStatus) {
        if (subscriptionStatus == null || subscriptionStatus.isEmpty()) {
            return sub.getStatus() != PlayerSubscriptionStatus.CANCELLED;
        }
        try {
            return sub.getStatus() == PlayerSubscriptionStatus.valueOf(subscriptionStatus);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    static boolean isValidCreationUser(PlayerSubscription sub) {
        return sub.getCreationUser() != null && !sub.getCreationUser().isEmpty();
    }

    static BroadcastMail build(String displayName, String body, String playerName, String emailAddress) {
        BroadcastMail mail = new BroadcastMail();
        mail.setEventName(displayName);
        mail.setName(playerName);
        mail.setBody(MarkdownHtml.toHtml(body));

        if (emailAddress != null && !emailAddress.isBlank()) {
            String jwt = AuthTokens.issue(
                    emailAddress.trim(),
                    displayName,
                    AuthTokens.TYP_MAGIC_LOGIN,
                    AuthTokens.DEFAULT_LOGIN_TTL_MS);
            String loginUrl = RequestContext.require().uriInfo().getBaseUri()
                    + "login?jwt="
                    + URLEncoder.encode(jwt, StandardCharsets.UTF_8);
            mail.setLoginUrl(loginUrl);
        }
        return mail;
    }

    static Response preview(String displayName, String body, boolean bcc, String contextLabel, Object contextId) {
        BroadcastMail mail = new BroadcastMail();
        mail.setEventName(displayName);
        mail.setName(bcc ? "" : "NOM Prénom");
        mail.setBody(MarkdownHtml.toHtml(body));

        try {
            return Response.ok(Mails.renderHtml(mail), MediaType.TEXT_HTML).build();
        } catch (Exception e) {
            logger.error("Failed to render mail preview for {} {}: {}", contextLabel, contextId, e.getMessage());
            return Response.serverError().build();
        }
    }

    static int send(
            String displayName,
            List<PlayerSubscription> subscriptions,
            String body,
            String subject,
            String subscriptionStatus,
            Predicate<PlayerSubscription> extraFilter,
            boolean bcc,
            boolean batched,
            String contextLabel,
            Object contextId) {
        if (bcc) {
            return sendBcc(
                    displayName,
                    subscriptions,
                    body,
                    subject,
                    subscriptionStatus,
                    extraFilter,
                    batched,
                    contextLabel,
                    contextId);
        }
        return sendIndividual(
                displayName,
                subscriptions,
                body,
                subject,
                subscriptionStatus,
                extraFilter,
                contextLabel,
                contextId);
    }

    private static int sendBcc(
            String displayName,
            List<PlayerSubscription> subscriptions,
            String body,
            String subject,
            String subscriptionStatus,
            Predicate<PlayerSubscription> extraFilter,
            boolean batched,
            String contextLabel,
            Object contextId) {
        List<String> bccAddresses = new ArrayList<>();
        for (PlayerSubscription sub : subscriptions) {
            if (matches(sub, subscriptionStatus, extraFilter)) {
                bccAddresses.add(sub.getCreationUser());
            }
        }
        if (bccAddresses.isEmpty()) {
            return 0;
        }
        try {
            BroadcastMail mail = build(displayName, body, "", null);
            if (batched) {
                return AppContext.get().sendMail().sendBccBatched(mail, bccAddresses, subject);
            }
            AppContext.get().sendMail().sendBcc(mail, bccAddresses, subject);
            return bccAddresses.size();
        } catch (Exception e) {
            logger.error("Failed to send BCC broadcast mail for {} {}: {}", contextLabel, contextId, e.getMessage());
            return 0;
        }
    }

    private static int sendIndividual(
            String displayName,
            List<PlayerSubscription> subscriptions,
            String body,
            String subject,
            String subscriptionStatus,
            Predicate<PlayerSubscription> extraFilter,
            String contextLabel,
            Object contextId) {
        int sent = 0;
        for (PlayerSubscription sub : subscriptions) {
            if (matches(sub, subscriptionStatus, extraFilter)) {
                try {
                    IPlayer player = RequestContext.require().find().player(sub.getNrFfe(), null);
                    String fullName = player != null ? player.getFullname() : "";
                    BroadcastMail mail = build(displayName, body, fullName, sub.getCreationUser());
                    AppContext.get().sendMail().send(mail, sub.getCreationUser(), subject);
                    sent++;
                } catch (Exception e) {
                    logger.error("Failed to send broadcast mail for {} {}: {}", contextLabel, contextId, e.getMessage());
                }
            }
        }
        return sent;
    }

    private static boolean matches(
            PlayerSubscription sub, String subscriptionStatus, Predicate<PlayerSubscription> extraFilter) {
        return statusMatches(sub, subscriptionStatus)
                && isValidCreationUser(sub)
                && (extraFilter == null || extraFilter.test(sub));
    }
}
