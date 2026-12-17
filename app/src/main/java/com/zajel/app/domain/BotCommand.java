package com.zajel.app.domain;

public final class BotCommand {
    public final String command;
    public final String response;

    public BotCommand(String command, String response) {
        this.command = command == null ? "" : command.trim();
        this.response = response == null ? "" : response.trim();
    }
}
