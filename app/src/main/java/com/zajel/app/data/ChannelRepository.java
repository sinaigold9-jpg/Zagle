package com.zajel.app.data;

import com.zajel.app.domain.*;
import java.io.File;
import java.util.List;

public interface ChannelRepository {

    void publicChannels(Callback<List<Channel>> cb);

    void myChannels(Callback<List<Channel>> cb);

    void create(
            String title,
            String description,
            boolean isPrivate,
            Callback<Channel> cb);

    void follow(String channelId, Callback<Void> cb);

    void unfollow(String channelId, Callback<Void> cb);

    void setMuted(String channelId, boolean muted, Callback<Void> cb);

    void posts(String channelId, Callback<List<ChannelPost>> cb);
    void channelIdForPost(
            String postId,
            Callback<String> cb);
    
    void publish(
            String channelId,
            String body,
            Callback<ChannelPost> cb);

    void publishPoll(
            String channelId,
            String question,
            List<String> options,
            boolean allowChange,
            Callback<ChannelPost> cb);

    void setPinned(String postId, boolean pinned, Callback<Void> cb);

    void react(String postId, String emoji, boolean active, Callback<Void> cb);

    void vote(String pollId, String optionId, Callback<Void> cb);

    void publishAttachment(
            String channelId,
            File file,
            String mimeType,
            Callback<ChannelPost> cb);

    void createInvite(String channelId, Callback<String> cb);

    void updateAvatar(
            String channelId,
            File file,
            String mimeType,
            Callback<String> cb);

    void updateTitle(
            String channelId,
            String title,
            Callback<Void> cb);

    void updatePrivacy(
            String channelId,
            boolean isPrivate,
            Callback<Void> cb);

    void listMembers(
            String channelId,
            Callback<List<ChannelMember>> cb);

    void removeMember(
            String channelId,
            String userId,
            Callback<Void> cb);

    void joinByInvite(String token, Callback<Channel> cb);

    void joinByShareLink(
            String channelId,
            Callback<Channel> cb);

    final class ChannelMember {
        public final String userId;
        public final String role;

        public ChannelMember(String userId, String role) {
            this.userId = userId;
            this.role = role;
        }
    }

    interface Callback<T> {
        void success(T value);

        void error(Exception error);
    }
}
