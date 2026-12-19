package com.zajel.app;

import com.zajel.app.data.BotRepository;
import com.zajel.app.data.BotWebhookClient;
import com.zajel.app.domain.BotInfo;
import com.zajel.app.domain.BotRules;

import java.util.List;
import java.util.Locale;

/**
 * Conversation logic of Zagl.bot, the bot that creates and manages bots,
 * like Telegram's BotFather. All answers are delivered through Host.say.
 */
final class BotFatherFlow {

    interface Host {
        void say(String text);

        /** Runs on the UI thread. */
        void post(Runnable action);
    }

    private enum Step { IDLE, NAME, USERNAME, WEBHOOK, CONFIRM_DELETE }

    private static final String WELCOME =
            "مرحبًا! أنا Zagl.bot، أساعدك في إنشاء بوتات وإدارتها.\n\n"
                    + "/newbot — إنشاء بوت جديد\n"
                    + "/mybots — عرض بوتاتك\n"
                    + "/setwebhook — ربط بوت بسيرفرك\n"
                    + "/deletebot — حذف بوت\n"
                    + "/api — شرح ربط السيرفر\n"
                    + "/cancel — إلغاء العملية الحالية";

    private static final String API_HELP =
            "طريقة الربط:\n\n"
                    + "عند وصول رسالة من عميل لبوتك، يرسل تطبيق زاجل طلب POST "
                    + "بصيغة JSON مباشرة إلى رابط سيرفرك:\n"
                    + "{\"bot\":\"shop_bot\",\"chat_id\":\"...\","
                    + "\"from\":{\"name\":\"...\"},\"text\":\"...\","
                    + "\"command\":\"/start\",\"timestamp\":\"...\"}\n\n"
                    + "ويرد سيرفرك في نفس الطلب بـ JSON:\n"
                    + "{\"messages\":[{\"text\":\"أهلًا بك\"}]}\n"
                    + "أو {\"text\":\"...\"} أو نص عادي.\n\n"
                    + "الرابط يجب أن يبدأ بـ https. يعمل مع أي سيرفر أو خدمة "
                    + "أتمتة (مثل n8n وMake). رسائل العملاء وردودك لا تمر عبر "
                    + "خدمات زاجل.";

    private final BotRepository bots;
    private final Host host;
    private Step step = Step.IDLE;
    private String draftName = "";
    private String draftUsername = "";
    private String pendingDelete = "";
    private boolean working;

    BotFatherFlow(BotRepository bots, Host host) {
        this.bots = bots;
        this.host = host;
    }

    void start() {
        host.say(WELCOME);
    }

    void handle(String raw) {
        String text = raw == null ? "" : raw.trim();
        if (text.isEmpty()) {
            return;
        }
        if (working) {
            host.say("لحظة، جارٍ تنفيذ طلبك السابق...");
            return;
        }

        String[] parts = text.split("\\s+", 3);
        String command = parts[0].toLowerCase(Locale.ROOT);

        if ("/cancel".equals(command)) {
            reset();
            host.say("تم إلغاء العملية.");
            return;
        }
        if ("/skip".equals(command) && step == Step.WEBHOOK) {
            createBot("");
            return;
        }
        if (text.startsWith("/")) {
            reset();
            runCommand(command, parts);
            return;
        }
        runStep(text);
    }

    private void runCommand(String command, String[] parts) {
        switch (command) {
            case "/start":
            case "/help":
                host.say(WELCOME);
                break;
            case "/newbot":
            case "/createbot":
                step = Step.NAME;
                host.say("حسنًا، لننشئ بوتًا جديدًا. ما اسم العرض الذي "
                        + "سيظهر للعملاء؟");
                break;
            case "/mybots":
                listBots();
                break;
            case "/setwebhook":
                if (parts.length < 2) {
                    host.say("الصيغة: /setwebhook @اسم_البوت https://رابط-سيرفرك\n"
                            + "لإزالة الربط أرسل: /setwebhook @اسم_البوت");
                } else {
                    setWebhook(clean(parts[1]), parts.length > 2 ? parts[2] : "");
                }
                break;
            case "/deletebot":
                if (parts.length < 2) {
                    host.say("الصيغة: /deletebot @اسم_البوت");
                } else {
                    pendingDelete = clean(parts[1]);
                    step = Step.CONFIRM_DELETE;
                    host.say("سيُحذف البوت @" + pendingDelete
                            + " نهائيًا. للتأكيد أرسل: نعم، أو /cancel للتراجع.");
                }
                break;
            case "/api":
                host.say(API_HELP);
                break;
            default:
                host.say("هذا الأمر غير متاح. اكتب /help لعرض الأوامر.");
                break;
        }
    }

    private void runStep(String text) {
        switch (step) {
            case NAME: {
                String error = BotRules.validateName(text);
                if (error != null) {
                    host.say(error);
                    return;
                }
                draftName = text;
                step = Step.USERNAME;
                host.say("جيد. الآن اختر اسم مستخدم للبوت، يجب أن ينتهي بـ bot "
                        + "مثل: my_shop_bot");
                break;
            }
            case USERNAME: {
                String username = clean(text);
                String error = BotRules.validateUsername(username);
                if (error != null) {
                    host.say(error);
                    return;
                }
                draftUsername = username;
                step = Step.WEBHOOK;
                host.say("أرسل رابط سيرفرك (يبدأ بـ https) الذي سيستقبل رسائل "
                        + "العملاء ويرد عليها، أو أرسل /skip لتربطه لاحقًا. "
                        + "اكتب /api لشرح الصيغة.");
                break;
            }
            case WEBHOOK:
                if (!BotWebhookClient.isValidUrl(text)) {
                    host.say("الرابط غير صالح. يجب أن يبدأ بـ https، "
                            + "أو أرسل /skip.");
                    return;
                }
                createBot(text);
                break;
            case CONFIRM_DELETE:
                if ("نعم".equals(text) || "yes".equalsIgnoreCase(text)) {
                    deleteBot(pendingDelete);
                } else {
                    reset();
                    host.say("تم إلغاء الحذف.");
                }
                break;
            default:
                host.say("اكتب /help لعرض الأوامر المتاحة.");
                break;
        }
    }

    private void createBot(String webhook) {
        final String name = draftName;
        final String username = draftUsername;
        reset();
        working = true;
        bots.createWebhookBot(name, username, webhook,
                new BotRepository.Callback<String>() {
                    @Override
                    public void success(String id) {
                        host.post(() -> {
                            working = false;
                            host.say("تم إنشاء البوت «" + name + "» "
                                    + "(@" + username + ").\n"
                                    + (webhook.isEmpty()
                                    ? "لم تربطه بسيرفر بعد. استخدم /setwebhook "
                                    + "عندما يكون سيرفرك جاهزًا."
                                    : "أي عميل يبحث عنه ويراسله ستصل رسالته "
                                    + "إلى سيرفرك مباشرة."));
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        fail(error);
                    }
                });
    }

    private void listBots() {
        working = true;
        bots.myBots(new BotRepository.Callback<List<BotInfo>>() {
            @Override
            public void success(List<BotInfo> rows) {
                host.post(() -> {
                    working = false;
                    if (rows == null || rows.isEmpty()) {
                        host.say("ليس لديك بوتات بعد. اكتب /newbot للبدء.");
                        return;
                    }
                    StringBuilder out = new StringBuilder("بوتاتك:\n");
                    for (BotInfo bot : rows) {
                        out.append("\n• ").append(bot.name)
                                .append(" — @").append(bot.username)
                                .append(bot.hasWebhook()
                                        ? " (مربوط بسيرفر)"
                                        : " (غير مربوط)");
                    }
                    host.say(out.toString());
                });
            }

            @Override
            public void error(Exception error) {
                fail(error);
            }
        });
    }

    private void setWebhook(String username, String url) {
        String link = url == null ? "" : url.trim();
        if (!link.isEmpty() && !BotWebhookClient.isValidUrl(link)) {
            host.say("الرابط غير صالح. يجب أن يبدأ بـ https.");
            return;
        }
        working = true;
        bots.setWebhook(username, link, new BotRepository.Callback<Boolean>() {
            @Override
            public void success(Boolean ok) {
                host.post(() -> {
                    working = false;
                    if (!Boolean.TRUE.equals(ok)) {
                        host.say("لم أجد بوتًا بهذا الاسم ضمن بوتاتك.");
                    } else if (link.isEmpty()) {
                        host.say("تمت إزالة ربط السيرفر من @" + username + ".");
                    } else {
                        host.say("تم ربط @" + username + " بسيرفرك.");
                    }
                });
            }

            @Override
            public void error(Exception error) {
                fail(error);
            }
        });
    }

    private void deleteBot(String username) {
        reset();
        working = true;
        bots.deleteBot(username, new BotRepository.Callback<Boolean>() {
            @Override
            public void success(Boolean ok) {
                host.post(() -> {
                    working = false;
                    host.say(Boolean.TRUE.equals(ok)
                            ? "تم حذف @" + username + "."
                            : "لم أجد بوتًا بهذا الاسم ضمن بوتاتك.");
                });
            }

            @Override
            public void error(Exception error) {
                fail(error);
            }
        });
    }

    private void fail(Exception error) {
        host.post(() -> {
            working = false;
            host.say(friendly(error));
        });
    }

    private String friendly(Exception error) {
        String text = error == null || error.getMessage() == null
                ? "" : error.getMessage();
        if (text.contains("already taken")) {
            return "اسم المستخدم هذا محجوز. جرّب اسمًا آخر بإرسال /newbot.";
        }
        if (text.contains("Bot limit")) {
            return "وصلت إلى الحد الأقصى (20 بوتًا).";
        }
        if (text.contains("Invalid bot")) {
            return "الاسم غير صالح. اتبع الشروط وحاول مجددًا.";
        }
        if (text.contains("Not signed in") || text.contains("JWT")
                || text.contains("Authentication")) {
            return "انتهت الجلسة. سجّل الدخول مجددًا.";
        }
        if (text.contains("HTTP 404") || text.contains("PGRST")) {
            return "خدمة البوتات غير جاهزة بعد. حاول لاحقًا.";
        }
        return "تعذر تنفيذ الطلب الآن. حاول بعد قليل.";
    }

    private void reset() {
        step = Step.IDLE;
        draftName = "";
        draftUsername = "";
        pendingDelete = "";
    }

    private String clean(String value) {
        String result = value == null ? "" : value.trim();
        return result.startsWith("@") ? result.substring(1) : result;
    }
}
