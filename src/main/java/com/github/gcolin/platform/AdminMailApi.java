package com.github.gcolin.platform;

import com.github.gcolin.auth.AuthTokens;
import com.github.gcolin.auth.RequireRole;
import com.github.gcolin.auth.RoleCode;
import com.github.gcolin.platform.AbstractMail;
import com.github.gcolin.registration.CancelMail;
import com.github.gcolin.auth.LoginMail;
import com.github.gcolin.payment.PaymentMail;
import com.github.gcolin.registration.RegistrationMail;
import com.github.gcolin.platform.SendMail;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.FormParam;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Path("admin/mail")
@RequireRole(value = RoleCode.ADMIN, platformOnly = true)
public class AdminMailApi {

    private static final Logger logger = LoggerFactory.getLogger(AdminMailApi.class);
    private static final long LOGIN_LINK_TTL_MS = 1000L * 60 * 30;
    private static final String PREVIEW_TOKEN_PLACEHOLDER = "preview-token";

    /**
     * Show a simple form to send a templated email.
     */
    @GET
    public MustacheHtml showForm() {
        Map<String, Object> model = new HashMap<>();
        // List of available templates
        model.put("templates", new String[] {
            "registrationConfirmation", "paymentConfirmation", "cancelConfirmation", "loginLink",
        });
        return new MustacheHtml(model, "platform/adminMail.mustache");
    }

    /**
     * Send an email using the chosen template.
     */
    @POST
    @Path("preview")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    @Produces(MediaType.TEXT_HTML)
    public Response previewMailForm(
            @FormParam("to") String to,
            @FormParam("template") String template,
            @FormParam("name") String name,
            @FormParam("eventName") String eventName,
            @FormParam("evenDate") String evenDate,
            @FormParam("amount") String amountStr,
            @FormParam("reference") String reference,
            @FormParam("baseUrl") String baseUrl,
            @FormParam("redirectUri") String redirectUri) {
        try {
            AbstractMail mail = createMail(
                    to, template, name, eventName, evenDate, amountStr, reference, redirectUri, true);
            if (mail == null) {
                return Response.status(Response.Status.BAD_REQUEST)
                        .entity("Unknown template")
                        .type(MediaType.TEXT_PLAIN)
                        .build();
            }

            return Response.ok(Mails.renderHtml(mail), MediaType.TEXT_HTML).build();
        } catch (Exception e) {
            logger.error("Error generating mail preview: {}", e.getMessage());
            return Response.status(Response.Status.INTERNAL_SERVER_ERROR)
                    .entity("Error generating preview")
                    .type(MediaType.TEXT_PLAIN)
                    .build();
        }
    }

    @POST
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Response sendMailForm(
            @FormParam("to") String to,
            @FormParam("subject") String subject,
            @FormParam("template") String template,
            @FormParam("name") String name,
            @FormParam("eventName") String eventName,
            @FormParam("evenDate") String evenDate,
            @FormParam("amount") String amountStr,
            @FormParam("reference") String reference,
            @FormParam("baseUrl") String baseUrl,
            @FormParam("redirectUri") String redirectUri) {
        if (to == null || to.isEmpty()) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity("Recipient email is required")
                    .build();
        }
        try {
            AbstractMail mail = createMail(
                    to, template, name, eventName, evenDate, amountStr, reference, redirectUri, false);
            if (mail == null) {
                return Response.status(Response.Status.BAD_REQUEST)
                        .entity("Unknown template")
                        .build();
            }
            AppContext.get().sendMail().send(mail, to, subject);
        } catch (Exception e) {
            logger.error("Error sending email: {}", e.getMessage());
            return Response.status(Response.Status.INTERNAL_SERVER_ERROR)
                    .entity("Error sending email")
                    .build();
        }
        return Response.ok("Email sent").build();
    }

    private AbstractMail createMail(
            String to,
            String template,
            String name,
            String eventName,
            String evenDate,
            String amountStr,
            String reference,
            String redirectUri,
            boolean preview) {
        String safeName = safeText(name);
        String safeEventName = safeText(eventName);
        String safeEvenDate = safeText(evenDate);
        String safeReference = safeText(reference);
        String selectedBaseUrl = AppContext.get().config().getPublicBaseUrl();

        switch (template) {
            case "registrationConfirmation": {
                String loginUrl = buildLoginUrl(selectedBaseUrl, to, safeName, "/event/my", preview);

                RegistrationMail rm = new RegistrationMail();
                rm.setName(safeName);
                rm.setEventName(safeEventName);
                rm.setEvenDate(safeEvenDate);
                rm.setBaseUrl(selectedBaseUrl);
                rm.setLoginUrl(loginUrl);
                if (amountStr != null && !amountStr.isEmpty()) {
                    rm.setAmount(amountStr);
                }
                return rm;
            }
            case "paymentConfirmation": {
                String loginUrl = buildLoginUrl(selectedBaseUrl, to, safeName, "/event/my", preview);

                PaymentMail pm = new PaymentMail();
                pm.setName(safeName);
                pm.setEventName(safeEventName);
                pm.setEvenDate(safeEvenDate);
                pm.setLoginUrl(loginUrl);
                if (amountStr != null && !amountStr.isEmpty()) {
                    pm.setAmount(amountStr);
                }
                pm.setReference(safeReference);
                return pm;
            }
            case "cancelConfirmation": {
                String loginUrl = buildLoginUrl(selectedBaseUrl, to, safeName, "/event/my", preview);

                CancelMail cm = new CancelMail();
                cm.setName(safeName);
                cm.setEventName(safeEventName);
                cm.setEvenDate(safeEvenDate);
                cm.setLoginUrl(loginUrl);
                if (amountStr != null && !amountStr.isEmpty()) {
                    cm.setAmount(amountStr);
                }
                cm.setReference(safeReference);
                return cm;
            }
            case "loginLink": {
                if (to == null || to.isBlank()) {
                    return null;
                }
                String safeRedirect = Redirects.isSafeRelativeRedirect(redirectUri) ? redirectUri.trim() : null;
                String loginUrl = buildLoginUrl(selectedBaseUrl, to, safeName, safeRedirect, preview);

                LoginMail lm = new LoginMail();
                lm.setName(safeName.isBlank() ? to.trim() : safeName);
                lm.setLoginUrl(loginUrl);
                return lm;
            }
            default:
                return null;
        }
    }

    private static String buildLoginUrl(
            String baseUrl, String to, String safeName, String redirectUri, boolean preview) {
        String token;
        if (preview) {
            token = PREVIEW_TOKEN_PLACEHOLDER;
        } else {
            String trimmedTo = to.trim();
            token = AuthTokens.issue(
                    trimmedTo,
                    safeName.isBlank() ? trimmedTo : safeName,
                    AuthTokens.TYP_MAGIC_LOGIN,
                    LOGIN_LINK_TTL_MS);
        }
        String loginUrl = baseUrl + "/login?jwt=" + URLEncoder.encode(token, StandardCharsets.UTF_8);
        if (redirectUri != null && !redirectUri.isBlank()) {
            loginUrl += "&redirect_uri=" + URLEncoder.encode(redirectUri, StandardCharsets.UTF_8);
        }
        return loginUrl;
    }

    private static String safeText(String value) {
        return value == null ? "" : value;
    }
}
