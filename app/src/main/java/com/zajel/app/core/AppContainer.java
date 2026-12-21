package com.zajel.app.core;

import android.content.Context;

import com.zajel.app.data.*;

/** Single composition root for the Native Android application. */
public final class AppContainer {

    public final AuthRepository auth;
    public final ProfileRepository profiles;
    public final AccountRepository accounts;
    public final TwoFactorRepository twoFactor;
    public final BotRepository bots;
    public final ChatRepository chats;
    public final CallRepository calls;
    public final GroupRepository groups;
    public final RoomRepository rooms;
    public final ExploreRepository explore;
    public final NotificationRepository notifications;
    public final ContactsRepository contacts;
    public final ChannelRepository channels;
    public final CommunityRepository communities;
    public final SecurityRepository security;
    public final ShareRepository share;

    public AppContainer(Context context) {
        Context app = context.getApplicationContext();
        SecureSessionStore sessionStore = new SecureSessionStore(app);
        SupabaseClient api = new SupabaseClient(app);

        // Media files use temporary URLs issued by Cloudflare Worker.
        MediaStorageRepository mediaStorage = new B2MediaStorageRepository(api);

        auth = new SupabaseAuthRepository(api, sessionStore);
        profiles = new SupabaseProfileRepository(app, api, sessionStore);
        accounts = new SupabaseAccountRepository(api, sessionStore);
        twoFactor = new SupabaseTwoFactorRepository(api, sessionStore);
        bots = new SupabaseBotRepository(api, sessionStore);
        chats = new PeerChatRepository(
                new SupabaseChatRepository(app, api, sessionStore, mediaStorage),
                api, sessionStore);
        calls = new SupabaseCallRepository(api, sessionStore);
        groups = new SupabaseGroupRepository(api, sessionStore);
        rooms = new SupabaseRoomRepository(api, sessionStore);
        explore = new SupabaseExploreRepository(api, sessionStore);
        notifications = new SupabaseNotificationRepository(api, sessionStore);
        contacts = new AndroidContactsRepository(app);
        channels = new SupabaseChannelRepository(api, sessionStore);
        communities = new SupabaseCommunityRepository(api, sessionStore);
        security = new SupabaseSecurityRepository(api, sessionStore);
        share = new SupabaseShareRepository(api, sessionStore);
    }
}
