package com.zajel.app;

import android.app.AlertDialog;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.PopupMenu;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.ImageView;
import com.zajel.app.ui.AvatarLoader;

import com.zajel.app.core.AppContainer;
import com.zajel.app.core.AppExecutors;
import com.zajel.app.data.ChannelRepository;
import com.zajel.app.domain.Channel;
import com.zajel.app.domain.ChannelPost;

import java.util.ArrayList;
import java.util.List;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

public final class ChannelsActivity extends BaseActivity {

        public static final String EXTRA_OPEN_CREATE =
            "com.zajel.app.extra.OPEN_CHANNEL_CREATE";

    public static final String EXTRA_OPEN_CHANNEL_ID =
            "com.zajel.app.extra.OPEN_CHANNEL_ID";
    public static final String EXTRA_OPEN_POST_ID =
            "com.zajel.app.extra.OPEN_POST_ID";
    
    private AppContainer container;
    private LinearLayout content;
    private String pendingPostId; 
    private TextView publicTab;
    private TextView myTab;
    private TextView status;
    private boolean loading;
    private boolean showingPublic = true;
    private static final int REQUEST_CHANNEL_ATTACHMENT = 7101;
    private Channel attachmentChannel;
    private static final int REQUEST_CHANNEL_AVATAR = 7102;
    private Channel avatarChannel;
    
    private int ink;
    private int muted;
    private int accent;
    private int accentText;
    private int background;
    private int surface;
    private int divider;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        ink = getColor(R.color.zajel_ink);
        muted = getColor(R.color.zajel_muted);
        accent = getColor(R.color.zajel_accent);
        accentText = getColor(R.color.zajel_accent_text);
        background = getColor(R.color.zajel_background);
        surface = getColor(R.color.zajel_surface);
        divider = getColor(R.color.zajel_divider);
        container = ((ZajelApplication) getApplication()).container();
        pendingPostId = getIntent() == null
                ? null
                : getIntent().getStringExtra(EXTRA_OPEN_POST_ID);
                
            buildScreen();

        if (getIntent() != null
                && getIntent().getBooleanExtra(EXTRA_OPEN_CREATE, false)) {
            showCreateChannel();
        } else {
            String channelId = getIntent() == null
                    ? null
                    : getIntent().getStringExtra(EXTRA_OPEN_CHANNEL_ID);

            if (channelId != null && !channelId.trim().isEmpty()) {
                openChannelById(channelId);
            } else {
                showPublicChannels();
            }
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);

        if (intent != null) {
            pendingPostId =
                    intent.getStringExtra(EXTRA_OPEN_POST_ID);

            String channelId =
                    intent.getStringExtra(EXTRA_OPEN_CHANNEL_ID);

            if (channelId != null && !channelId.trim().isEmpty()) {
                openChannelById(channelId);
            }
                    }
    }

    private void openChannelById(String channelId) {
        status = null;
        content.removeAllViews();

        TextView loadingMessage =
                text("جارٍ فتح القناة...", 14, muted, false);
        loadingMessage.setGravity(Gravity.CENTER);
        loadingMessage.setPadding(0, dp(24), 0, dp(24));
        content.addView(loadingMessage);

        container.channels.myChannels(
                new ChannelRepository.Callback<List<Channel>>() {
                    @Override
                    public void success(List<Channel> channels) {
                        Channel found = findChannel(channels, channelId);

                        if (found != null) {
                            runOnUiThread(() -> openChannel(found));
                            return;
                        }

                        container.channels.publicChannels(
                                new ChannelRepository.Callback<List<Channel>>() {
                                    @Override
                                    public void success(List<Channel> publicChannels) {
                                        Channel publicChannel =
                                                findChannel(publicChannels, channelId);

                                        runOnUiThread(() -> {
                                            if (publicChannel != null) {
                                                openChannel(publicChannel);
                                            } else {
                                                showLoadError(
                                                        "تعذر العثور على القناة",
                                                        () -> openChannelById(channelId));
                                            }
                                        });
                                    }

                                    @Override
                                    public void error(Exception error) {
                                        runOnUiThread(() ->
                                                showLoadError(
                                                        "تعذر تحميل القناة",
                                                        () -> openChannelById(channelId)));
                                    }
                                });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() ->
                                showLoadError(
                                        "تعذر تحميل قنواتك",
                                        () -> openChannelById(channelId)));
                    }
                });
    }

    private Channel findChannel(
            List<Channel> channels,
            String channelId) {
        if (channels == null) {
            return null;
        }

        for (Channel item : channels) {
            if (item != null && channelId.equals(item.id)) {
                return item;
            }
        }

        return null;
    }

    @Override
    protected void onActivityResult(
            int requestCode,
            int resultCode,
            Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        
        if (requestCode == REQUEST_CHANNEL_AVATAR) {
            if (resultCode == RESULT_OK
                    && data != null
                    && data.getData() != null
                    && avatarChannel != null) {
                uploadChannelAvatar(data.getData());
            }
            return;
        }
        
        if (requestCode != REQUEST_CHANNEL_ATTACHMENT
                || resultCode != RESULT_OK
                || data == null
                || data.getData() == null
                || attachmentChannel == null) {
            return;
        }

        Uri uri = data.getData();
        String detectedMimeType = getContentResolver().getType(uri);
final String mimeType = detectedMimeType == null
        ? "application/octet-stream"
        : detectedMimeType;

        AppExecutors.network().execute(() -> {
            try {
                File file = new File(
                        getCacheDir(),
                        "channel-" + System.currentTimeMillis()
                                + "-" + fileName(uri)
                );
                try (InputStream input =
                             getContentResolver().openInputStream(uri);
                     FileOutputStream output =
                             new FileOutputStream(file)) {
                    if (input == null) throw new IllegalStateException(
                            "unable_to_read_attachment");
                    byte[] buffer = new byte[64 * 1024];
                    int count;
                    while ((count = input.read(buffer)) != -1) {
                        output.write(buffer, 0, count);
                    }
                    output.flush();
                }

                container.channels.publishAttachment(
                        attachmentChannel.id,
                        file,
                        mimeType,
                        new ChannelRepository.Callback<ChannelPost>() {
                            @Override
                            public void success(ChannelPost post) {
                                runOnUiThread(() -> {
                                    statusMessage("تم نشر المرفق");
                                    openChannel(attachmentChannel);
                                });
                            }

                            @Override
                            public void error(Exception error) {
                                runOnUiThread(() ->
                                        statusMessage("تعذر رفع المرفق"));
                            }
                        });
            } catch (Exception error) {
                runOnUiThread(() ->
                        statusMessage("تعذر قراءة المرفق"));
            }
        });
    }

    private String fileName(Uri uri) {
        String name = "attachment";
        try (Cursor cursor = getContentResolver().query(
                uri, new String[]{OpenableColumns.DISPLAY_NAME},
                null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(
                        OpenableColumns.DISPLAY_NAME);
                if (index >= 0 && cursor.getString(index) != null) {
                    name = cursor.getString(index).replaceAll("[^A-Za-z0-9._-]", "_");
                }
            }
        }
        return name;
    }

    private void uploadChannelAvatar(Uri uri) {
        final Channel targetChannel = avatarChannel;
        final String mimeType = getContentResolver().getType(uri);

        if (mimeType == null || !mimeType.startsWith("image/")) {
            statusMessage("اختر ملف صورة صالحًا");
            return;
        }

        statusMessage("جارٍ رفع صورة القناة...");

        AppExecutors.network().execute(() -> {
            final File file = new File(
                    getCacheDir(),
                    "channel-avatar-" + System.currentTimeMillis()
                            + "-" + fileName(uri)
            );

            try {
                long totalBytes = 0;

                try (InputStream input =
                             getContentResolver().openInputStream(uri);
                     FileOutputStream output =
                             new FileOutputStream(file)) {

                    if (input == null) {
                        throw new IllegalStateException(
                                "unable_to_read_image");
                    }

                    byte[] buffer = new byte[8192];
                    int count;

                    while ((count = input.read(buffer)) != -1) {
                        totalBytes += count;

                        if (totalBytes > 5L * 1024L * 1024L) {
                            throw new IllegalArgumentException(
                                    "image_too_large");
                        }

                        output.write(buffer, 0, count);
                    }

                    output.flush();
                }

                if (totalBytes <= 0) {
                    throw new IllegalArgumentException("empty_image");
                }

                container.channels.updateAvatar(
                        targetChannel.id,
                        file,
                        mimeType,
                        new ChannelRepository.Callback<String>() {
                            @Override
                            public void success(String avatarPath) {
                                file.delete();

                                runOnUiThread(() -> {
                                    Channel updatedChannel = new Channel(
                                            targetChannel.id,
                                            targetChannel.title,
                                            targetChannel.description,
                                            targetChannel.ownerId,
                                            targetChannel.isPrivate,
                                            targetChannel.inviteToken,
                                            avatarPath,
                                            targetChannel.role
                                    );

                                    avatarChannel = null;
                                    status = null;
                                    openChannel(updatedChannel);
                                    statusMessage("تم تحديث صورة القناة");
                                });
                            }

                            @Override
                            public void error(Exception error) {
                                file.delete();

                                runOnUiThread(() -> {
                                    avatarChannel = null;
                                    statusMessage(
                                            "تعذر تحديث صورة القناة");
                                });
                            }
                        });

            } catch (Exception error) {
                file.delete();

                runOnUiThread(() -> {
                    avatarChannel = null;
                    statusMessage(
                            "تعذر قراءة الصورة");
                });
            }
        });
    }
    
    private void buildScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(background);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(12), dp(16), dp(12));
        header.setBackgroundColor(surface);
        android.widget.ImageButton back = createBackButton(accent);
        header.addView(back);
        TextView title = text("القنوات", 15, ink, true);
        title.setGravity(Gravity.CENTER);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        Button create = button("إنشاء");
        header.addView(create);
        create.setOnClickListener(v -> showCreateChannel());
        root.addView(header);

        View line = new View(this);
        line.setBackgroundColor(divider);
        root.addView(line, new LinearLayout.LayoutParams(-1, dp(1)));

        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setPadding(dp(12), dp(8), dp(12), dp(8));
        publicTab = text("القنوات العامة", 15, accent, true);
        publicTab.setGravity(Gravity.CENTER);
        publicTab.setPadding(dp(8), dp(10), dp(8), dp(10));
        myTab = text("قنواتي", 15, muted, true);
        myTab.setGravity(Gravity.CENTER);
        myTab.setPadding(dp(8), dp(10), dp(8), dp(10));
        tabs.addView(publicTab, new LinearLayout.LayoutParams(0, -2, 1f));
        tabs.addView(myTab, new LinearLayout.LayoutParams(0, -2, 1f));
        publicTab.setOnClickListener(v -> showPublicChannels());
        myTab.setOnClickListener(v -> showMyChannels());
        root.addView(tabs);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(18), dp(16), dp(28));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);
    }

    private void showPublicChannels() {
        showingPublic = true;
        loading = false;
        publicTab.setTextColor(accent);
        myTab.setTextColor(muted);
        content.removeAllViews();
        status = text("جارٍ تحميل القنوات العامة...", 14, muted, false);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, dp(24), 0, dp(24));
        content.addView(status);
        loadPublicChannels();
    }

    private void loadPublicChannels() {
        if (loading) return;
        loading = true;
        container.channels.publicChannels(
                new ChannelRepository.Callback<List<Channel>>() {
                    @Override
                    public void success(List<Channel> channels) {
                        runOnUiThread(() -> {
                            loading = false;
                            if (!showingPublic) return;
                            content.removeAllViews();
                            if (channels == null || channels.isEmpty()) {
                                content.addView(messageCard(
                                        "لا توجد قنوات عامة",
                                        "يمكنك إنشاء قناة عامة ليشترك فيها الآخرون."));
                                return;
                            }
                            for (Channel channel : channels) {
                                content.addView(channelCard(channel));
                            }
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            loading = false;
                            showLoadError(
                                    "تعذر تحميل القنوات العامة",
                                    () -> loadPublicChannels());
                        });
                    }
                });
    }

    private void showMyChannels() {
        showingPublic = false;
        loading = false;
        publicTab.setTextColor(muted);
        myTab.setTextColor(accent);
        content.removeAllViews();
        status = text("جارٍ تحميل قنواتك...", 14, muted, false);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, dp(24), 0, dp(24));
        content.addView(status);
        loadMyChannels();
    }

    private void loadMyChannels() {
        if (loading) return;
        loading = true;
        container.channels.myChannels(
                new ChannelRepository.Callback<List<Channel>>() {
                    @Override
                    public void success(List<Channel> channels) {
                        runOnUiThread(() -> {
                            loading = false;
                            if (showingPublic) return;
                            content.removeAllViews();
                            if (channels == null || channels.isEmpty()) {
                                content.addView(messageCard(
                                        "لا توجد قنوات بعد",
                                        "أنشئ قناة جديدة أو اشترك في قناة عامة."));
                                return;
                            }
                            for (Channel channel : channels) {
                                content.addView(channelCard(channel));
                            }
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            loading = false;
                            showLoadError(
                                    "تعذر تحميل قنواتك",
                                    () -> loadMyChannels());
                        });
                    }
                });
    }

    private LinearLayout channelCard(Channel channel) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        card.setBackgroundColor(surface);
        card.setClickable(true);
        card.setFocusable(true);

        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(10);
        card.setLayoutParams(params);

        ImageView avatar = new ImageView(this);
LinearLayout.LayoutParams avatarParams =
        new LinearLayout.LayoutParams(dp(56), dp(56));
avatarParams.bottomMargin = dp(8);
card.addView(avatar, avatarParams);

AvatarLoader.get(this).bind(
        avatar, null, channel.avatarUrl, channel.title);

TextView name = text(channel.title, 18, ink, true);
card.addView(name);
        TextView meta = text(
                channel.isPrivate ? "قناة خاصة" : "قناة عامة",
                13, accent, false);
        card.addView(meta);
        if (channel.description != null
                && !channel.description.trim().isEmpty()) {
            TextView description = text(channel.description, 14, muted, false);
            description.setPadding(0, dp(6), 0, 0);
            card.addView(description);
        }
        card.setOnClickListener(v -> openChannel(channel));
        return card;
    }

    private void showLoadError(String message, Runnable retry) {
        content.removeAllViews();
        content.addView(messageCard(message, "تحقق من الاتصال ثم أعد المحاولة."));
        Button retryButton = button("إعادة المحاولة");
        retryButton.setOnClickListener(v -> retry.run());
        content.addView(retryButton);
    }

    private void showCreateChannel() {
        content.removeAllViews();

        TextView pageTitle = text("إنشاء قناة", 15, ink, true);
        pageTitle.setPadding(dp(4), dp(4), dp(4), dp(16));
        content.addView(pageTitle);

        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(14), dp(14), dp(14), dp(14));
        form.setBackground(roundForChannel(surface, dp(16), true));

        EditText name = new EditText(this);
        name.setHint("اسم القناة");
        name.setTextDirection(View.TEXT_DIRECTION_RTL);
        name.setTextColor(ink);
        name.setHintTextColor(muted);
        name.setBackground(roundForChannel(surface, dp(12), false));
        name.setPadding(dp(14), dp(14), dp(14), dp(14));
        form.addView(name);

        EditText description = new EditText(this);
        description.setHint("الوصف (اختياري)");
        description.setTextDirection(View.TEXT_DIRECTION_RTL);
        description.setTextColor(ink);
        description.setHintTextColor(muted);
        description.setBackground(roundForChannel(surface, dp(12), false));
        description.setPadding(dp(14), dp(14), dp(14), dp(14));
        LinearLayout.LayoutParams descriptionParams =
                new LinearLayout.LayoutParams(-1, dp(110));
        descriptionParams.topMargin = dp(10);
        description.setGravity(Gravity.TOP);
        form.addView(description, descriptionParams);

        final android.widget.CheckBox privateCheck =
                new android.widget.CheckBox(this);
        privateCheck.setText("قناة خاصة");
        privateCheck.setTextColor(ink);
        LinearLayout.LayoutParams privateParams =
                new LinearLayout.LayoutParams(-2, -2);
        privateParams.topMargin = dp(12);
        form.addView(privateCheck, privateParams);

        content.addView(form, new LinearLayout.LayoutParams(-1, -2));

        status = text("", 14, muted, false);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, dp(12), 0, dp(12));
        content.addView(status);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setPadding(0, dp(8), 0, 0);

        Button cancel = button("إلغاء");
        cancel.setOnClickListener(v -> showPublicChannels());
        actions.addView(cancel, new LinearLayout.LayoutParams(0, dp(48), 1f));

        Button create = button("إنشاء القناة");
        create.setOnClickListener(v -> {
            String title = name.getText().toString().trim();
            if (title.length() < 2 || title.length() > 80) {
                status.setText("اسم القناة يجب أن يكون من حرفين إلى 80 حرفًا");
                return;
            }
            status.setText("جارٍ إنشاء القناة...");
            container.channels.create(
                    title,
                    description.getText().toString().trim(),
                    privateCheck.isChecked(),
                    new ChannelRepository.Callback<Channel>() {
                        @Override
                        public void success(Channel channel) {
                            runOnUiThread(() -> {
                                status.setText("تم إنشاء القناة");
                                showMyChannels();
                            });
                        }

                        @Override
                        public void error(Exception error) {
                            runOnUiThread(() ->
                                    status.setText("تعذر إنشاء القناة"));
                        }
                    });
        });
        actions.addView(create, new LinearLayout.LayoutParams(0, dp(48), 1f));
        content.addView(actions, new LinearLayout.LayoutParams(-1, -2));
    }

    private void openChannel(Channel channel) {
        status = null;
        boolean owner = "owner".equals(channel.role)
                || channel.ownerId != null
                && channel.ownerId.equals(
                        container.auth.current() == null
                                ? "" : container.auth.current().userId);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(background);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(8), dp(8), dp(12), dp(8));
        header.setBackgroundColor(surface);

        android.widget.ImageButton back = createBackButton(accent);
        back.setOnClickListener(v -> {
            if (showingPublic) {
                showPublicChannels();
            } else {
                showMyChannels();
            }
        });
        header.addView(back);
        ImageView channelAvatar = new ImageView(this);
        header.addView(
                channelAvatar,
                new LinearLayout.LayoutParams(dp(44), dp(44)));

        AvatarLoader.get(this).bind(
                channelAvatar, null, channel.avatarUrl, channel.title);
        
        
        LinearLayout titleBlock = new LinearLayout(this);
        titleBlock.setOrientation(LinearLayout.VERTICAL);
        titleBlock.setPadding(dp(8), 0, dp(8), 0);
        titleBlock.addView(text(channel.title, 17, ink, true));
        titleBlock.addView(text(channel.isPrivate
                ? "قناة خاصة" : "قناة عامة", 12, muted, false));
        header.addView(titleBlock,
                new LinearLayout.LayoutParams(0, -2, 1f));

        if (!owner) {
            boolean subscribed = "subscriber".equals(channel.role)
                    || "member".equals(channel.role);
            if (!subscribed) {
                Button follow = button("متابعة");
                follow.setOnClickListener(v -> {
                    if (channel.isPrivate) {
                        askForInvite(channel);
                    } else {
                    container.channels.follow(channel.id,
                            new ChannelRepository.Callback<Void>() {
                                @Override
                                public void success(Void value) {
                                    runOnUiThread(() -> {
                                        openChannel(new Channel(
                                                channel.id,
                                                channel.title,
                                                channel.description,
                                                channel.ownerId,
                                                channel.isPrivate,
                                                channel.inviteToken,
                                                channel.avatarUrl,
                                                "subscriber"));
                                    });
                                }

                                @Override
                                public void error(Exception error) {
                                    runOnUiThread(() ->
                                            statusMessage("تعذر تنفيذ المتابعة"));
                                }
                            });
                    }
                                    });
                header.addView(follow);
            }
        }

        ImageButton more = com.zajel.app.ui.ChatIcons.plain(
                this,
                R.drawable.ic_more_vert,
                "خيارات القناة",
                ink);
        more.setVisibility(View.VISIBLE);
        more.setClickable(true);
        more.setFocusable(true);
        more.setOnClickListener(v -> showChannelMenu(more, channel, owner));
        header.addView(more,
                com.zajel.app.ui.ChatIcons.box(this, 44, 0));
        root.addView(header);

        View line = new View(this);
        line.setBackgroundColor(divider);
        root.addView(line, new LinearLayout.LayoutParams(-1, dp(1)));

        ScrollView messagesScroll = new ScrollView(this);
        messagesScroll.setFillViewport(true);
        messagesScroll.setVerticalScrollBarEnabled(false);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(14), dp(12), dp(14), dp(12));
        messagesScroll.addView(content);
        root.addView(messagesScroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        if (owner && channel.isPrivate) {
            Button invite = button("إنشاء دعوة");
            invite.setOnClickListener(v ->
                    container.channels.createInvite(channel.id,
                            new ChannelRepository.Callback<String>() {
                                @Override
                                public void success(String token) {
                                    runOnUiThread(() -> new AlertDialog.Builder(
                                            ChannelsActivity.this)
                                            .setTitle("رمز الدعوة")
                                            .setMessage(token)
                                            .setPositiveButton("تم", null)
                                            .show());
                                }

                                @Override
                                public void error(Exception error) {
                                    runOnUiThread(() ->
                                            statusMessage("تعذر إنشاء الدعوة"));
                                }
                            }));
            root.addView(invite);
        }

        if (owner) {
            LinearLayout composer = new LinearLayout(this);
            composer.setOrientation(LinearLayout.HORIZONTAL);
            composer.setGravity(Gravity.CENTER_VERTICAL);
            composer.setPadding(dp(8), dp(8), dp(8), dp(8));
            composer.setBackgroundColor(surface);

            Button attachment = button("＋");
            attachment.setContentDescription("إرفاق ملف");
            attachment.setOnClickListener(v -> {
                attachmentChannel = channel;
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("*/*");
                startActivityForResult(intent, REQUEST_CHANNEL_ATTACHMENT);
            });
            composer.addView(attachment,
                    new LinearLayout.LayoutParams(dp(48), dp(48)));

            EditText message = new EditText(this);
            message.setHint("اكتب رسالة");
            message.setTextDirection(View.TEXT_DIRECTION_RTL);
            message.setTextColor(ink);
            message.setHintTextColor(muted);
            message.setBackground(roundForChannel(background, dp(24), false));
            message.setPadding(dp(16), dp(8), dp(16), dp(8));
            LinearLayout.LayoutParams messageParams =
                    new LinearLayout.LayoutParams(0, dp(48), 1f);
            messageParams.setMargins(dp(8), 0, dp(8), 0);
            composer.addView(message, messageParams);

            Button send = button("إرسال");
            send.setOnClickListener(v -> {
                String body = message.getText().toString().trim();
                if (body.isEmpty()) {
                    statusMessage("اكتب رسالة أولًا");
                    return;
                }
                send.setEnabled(false);
                container.channels.publish(channel.id, body,
                        new ChannelRepository.Callback<ChannelPost>() {
                            @Override
                            public void success(ChannelPost post) {
                                runOnUiThread(() -> {
                                    send.setEnabled(true);
                                    message.setText("");
                                    openChannel(channel);
                                });
                            }

                            @Override
                            public void error(Exception error) {
                                runOnUiThread(() -> {
                                    send.setEnabled(true);
                                    statusMessage("تعذر إرسال الرسالة");
                                });
                            }
                        });
            });
            composer.addView(send,
                    new LinearLayout.LayoutParams(dp(72), dp(48)));
            root.addView(composer);
        } else {
            TextView readOnly = text("القناة للقراءة فقط", 13, muted, false);
            readOnly.setGravity(Gravity.CENTER);
            readOnly.setPadding(dp(8), dp(12), dp(8), dp(12));
            readOnly.setBackgroundColor(surface);
            root.addView(readOnly);
        }

        setContentView(root);
        TextView loadingPosts = text("جارٍ تحميل الرسائل...", 14, muted, false);
        loadingPosts.setGravity(Gravity.CENTER);
        loadingPosts.setPadding(0, dp(20), 0, dp(20));
        content.addView(loadingPosts);
        loadPosts(channel);
    }

    private void showChannelMenu(
            ImageButton anchor,
            Channel channel,
            boolean owner) {
        PopupMenu menu = new PopupMenu(this, anchor);
        boolean subscribed = "subscriber".equals(channel.role)
                || "member".equals(channel.role);
        boolean mutedNow = getSharedPreferences(
                "zajel_channel_prefs",
                MODE_PRIVATE).getBoolean(
                        "muted_" + channel.id,
                        false);

        if (owner) {
            menu.getMenu().add("إدارة القناة")
                    .setOnMenuItemClickListener(item -> {
                        Intent intent = new Intent(
                                ChannelsActivity.this,
                                ChannelManagementActivity.class);
                        intent.putExtra(
                                "com.zajel.app.extra.OPEN_CHANNEL_ID",
                                channel.id);
                        startActivity(intent);
                        return true;
                    });
        }

        if (owner || subscribed) {
            menu.getMenu().add(mutedNow
                    ? "إلغاء كتم القناة" : "كتم القناة")
                    .setOnMenuItemClickListener(item -> {
                        boolean mute = !mutedNow;
                        container.channels.setMuted(
                                channel.id,
                                mute,
                                new ChannelRepository.Callback<Void>() {
                                    @Override
                                    public void success(Void value) {
                                        runOnUiThread(() -> {
                                            getSharedPreferences(
                                                    "zajel_channel_prefs",
                                                    MODE_PRIVATE)
                                                    .edit()
                                                    .putBoolean(
                                                            "muted_" + channel.id,
                                                            mute)
                                                    .apply();
                                            statusMessage(mute
                                                    ? "تم كتم القناة"
                                                    : "تم إلغاء كتم القناة");
                                        });
                                    }

                                    @Override
                                    public void error(Exception error) {
                                        runOnUiThread(() ->
                                                statusMessage(
                                                        "تعذر تغيير كتم القناة"));
                                    }
                                });
                        return true;
                    });
        }

        if (!owner) {
            menu.getMenu().add("مغادرة القناة")
                    .setOnMenuItemClickListener(item -> {
                        new AlertDialog.Builder(this)
                                .setTitle("مغادرة القناة")
                                .setMessage("هل تريد مغادرة هذه القناة؟")
                                .setNegativeButton("إلغاء", null)
                                .setPositiveButton("مغادرة", (dialog, which) ->
                                        container.channels.unfollow(
                                                channel.id,
                                                new ChannelRepository.Callback<Void>() {
                                                    @Override
                                                    public void success(Void value) {
                                                        runOnUiThread(() -> {
                                                            statusMessage(
                                                                    "تمت مغادرة القناة");
                                                            showMyChannels();
                                                        });
                                                    }

                                                    @Override
                                                    public void error(Exception error) {
                                                        runOnUiThread(() ->
                                                                statusMessage(
                                                                        "تعذر مغادرة القناة"));
                                                    }
                                                }))
                                .show();
                        return true;
                    });
        }

        menu.show();
    }

    private void loadPosts(Channel channel) {
        container.channels.posts(channel.id,
                new ChannelRepository.Callback<List<ChannelPost>>() {
                    @Override
                    public void success(List<ChannelPost> posts) {
                        runOnUiThread(() -> {
                            content.removeAllViews();

                            if (posts == null || posts.isEmpty()) {
                                if (pendingPostId != null) {
                                    statusMessage(
                                            "المنشور غير موجود أو لم يعد متاحاً");
                                    pendingPostId = null;
                                }
                                return;
                            }

                            View targetPostView = null;

                            for (int i = posts.size() - 1; i >= 0; i--) {
                                ChannelPost post = posts.get(i);
                                LinearLayout row = postCard(post, channel);

                                content.addView(row);

                                if (pendingPostId != null
                                        && pendingPostId.equals(post.id)) {
                                    targetPostView = row;
                                }
                            }

                            if (pendingPostId != null) {
                                if (targetPostView != null) {
                                    final View target = targetPostView;
                                    final ScrollView scroll =
                                            (ScrollView) content.getParent();

                                    scroll.post(() ->
                                            scroll.smoothScrollTo(
                                                    0,
                                                    target.getTop()));
                                } else {
                                    statusMessage(
                                            "لم نعثر على المنشور داخل القناة");
                                }

                                pendingPostId = null;
                            }
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> statusMessage(
                                "تعذر تحميل منشورات القناة"));
                    }
                });
        }

    private LinearLayout postCard(ChannelPost post, Channel channel) {
        boolean ownerPost = "owner".equals(channel.role)
                || channel.ownerId != null
                && channel.ownerId.equals(
                        container.auth.current() == null
                                ? "" : container.auth.current().userId);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(ownerPost ? Gravity.END : Gravity.START);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(
                        (int) (getResources().getDisplayMetrics().widthPixels
                                * 0.78f),
                        -2);
        params.bottomMargin = dp(6);
        card.setLayoutParams(params);
        card.setBackground(roundForChannel(
                ownerPost ? accent : surface,
                dp(16),
                false));
        if (post.pinned) {
            card.addView(text("مثبت", 12,
                    ownerPost ? accentText : accent, true));
        }
        if (post.body != null && !post.body.trim().isEmpty()) {
            card.addView(text(post.body, 16,
                    ownerPost ? accentText : ink, false));
        }
        card.addView(text(post.createdAt == null ? "" : post.createdAt,
                12, ownerPost ? accentText : muted, false));

        if (ownerPost) {
            Button pin = button(post.pinned ? "إلغاء التثبيت" : "تثبيت");
            pin.setOnClickListener(v ->
                    container.channels.setPinned(
                            post.id, !post.pinned,
                            followCallback(post.pinned
                                    ? "تم إلغاء التثبيت"
                                    : "تم التثبيت")));
            card.addView(pin);
        }
        row.addView(card);
        return row;
    }

    private void askPoll(Channel channel) {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        EditText question = new EditText(this);
        question.setHint("السؤال");
        EditText first = new EditText(this);
        first.setHint("الخيار الأول");
        EditText second = new EditText(this);
        second.setHint("الخيار الثاني");
        form.addView(question);
        form.addView(first);
        form.addView(second);

        new AlertDialog.Builder(this)
                .setTitle("إنشاء استطلاع")
                .setView(form)
                .setPositiveButton("نشر", (dialog, which) -> {
                    List<String> options = new ArrayList<>();
                    options.add(first.getText().toString());
                    options.add(second.getText().toString());
                    container.channels.publishPoll(
                            channel.id,
                            question.getText().toString(),
                            options,
                            false,
                            new ChannelRepository.Callback<ChannelPost>() {
                                @Override
                                public void success(ChannelPost post) {
                                    runOnUiThread(() -> {
                                        statusMessage("تم نشر الاستطلاع");
                                        openChannel(channel);
                                    });
                                }

                                @Override
                                public void error(Exception error) {
                                    runOnUiThread(() ->
                                            statusMessage("تعذر نشر الاستطلاع"));
                                }
                            });
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private void askPublish(Channel channel) {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        EditText body = new EditText(this);
        body.setHint("اكتب المنشور");
        body.setTextDirection(View.TEXT_DIRECTION_RTL);
        form.addView(body);
        new AlertDialog.Builder(this)
                .setTitle("نشر منشور")
                .setView(form)
                .setPositiveButton("نشر", (dialog, which) -> {
                    String text = body.getText().toString().trim();
                    if (text.isEmpty()) {
                        statusMessage("المنشور فارغ");
                        return;
                    }
                    container.channels.publish(channel.id, text,
                            new ChannelRepository.Callback<ChannelPost>() {
                                @Override
                                public void success(ChannelPost post) {
                                    runOnUiThread(() -> {
                                        statusMessage("تم نشر المنشور");
                                        openChannel(channel);
                                    });
                                }

                                @Override
                                public void error(Exception error) {
                                    runOnUiThread(() ->
                                            statusMessage("تعذر نشر المنشور"));
                                }
                            });
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private void askForInvite(Channel channel) {
        EditText token = new EditText(this);
        token.setHint("رمز الدعوة");
        new AlertDialog.Builder(this)
                .setTitle("الانضمام إلى قناة خاصة")
                .setView(token)
                .setPositiveButton("انضمام", (dialog, which) ->
                        container.channels.joinByInvite(
                                token.getText().toString().trim(),
                                new ChannelRepository.Callback<Channel>() {
                                    @Override
                                    public void success(Channel value) {
                                        runOnUiThread(() -> {
                                            statusMessage("تم الانضمام");
                                            openChannel(value);
                                        });
                                    }

                                    @Override
                                    public void error(Exception error) {
                                        runOnUiThread(() ->
                                                statusMessage("رمز الدعوة غير صالح"));
                                    }
                                }))
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private ChannelRepository.Callback<Void> followCallback(String message) {
        return new ChannelRepository.Callback<Void>() {
            @Override
            public void success(Void value) {
                runOnUiThread(() -> statusMessage(message));
            }

            @Override
            public void error(Exception error) {
                runOnUiThread(() ->
                        statusMessage("تعذر تنفيذ العملية"));
            }
        };
    }

    private void statusMessage(String message) {
        if (status == null) {
            status = text(message, 14, muted, false);
            content.addView(status);
        } else {
            status.setText(message);
        }
    }

    private TextView text(String value, float size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value == null ? "" : value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setTextDirection(View.TEXT_DIRECTION_RTL);
        view.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        if (bold) view.setTypeface(view.getTypeface(), android.graphics.Typeface.BOLD);
        return view;
    }
    
    private LinearLayout messageCard(String title, String body) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(18), dp(16), dp(18));
        card.setBackgroundColor(surface);
        card.addView(text(title, 17, ink, true));
        TextView description = text(body, 14, muted, false);
        description.setPadding(0, dp(6), 0, 0);
        card.addView(description);
        return card;
    }
    
    private Button button(String label) {
        Button view = new Button(this);
        view.setText(label);
        view.setAllCaps(false);
        view.setTextColor(accentText);
        view.setBackgroundTintList(
                android.content.res.ColorStateList.valueOf(accent));
        return view;
    }

    private android.graphics.drawable.GradientDrawable roundForChannel(
            int color,
            int radius,
            boolean stroke) {
        android.graphics.drawable.GradientDrawable drawable =
                new android.graphics.drawable.GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        if (stroke) {
                        drawable.setStroke(dp(1), divider);
        }
        return drawable;
    }

    private int dp(float value) {
        return (int) (value * getResources()
                .getDisplayMetrics().density + 0.5f);
    }
}
