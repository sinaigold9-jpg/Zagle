package com.zajel.app.data;

import android.net.Uri;

import com.zajel.app.domain.Attachment;
import com.zajel.app.domain.Conversation;
import com.zajel.app.domain.Message;
import com.zajel.app.domain.MessageStatus;

import java.io.File;
import java.util.List;

public interface ChatRepository {

    void conversations(Callback<List<Conversation>> cb);

    /** Cached conversations available immediately, including offline. */
    default List<Conversation> cachedConversations() {
        return null;
    }

    void ensureSelfConversation(Callback<Conversation> cb);

    /**
     * Opens or creates a direct conversation with an accepted friend.
     */
    void openDirectConversation(
            String friendUserId,
            Callback<Conversation> cb
    );

    void messages(
            String conversationId,
            Callback<List<Message>> cb
    );

    void sendText(
            String conversationId,
            String body,
            Callback<Message> cb
    );

    void sendAttachment(
            String conversationId,
            Uri source,
            String displayName,
            String mimeType,
            Callback<Message> cb
    );

    /**
     * Returns a local copy of an attachment, downloading it first
     * when it is not already stored on this device.
     * The callback runs on a background thread.
     */
    default void downloadAttachment(
            Attachment attachment,
            Callback<File> cb
    ) {
        cb.error(
                new UnsupportedOperationException(
                        "Attachment download is not implemented yet."
                )
        );
    }

    void updateStatus(
            String messageId,
            MessageStatus status,
            Callback<Boolean> cb
    );

    default void react(
            String messageId,
            String emoji,
            boolean active,
            Callback<Boolean> cb
    ) {
        cb.error(
                new UnsupportedOperationException(
                        "Message reactions are not implemented."));
    }

    /**
     * Records the current user's read position for a conversation.
     * The Supabase implementation will persist this state remotely.
     */
    default void markConversationRead(
            String conversationId,
            Callback<Boolean> cb
    ) {
        cb.error(
                new UnsupportedOperationException(
                        "Marking conversations as read is not implemented yet."
                )
        );
    }

    interface Callback<T> {
        void success(T value);
        void error(Exception error);
    }
}
