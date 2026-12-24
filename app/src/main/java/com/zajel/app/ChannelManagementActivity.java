package com.zajel.app;

import android.app.AlertDialog;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.zajel.app.core.AppContainer;
import com.zajel.app.core.AppExecutors;
import com.zajel.app.core.ShareLinks;
import com.zajel.app.data.ChannelRepository;
import com.zajel.app.data.ChatDirectory;
import com.zajel.app.domain.Channel;
import com.zajel.app.ui.AvatarLoader;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.List;

public final class ChannelManagementActivity extends BaseActivity {

    public static final String EXTRA_OPEN_CHANNEL_ID =
            "com.zajel.app.extra.OPEN_CHANNEL_ID";

    private static final int REQUEST_AVATAR = 8101;

    private AppContainer container;
    private String channelId;
    private Channel channel;

    private LinearLayout root;
    private LinearLayout content;
    private TextView status;
    private ImageView avatar;
    private TextView channelTitle;
    private Button privacyButton;

    private int ink;
    private int muted;
    private int accent;
    private int background;
    private int surface;
    private int divider;

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        ink = getColor(R.color.zajel_ink);
        muted = getColor(R.color.zajel_muted);
        accent = getColor(R.color.zajel_accent);
        background = getColor(R.color.zajel_background);
        surface = getColor(R.color.zajel_surface);
        divider = getColor(R.color.zajel_divider);

        container = ((ZajelApplication) getApplication()).container();

        channelId = getIntent() == null
                ? null
                : getIntent().getStringExtra(EXTRA_OPEN_CHANNEL_ID);

        if (channelId == null || channelId.trim().isEmpty()) {
            Toast.makeText(this, "معرّف القناة غير صالح", Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        buildScreen();
        loadChannel();
    }

    private void buildScreen() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(background);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(8), dp(8), dp(16), dp(8));
        header.setBackgroundColor(surface);

        header.addView(createBackButton(accent));

        TextView heading = text("إدارة القناة", 19, ink, true);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(heading, new LinearLayout.LayoutParams(0, dp(44), 1f));

        root.addView(header);
        root.addView(separator());

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);

        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(18), dp(16), dp(28));

        status = text("جارٍ تحميل بيانات القناة...", 14, muted, false);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, dp(20), 0, dp(20));
        content.addView(status);

        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        setContentView(root);
    }

    private void loadChannel() {
        container.channels.myChannels(
                new ChannelRepository.Callback<List<Channel>>() {
                    @Override
                    public void success(List<Channel> channels) {
                        runOnUiThread(() -> {
                            Channel found = null;

                            if (channels != null) {
                                for (Channel item : channels) {
                                    if (item != null
                                            && channelId.equals(item.id)) {
                                        found = item;
                                        break;
                                    }
                                }
                            }

                            if (found == null) {
                                status.setText(
                                        "تعذر العثور على القناة ضمن قنواتك.");
                                return;
                            }

                            String currentUserId = container.auth.current() == null
                                    ? null
                                    : container.auth.current().userId;

                            boolean isOwner = currentUserId != null
                                    && currentUserId.equals(found.ownerId);

                            if (!isOwner) {
                                status.setText(
                                        "إدارة القناة متاحة لمالك القناة فقط.");
                                return;
                            }

                            channel = found;
                            renderManagement();
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> status.setText(
                                "تعذر تحميل القناة. تحقق من اتصال الإنترنت ثم أعد المحاولة."));
                    }
                });
    }

    private void renderManagement() {
        content.removeAllViews();

        LinearLayout identity = new LinearLayout(this);
        identity.setOrientation(LinearLayout.VERTICAL);
        identity.setGravity(Gravity.CENTER_HORIZONTAL);
        identity.setPadding(dp(12), dp(12), dp(12), dp(18));
        identity.setBackgroundColor(surface);

        avatar = new ImageView(this);
        avatar.setScaleType(ImageView.ScaleType.CENTER_CROP);
        identity.addView(avatar, new LinearLayout.LayoutParams(dp(88), dp(88)));

        AvatarLoader.get(this).bind(
                avatar, null, channel.avatarUrl, channel.title);

        Button changeAvatar = button("تغيير صورة القناة");
        changeAvatar.setOnClickListener(v -> chooseAvatar());
        identity.addView(changeAvatar, new LinearLayout.LayoutParams(-1, dp(46)));

        channelTitle = text(channel.title, 20, ink, true);
        channelTitle.setGravity(Gravity.CENTER);
        channelTitle.setPadding(0, dp(12), 0, dp(4));
        identity.addView(channelTitle);

        TextView description = text(
                "إعدادات القناة والمشتركين",
                13, muted, false);
        description.setGravity(Gravity.CENTER);
        identity.addView(description);

        content.addView(identity);
        content.addView(sectionTitle("إعدادات القناة"));

        addAction("تغيير اسم القناة", "تعديل الاسم الظاهر للمشتركين",
                this::editTitle);

        privacyButton = button("");
        updatePrivacyButton();
        privacyButton.setOnClickListener(v -> togglePrivacy());
        content.addView(privacyButton, new LinearLayout.LayoutParams(-1, dp(48)));

        addAction("مشاركة القناة", "إرسال رابط الانضمام إلى الآخرين",
                this::shareChannel);

        content.addView(sectionTitle("المشتركون"));
        addAction("إدارة المشتركين", "عرض الأعضاء وإزالة أي مشترك",
                this::loadMembers);

        status = text("", 13, muted, false);
        status.setPadding(0, dp(12), 0, dp(4));
        content.addView(status);
    }

    private void updatePrivacyButton() {
        if (privacyButton != null && channel != null) {
            privacyButton.setText(channel.isPrivate
                    ? "الخصوصية: خاصة — اضغط لجعلها عامة"
                    : "الخصوصية: عامة — اضغط لجعلها خاصة");
        }
    }

    private void editTitle() {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(channel.title);
        input.setSelection(input.getText().length());
        input.setHint("اسم القناة");

        new AlertDialog.Builder(this)
                .setTitle("تغيير اسم القناة")
                .setView(input)
                .setNegativeButton("إلغاء", null)
                .setPositiveButton("حفظ", (dialog, which) -> {
                    String title = input.getText().toString().trim();

                    if (title.length() < 2 || title.length() > 80) {
                        toast("يجب أن يتراوح اسم القناة بين حرفين و80 حرفًا");
                        return;
                    }

                    container.channels.updateTitle(
                            channel.id,
                            title,
                            new ChannelRepository.Callback<Void>() {
                                @Override
                                public void success(Void value) {
                                    runOnUiThread(() -> {
                                        channel = new Channel(
                                                channel.id, title,
                                                channel.description,
                                                channel.ownerId,
                                                channel.isPrivate,
                                                channel.inviteToken,
                                                channel.avatarUrl,
                                                channel.role);
                                        channelTitle.setText(title);
                                        toast("تم تغيير اسم القناة");
                                    });
                                }

                                @Override
                                public void error(Exception error) {
                                    runOnUiThread(() ->
                                            toast("تعذر تغيير اسم القناة"));
                                }
                            });
                })
                .show();
    }

    private void togglePrivacy() {
        boolean newPrivacy = !channel.isPrivate;

        new AlertDialog.Builder(this)
                .setTitle("تغيير خصوصية القناة")
                .setMessage(newPrivacy
                        ? "ستصبح القناة خاصة، ولن تظهر لغير أعضائها."
                        : "ستصبح القناة عامة ويمكن اكتشافها.")
                .setNegativeButton("إلغاء", null)
                .setPositiveButton("تأكيد", (dialog, which) ->
                        container.channels.updatePrivacy(
                                channel.id,
                                newPrivacy,
                                new ChannelRepository.Callback<Void>() {
                                    @Override
                                    public void success(Void value) {
                                        runOnUiThread(() -> {
                                            channel = new Channel(
                                                    channel.id,
                                                    channel.title,
                                                    channel.description,
                                                    channel.ownerId,
                                                    newPrivacy,
                                                    channel.inviteToken,
                                                    channel.avatarUrl,
                                                    channel.role);
                                            updatePrivacyButton();
                                            toast("تم تحديث خصوصية القناة");
                                        });
                                    }

                                    @Override
                                    public void error(Exception error) {
                                        runOnUiThread(() ->
                                                toast("تعذر تغيير الخصوصية"));
                                    }
                                }))
                .show();
    }

    private void shareChannel() {
        String link = ShareLinks.build(
        ShareLinks.Kind.CHANNEL,
        channel.id);

if (link == null) {
    toast("تعذر إنشاء رابط مشاركة صالح للقناة");
    return;
}

        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, channel.title);
        send.putExtra(
                Intent.EXTRA_TEXT,
                "انضم إلى قناة " + channel.title + " على زاجل:\n" + link);

        startActivity(Intent.createChooser(send, "مشاركة القناة"));
    }

    private void loadMembers() {
        status.setText("جارٍ تحميل المشتركين...");

        container.channels.listMembers(
                channel.id,
                new ChannelRepository.Callback<List<ChannelRepository.ChannelMember>>() {
                    @Override
                    public void success(
                            List<ChannelRepository.ChannelMember> members) {
                        runOnUiThread(() -> showMembers(members));
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() ->
                                status.setText("تعذر تحميل المشتركين"));
                    }
                });
    }
    
    private void showMembers(
            List<ChannelRepository.ChannelMember> members) {
        if (members == null || members.isEmpty()) {
            status.setText("لا يوجد مشتركون لعرضهم.");
            return;
        }

        String[] names = new String[members.size()];
        String[] labels = new String[members.size()];
        int[] remaining = {members.size()};

        for (int i = 0; i < members.size(); i++) {
            ChannelRepository.ChannelMember member = members.get(i);
            names[i] = fallbackMemberName(member.userId);

            labels[i] = names[i] + " — "
                    + ("owner".equals(member.role)
                    || member.userId.equals(channel.ownerId)
                    ? "المالك"
                    : "مشترك");
        }

        status.setText("جارٍ تحميل أسماء المشتركين...");

        ChatDirectory directory = new ChatDirectory(this);

        for (int i = 0; i < members.size(); i++) {
            final int index = i;
            ChannelRepository.ChannelMember member = members.get(i);

            directory.publicProfile(
                    member.userId,
                    new ChatDirectory.Callback<ChatDirectory.PublicProfile>() {
                        @Override
                        public void success(
                                ChatDirectory.PublicProfile profile) {
                            if (profile != null) {
                                String name = profile.name == null
                                        ? "" : profile.name.trim();
                                String username = profile.username == null
                                        ? "" : profile.username.trim();

                                if (!name.isEmpty()) {
                                    names[index] = name;
                                }

                                if (!username.isEmpty()) {
                                    names[index] += " (@" + username + ")";
                                }
                            }

                            finishMemberProfileLoad(
                                    index, members, names, labels, remaining);
                        }

                        @Override
                        public void error(Exception error) {
                            finishMemberProfileLoad(
                                    index, members, names, labels, remaining);
                        }
                    });
        }

        status.setText("عدد المشتركين: " + members.size());
    }

    private String fallbackMemberName(String userId) {
        if (userId == null || userId.trim().isEmpty()) {
            return "مستخدم زاجل";
        }

        String id = userId.trim();
        return "مستخدم " + id.substring(0, Math.min(8, id.length()));
    }

    private void finishMemberProfileLoad(
            int index,
            List<ChannelRepository.ChannelMember> members,
            String[] names,
            String[] labels,
            int[] remaining) {
        ChannelRepository.ChannelMember member = members.get(index);

        labels[index] = names[index] + " — "
                + ("owner".equals(member.role)
                || member.userId.equals(channel.ownerId)
                ? "المالك"
                : "مشترك");

        remaining[0]--;

        if (remaining[0] == 0 && !isFinishing() && !isDestroyed()) {
            runOnUiThread(() ->
                    showMembersDialog(members, names, labels));
        }
    }

    private void showMembersDialog(
            List<ChannelRepository.ChannelMember> members,
            String[] names,
            String[] labels) {
        new AlertDialog.Builder(this)
                .setTitle("مشتركو القناة")
                .setItems(labels, (dialog, which) ->
                        showMemberActions(members.get(which), names[which]))
                .setNegativeButton("إغلاق", null)
                .show();
    }

    private void showMemberActions(
            ChannelRepository.ChannelMember member,
            String memberName) {
        boolean owner = "owner".equals(member.role)
                || member.userId.equals(channel.ownerId);

        String[] actions = owner
                ? new String[] {"عرض الملف الشخصي"}
                : new String[] {"عرض الملف الشخصي", "إزالة المشترك"};

        new AlertDialog.Builder(this)
                .setTitle(memberName)
                .setItems(actions, (dialog, which) -> {
                    if (which == 0) {
                        startActivity(UserProfileActivity.intent(
                                this, member.userId, memberName));
                        return;
                    }

                    if (owner) {
                        return;
                    }

                    confirmRemoveMember(member);
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private void confirmRemoveMember(
            ChannelRepository.ChannelMember member) {
        new AlertDialog.Builder(this)
                .setTitle("إزالة المشترك")
                .setMessage("هل تريد إزالة هذا المشترك من القناة؟")
                .setNegativeButton("إلغاء", null)
                .setPositiveButton("إزالة", (dialog, which) ->
                        container.channels.removeMember(
                                channel.id,
                                member.userId,
                                new ChannelRepository.Callback<Void>() {
                                    @Override
                                    public void success(Void value) {
                                        runOnUiThread(() -> {
                                            toast("تمت إزالة المشترك");
                                            loadMembers();
                                        });
                                    }

                                    @Override
                                    public void error(Exception error) {
                                        runOnUiThread(() ->
                                                toast("تعذرت إزالة المشترك"));
                                    }
                                }))
                .show();
    }

    private void chooseAvatar() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        startActivityForResult(intent, REQUEST_AVATAR);
    }

    @Override
    protected void onActivityResult(
            int requestCode,
            int resultCode,
            Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode != REQUEST_AVATAR
                || resultCode != RESULT_OK
                || data == null
                || data.getData() == null
                || channel == null) {
            return;
        }

        uploadAvatar(data.getData());
    }

    private void uploadAvatar(Uri uri) {
        String mimeType = getContentResolver().getType(uri);
        if (mimeType == null || !mimeType.startsWith("image/")) {
            toast("اختر ملف صورة صالحًا");
            return;
        }

        toast("جارٍ رفع صورة القناة...");

        AppExecutors.network().execute(() -> {
            File file = new File(
                    getCacheDir(),
                    "channel-avatar-" + System.currentTimeMillis() + ".img");

            try {
                long total = 0;

                try (InputStream input = getContentResolver().openInputStream(uri);
                     FileOutputStream output = new FileOutputStream(file)) {

                    if (input == null) {
                        throw new IllegalStateException("unable_to_read_image");
                    }

                    byte[] buffer = new byte[8192];
                    int count;

                    while ((count = input.read(buffer)) != -1) {
                        total += count;
                        if (total > 5L * 1024L * 1024L) {
                            throw new IllegalArgumentException("image_too_large");
                        }
                        output.write(buffer, 0, count);
                    }
                }

                if (total == 0) {
                    throw new IllegalArgumentException("empty_image");
                }

                container.channels.updateAvatar(
                        channel.id,
                        file,
                        mimeType,
                        new ChannelRepository.Callback<String>() {
                            @Override
                            public void success(String avatarPath) {
                                file.delete();
                                runOnUiThread(() -> {
                                    channel = new Channel(
                                            channel.id,
                                            channel.title,
                                            channel.description,
                                            channel.ownerId,
                                            channel.isPrivate,
                                            channel.inviteToken,
                                            avatarPath,
                                            channel.role);
                                    AvatarLoader.get(ChannelManagementActivity.this)
                                            .bind(avatar, null, avatarPath, channel.title);
                                    toast("تم تحديث صورة القناة");
                                });
                            }
                          
                            @Override
                            public void error(Exception error) {
                                file.delete();
                                runOnUiThread(() ->
                                        toast("تعذر تحديث صورة القناة"));
                            }
                        });
            } catch (Exception error) {
                file.delete();
                runOnUiThread(() -> toast("تعذرت قراءة الصورة"));
            }
        });
    }
  
    private void addAction(
            String title,
            String subtitle,
            Runnable action) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setPadding(dp(14), dp(12), dp(14), dp(12));
        item.setBackgroundColor(surface);
        item.setClickable(true);
        item.setFocusable(true);

        item.addView(text(title, 16, ink, true));
        TextView detail = text(subtitle, 13, muted, false);
        detail.setPadding(0, dp(4), 0, 0);
        item.addView(detail);

        item.setOnClickListener(v -> action.run());

        LinearLayout.LayoutParams params =
                          new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(8);
        content.addView(item, params);
    }

    private TextView sectionTitle(String value) {
        TextView title = text(value, 16, ink, true);
        title.setPadding(0, dp(18), 0, dp(10));
        return title;
    }

    private Button button(String value) {
        Button button = new Button(this);
        button.setText(value);
        return button;
    }
  
    private TextView text(
            String value,
            float size,
            int color,
            boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) {
            view.setTypeface(
                    android.graphics.Typeface.DEFAULT,
                    android.graphics.Typeface.BOLD);
        }
        return view;
    }

    private View separator() {
        View line = new View(this);
        line.setBackgroundColor(divider);
        line.setLayoutParams(
                new LinearLayout.LayoutParams(-1, dp(1)));
        return line;
    }
  
    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }
}
