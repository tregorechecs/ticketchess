package com.github.gcolin.platform;

/** Sends templated mail via injected {@link SendMail} (tests) or {@link com.github.gcolin.platform.plugin.HookBus}. */
public final class Mails {

    private Mails() {}

    /** Applies org branding then renders the mail template to HTML. */
    public static String renderHtml(AbstractMail amail) throws Exception {
        Config cfg = AppContext.get().config();
        if (cfg != null) {
            cfg.applyOrg(amail);
        }
        return new MailTemplate().render(amail.getTemplate(), amail);
    }

    public static void send(SendMail fieldOverride, AbstractMail amail, String to, String subject) throws Exception {
        if (fieldOverride != null) {
            fieldOverride.send(amail, to, subject);
            return;
        }
        AppContext app = AppContext.get();
        String html = app.sendMail() != null ? renderHtml(amail) : "";
        app.hookBus().mailSender().send(to, subject, html);
    }
}
