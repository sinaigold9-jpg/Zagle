package com.zajel.app.data;

import com.zajel.app.domain.BotCommand;
import java.util.List;

public interface BotRepository {
    void create(
            String name,
            String username,
            String description,
            List<BotCommand> commands,
            Callback<String> callback
    );

    void commands(String botId, Callback<List<BotCommand>> callback);

    interface Callback<T> {
        void success(T value);
        void error(Exception error);
    }
}
