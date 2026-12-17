package com.zajel.app.domain;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class BotRules {
    private BotRules() { }

    public static String validateName(String name) {
        String value = name == null ? "" : name.trim();
        if (value.isEmpty() || value.length() > 60) {
            return "أدخل اسم عرض للبوت (حتى 60 حرفًا).";
        }
        if ("zagl.bot".equalsIgnoreCase(value)) {
            return "اسم Zagl.bot محجوز للبوت الرئيسي.";
        }
        return null;
    }

    public static String validateUsername(String username) {
        String value = username == null ? "" : username.trim();
        if ("zagl.bot".equalsIgnoreCase(value)) {
            return "اسم Zagl.bot محجوز للبوت الرئيسي.";
        }
        if (!value.matches("(?i)[a-z][a-z0-9_]{0,27}bot")) {
            return "يجب أن ينتهي اسم المستخدم بـ bot ويحتوي على أحرف "
                    + "إنجليزية أو أرقام أو _ فقط.";
        }
        return null;
    }

    public static List<BotCommand> parseCommands(String input) {
        String[] lines = (input == null ? "" : input).split("\\r?\\n");
        List<BotCommand> commands = new ArrayList<>();
        Set<String> names = new HashSet<>();

        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.isEmpty()) {
                continue;
            }

            int separator = line.indexOf('=');
            if (separator < 0) {
                throw new IllegalArgumentException(
                        "السطر " + (i + 1) + " يجب أن يكون بصيغة /command = الرد."
                );
            }

            String command = line.substring(0, separator).trim();
            String response = line.substring(separator + 1).trim();
            if (!command.matches("/[A-Za-z0-9_]{1,32}")) {
                throw new IllegalArgumentException(
                        "الأمر في السطر " + (i + 1)
                                + " يجب أن يبدأ بـ / ويحتوي على أحرف أو أرقام."
                );
            }
            if (response.isEmpty()) {
                throw new IllegalArgumentException(
                        "أضف ردًا للأمر " + command + "."
                );
            }
            if (response.length() > 4000) {
                throw new IllegalArgumentException(
                        "يجب ألا يتجاوز رد الأمر 4000 حرف."
                );
            }
            if (!names.add(command.toLowerCase(Locale.ROOT))) {
                throw new IllegalArgumentException(
                        "الأمر " + command + " مكرر."
                );
            }

            commands.add(new BotCommand(command, response));
        }

        if (commands.isEmpty()) {
            throw new IllegalArgumentException(
                    "أضف أمرًا واحدًا على الأقل بصيغة /start = الرد."
            );
        }
        if (commands.size() > 20) {
            throw new IllegalArgumentException(
                    "الحد الأقصى هو 20 أمرًا لكل بوت."
            );
        }
        return commands;
    }
}
