package com.zajel.app;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.zajel.app.core.AppContainer;
import com.zajel.app.core.ShareLinks;
import com.zajel.app.data.AccountRepository;
import com.zajel.app.data.ChatRepository;
import com.zajel.app.data.ProfileRepository;
import com.zajel.app.domain.Conversation;
import com.zajel.app.domain.ExploreItem;
import com.zajel.app.domain.Profile;
import com.zajel.app.domain.ProfileIdentity;
import com.zajel.app.domain.UserSession;
import com.zajel.app.ui.CallPicker;
import com.zajel.app.ui.ChatIcons;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * الملف الشخصي: الصورة والاسم واسم المستخدم (عرض فقط)
 * والبريد ورقم الهاتف. تعديل الاسم واسم المستخدم والبريد والهاتف
 * يتم من صفحة "الحساب" (AccountActivity).
 */
public final class ProfileActivity extends BaseActivity {

    public static final String EXTRA_PROFILE_USER_ID =
            "com.zajel.app.extra.PROFILE_USER_ID";
    public static final String EXTRA_PROFILE_NAME =
            "com.zajel.app.extra.PROFILE_NAME";
    public static final String EXTRA_PROFILE_USERNAME =
            "com.zajel.app.extra.PROFILE_USERNAME";
    public static final String EXTRA_PROFILE_AVATAR =
            "com.zajel.app.extra.PROFILE_AVATAR";

    private static final int REQUEST_PICK_AVATAR = 7411;
    private static final int AVATAR_DECODE_SIDE = 512;

    private AppContainer container;

    private ImageView avatarImage;
    private TextView avatarInitial;
    private TextView avatarAction;
    private TextView profileName;
    private TextView username;
    private TextView birthDateView;
    private TextView bioView;
    private LinearLayout profileActions;
    private TextView profileStatus;
    private LinearLayout contactBox;
    private FrameLayout avatarFrame;

    private Profile currentProfile;
    private boolean profileLoaded;
    private boolean avatarShown;
    private boolean busy;
    private boolean resumedBefore;

    private String emailText = "";
    private String phoneText = "";
    private boolean contactsKnown;
    private String targetUserId = "";
    private boolean ownProfile = true;

    private final ExecutorService decoder =
            Executors.newSingleThreadExecutor();

    private int ink;
    private int muted;
    private int accent;
    private int background;
    private int surface;
    private int input;
    private int divider;

    private int dp(float value) {
        return (int) (value * getResources()
                .getDisplayMetrics().density + 0.5f);
    }

    public static Intent forUser(
            android.content.Context context,
            ExploreItem user
    ) {
        Intent intent = new Intent(context, ProfileActivity.class);
        if (user != null) {
            String profileId = user.ownerId == null
                    ? user.id
                    : user.ownerId.trim();
            if (profileId.isEmpty()) {
                profileId = user.id;
            }
            intent.putExtra(EXTRA_PROFILE_USER_ID, profileId);
            intent.putExtra(EXTRA_PROFILE_NAME, user.title);
            intent.putExtra(EXTRA_PROFILE_USERNAME, user.description);
            intent.putExtra(EXTRA_PROFILE_AVATAR, user.avatarUrl);
        }
        return intent;
    }

    public static boolean isOwnProfileId(
            String currentUserId,
            String profileUserId
    ) {
        return ProfileIdentity.isOwnProfile(
                currentUserId,
                profileUserId);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        ink = getColor(R.color.zajel_ink);
        muted = getColor(R.color.zajel_muted);
        accent = getColor(R.color.zajel_accent);
        background = getColor(R.color.zajel_background);
        surface = getColor(R.color.zajel_surface);
        input = getColor(R.color.zajel_input);
        divider = getColor(R.color.zajel_divider);

        container = ((ZajelApplication) getApplication()).container();
        UserSession session = container.auth.current();

        if (session == null) {
            openLogin();
            return;
        }

        targetUserId = getIntent() == null
                ? ""
                : getIntent().getStringExtra(EXTRA_PROFILE_USER_ID);
        targetUserId = targetUserId == null ? "" : targetUserId.trim();
        ownProfile = isOwnProfileId(session.userId, targetUserId);

        buildScreen();

        if (ownProfile) {
            targetUserId = session.userId;
            seedContactsFromSession(session);
            showSavedProfile();
            loadProfile();
            loadContacts();
            configureOwnProfileActions();
        } else {
            contactBox.setVisibility(View.GONE);
            configureOtherProfileActions();
            showTargetProfileFromIntent();
            showSavedProfileFor(targetUserId);
            loadProfile();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();

        // عند العودة من صفحة الحساب نحدّث الاسم والبريد والهاتف.
        if (resumedBefore && profileLoaded && ownProfile) {
            loadProfile();
            loadContacts();
        }

        resumedBefore = true;
    }

    @Override
    protected void onDestroy() {
        decoder.shutdownNow();
        super.onDestroy();
    }

    // ───────────── الواجهة ─────────────

    private void buildScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(background);

        root.addView(buildHeader());

        View line = new View(this);
        line.setBackgroundColor(divider);
        root.addView(line, new LinearLayout.LayoutParams(-1, dp(1)));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER_HORIZONTAL);
        content.setPadding(dp(20), dp(28), dp(20), dp(28));

        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        // الصورة
        avatarFrame = new FrameLayout(this);
        avatarFrame.setBackground(round(input, dp(60)));
        avatarFrame.setClickable(true);
        avatarFrame.setFocusable(true);
        avatarFrame.setContentDescription("صورة الملف الشخصي");
        avatarFrame.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setOval(0, 0, view.getWidth(), view.getHeight());
            }
        });
        avatarFrame.setClipToOutline(true);

        avatarInitial = text("ز", 44, accent, true);
        avatarInitial.setGravity(Gravity.CENTER);
        avatarFrame.addView(avatarInitial,
                new FrameLayout.LayoutParams(-1, -1));

        avatarImage = new ImageView(this);
        avatarImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
        avatarImage.setVisibility(View.GONE);
        avatarFrame.addView(avatarImage,
                new FrameLayout.LayoutParams(-1, -1));

        LinearLayout.LayoutParams avatarParams =
                new LinearLayout.LayoutParams(dp(120), dp(120));
        avatarParams.gravity = Gravity.CENTER_HORIZONTAL;
        content.addView(avatarFrame, avatarParams);

        avatarAction = text("تغيير الصورة", 14, accent, true);
        avatarAction.setGravity(Gravity.CENTER);
        avatarAction.setPadding(dp(12), dp(10), dp(12), dp(10));
        avatarAction.setClickable(true);
        avatarAction.setFocusable(true);
        content.addView(avatarAction);

        avatarFrame.setOnClickListener(v -> showAvatarMenu());
        avatarAction.setOnClickListener(v -> showAvatarMenu());

        // الاسم واسم المستخدم (عرض فقط)
        profileName = text("مستخدم زاجل", 24, ink, true);
        profileName.setGravity(Gravity.CENTER);
        profileName.setPadding(0, dp(8), 0, dp(2));
        content.addView(profileName);

        username = text("", 15, muted, false);
        username.setGravity(Gravity.CENTER);
        username.setPadding(0, dp(2), 0, dp(12));
        username.setVisibility(View.GONE);
        content.addView(username);

        birthDateView = text("", 13, muted, false);
        birthDateView.setGravity(Gravity.CENTER);
        birthDateView.setPadding(0, dp(2), 0, dp(8));
        birthDateView.setVisibility(View.GONE);
        content.addView(birthDateView);

        bioView = text("أضف نبذة عنك", 15, muted, false);
        bioView.setGravity(Gravity.CENTER);
        bioView.setMaxWidth(dp(300));
        bioView.setPadding(dp(12), dp(4), dp(12), dp(14));
        bioView.setClickable(true);
        bioView.setFocusable(true);
        bioView.setOnClickListener(v -> editBio());
        content.addView(bioView);

        profileActions = new LinearLayout(this);
        profileActions.setOrientation(LinearLayout.HORIZONTAL);
        profileActions.setGravity(Gravity.CENTER);
        profileActions.setPadding(0, dp(4), 0, dp(8));
        content.addView(profileActions);

        // الفاصل
        View separator = new View(this);
        separator.setBackgroundColor(divider);
        LinearLayout.LayoutParams separatorParams =
                new LinearLayout.LayoutParams(-1, dp(1));
        separatorParams.topMargin = dp(20);
        content.addView(separator, separatorParams);

        // البريد الإلكتروني ورقم الهاتف (تُبنى ديناميكيًا)
        contactBox = new LinearLayout(this);
        contactBox.setOrientation(LinearLayout.VERTICAL);
        contactBox.setPadding(0, dp(8), 0, 0);
        content.addView(contactBox,
                new LinearLayout.LayoutParams(-1, -2));

        // حالة التقدم والأخطاء فقط (تظهر عند الحاجة)
        profileStatus = text("", 13, muted, false);
        profileStatus.setGravity(Gravity.CENTER);
        profileStatus.setPadding(0, dp(20), 0, dp(4));
        profileStatus.setVisibility(View.GONE);
        content.addView(profileStatus);

        setContentView(root);
    }

    private View buildHeader() {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        // LTR keeps settings on the top left and back on the top right.
        header.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        header.setPadding(dp(12), dp(8), dp(12), dp(8));
        header.setBackgroundColor(surface);

        if (ownProfile) {
            FrameLayout settingsSlot = new FrameLayout(this);
            TextView settings = text("⚙", 24, ink, false);
            settings.setGravity(Gravity.CENTER);
            settings.setBackground(round(input, dp(22)));
            settings.setContentDescription("الإعدادات");
            settings.setClickable(true);
            settings.setFocusable(true);
            settings.setOnClickListener(v ->
                    startActivity(new Intent(
                            this, ProfileSettingsActivity.class)));
            settingsSlot.addView(settings, new FrameLayout.LayoutParams(
                    dp(44), dp(44), Gravity.LEFT | Gravity.CENTER_VERTICAL));
            header.addView(settingsSlot,
                    new LinearLayout.LayoutParams(0, dp(48), 1f));
        } else {
            header.addView(new View(this),
                    new LinearLayout.LayoutParams(0, dp(48), 1f));
        }

        TextView title = text("الملف الشخصي", 10, ink, true);
        title.setGravity(Gravity.CENTER);
        header.addView(title, new LinearLayout.LayoutParams(-2, -2));

        FrameLayout backSlot = new FrameLayout(this);
        ImageButton back = createBackButton(accent);
        backSlot.addView(back, new FrameLayout.LayoutParams(
                dp(44), dp(44), Gravity.RIGHT | Gravity.CENTER_VERTICAL));
        header.addView(backSlot,
                new LinearLayout.LayoutParams(0, dp(48), 1f));

        return header;
    }
    
    // ───────────── البريد ورقم الهاتف ─────────────

    /**
     * عرض فوري من الجلسة المحفوظة قبل وصول الرد من الخادم.
     * الجلسة تحفظ قيمة واحدة فقط، فنميّزها بوجود @.
     */
    private void seedContactsFromSession(UserSession session) {
        String value = session.email == null
                ? "" : session.email.trim();

        if (value.contains("@")) {
            emailText = value;
        } else if (!value.isEmpty()) {
            phoneText = value;
        }

        renderContacts();
    }

    private void loadContacts() {
        container.accounts.load(
                new AccountRepository.Callback<
                        AccountRepository.AccountInfo>() {
                    @Override
                    public void success(
                            AccountRepository.AccountInfo info) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            emailText = info.email;
                            phoneText = info.phone;
                            contactsKnown = true;
                            renderContacts();
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        // بدون إنترنت: نُبقي المعروض من الجلسة.
                    }
                });
    }

    /**
     * بريد فقط: "البريد الإلكتروني". هاتف فقط: "رقم الهاتف".
     * الاثنان: صفّان منفصلان تحت بعضهما.
     */
    private void renderContacts() {
        contactBox.removeAllViews();

        boolean hasEmail = !emailText.isEmpty();
        boolean hasPhone = !phoneText.isEmpty();
        boolean hasAdditional = ownProfile
                && currentProfile != null
                && (!currentProfile.additionalEmails.isEmpty()
                || !currentProfile.additionalPhones.isEmpty());

        if (!hasEmail && !hasPhone && !hasAdditional) {
            if (contactsKnown) {
                contactBox.addView(contactRow("البريد الإلكتروني",
                        "غير متاح", false));
            }
            return;
        }

        if (hasEmail) {
            contactBox.addView(contactRow(
                    "البريد الإلكتروني", emailText, false));
        }

        if (hasPhone) {
            contactBox.addView(contactRow(
                    "رقم الهاتف", phoneText, hasEmail));
        }

        if (ownProfile && currentProfile != null) {
            for (String email : currentProfile.additionalEmails) {
                contactBox.addView(contactRow(
                        "بريد إلكتروني إضافي", email, true));
            }
            for (String phone : currentProfile.additionalPhones) {
                contactBox.addView(contactRow(
                        "رقم هاتف إضافي", phone, true));
            }
        }
    }

    private View contactRow(
            String label, String value, boolean spaceAbove) {

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, spaceAbove ? dp(16) : dp(8), 0, 0);

        TextView labelView = text(label, 13, muted, false);
        labelView.setGravity(Gravity.START);
        labelView.setPadding(0, 0, 0, dp(5));
        row.addView(labelView, new LinearLayout.LayoutParams(-1, -2));

        TextView valueView = text(value, 15, ink, false);
        valueView.setGravity(Gravity.START);
        valueView.setTextDirection(View.TEXT_DIRECTION_LTR);
        valueView.setTextIsSelectable(true);
        row.addView(valueView, new LinearLayout.LayoutParams(-1, -2));

        return row;
    }
    
    // ───────────── بيانات الملف الشخصي ─────────────

    /** يعرض النسخة المحفوظة فورًا، حتى بدون إنترنت. */
    private void showSavedProfile() {
        Profile saved = container.profiles.cached();

        if (saved != null) {
            applyProfile(saved);
        }

        showAvatarFromDisk();
    }

    private void showSavedProfileFor(String userId) {
        Profile saved = container.profiles.cached(userId);
        if (saved != null && userId.equals(saved.id)) {
            applyProfile(saved);
        }

        File file = container.profiles.cachedAvatarFile(userId);
        if (file != null) {
            decoder.execute(() -> {
                Bitmap bitmap = decode(file);
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        setAvatarBitmap(bitmap);
                    }
                });
            });
        }
    }

    private void showTargetProfileFromIntent() {
        Intent intent = getIntent();
        if (intent == null) {
            return;
        }

        String name = intent.getStringExtra(EXTRA_PROFILE_NAME);
        String username = intent.getStringExtra(EXTRA_PROFILE_USERNAME);
        String avatar = intent.getStringExtra(EXTRA_PROFILE_AVATAR);

        if ((name == null || name.trim().isEmpty())
                && (username == null || username.trim().isEmpty())) {
            return;
        }

        Profile preview = new Profile(
                targetUserId,
                username,
                name,
                avatar);
        applyProfile(preview);
    }

    private void loadProfile() {
        if (!ownProfile) {
            container.profiles.getById(
                    targetUserId,
                    new ProfileRepository.Callback<Profile>() {
                        @Override
                        public void success(Profile profile) {
                            runOnUiThread(() -> {
                                if (isFinishing() || isDestroyed()) {
                                    return;
                                }
                                if (profile == null) {
                                    showLoadFailure();
                                    return;
                                }
                                applyProfile(profile);
                                setStatus("");
                                syncAvatarForProfile(profile);
                            });
                        }

                        @Override
                        public void error(Exception error) {
                            runOnUiThread(() -> {
                                if (!isFinishing() && !isDestroyed()
                                        && !profileLoaded) {
                                    showLoadFailure();
                                }
                            });
                        }
                    });
            return;
        }

        container.profiles.get(
                new ProfileRepository.Callback<Profile>() {
                    @Override
                    public void success(Profile profile) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            if (profile == null) {
                                showLoadFailure();
                                return;
                            }

                            applyProfile(profile);
                            setStatus("");
                            syncAvatar();
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            // إن كانت هناك نسخة معروضة نتركها دون رسالة.
                            if (!profileLoaded) {
                                showLoadFailure();
                            }
                        });
                    }
                });
    }

    private ImageButton actionButton(String description, int iconRes) {
        ImageButton button = ChatIcons.filled(
                this,
                iconRes,
                description,
                accent,
                input);
        button.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        LinearLayout.LayoutParams params =
                ChatIcons.box(this, 52, 8);
        params.gravity = Gravity.CENTER;
        button.setLayoutParams(params);
        return button;
    }

    private void editBio() {
        if (!ownProfile) {
            return;
        }
        String existing = currentProfile == null
                ? "" : currentProfile.bio;
        EditText inputView = new EditText(this);
        inputView.setText(existing);
        inputView.setHint("نبذة قصيرة عنك");
        inputView.setMaxLines(4);
        inputView.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        inputView.setPadding(dp(18), dp(12), dp(18), dp(12));

        new AlertDialog.Builder(this)
                .setTitle("نبذة الملف الشخصي")
                .setView(inputView)
                .setNegativeButton("إلغاء", null)
                .setPositiveButton("حفظ", (dialog, which) -> {
                    String bio = inputView.getText().toString().trim();
                    if (bio.length() > 160) {
                        bio = bio.substring(0, 160);
                    }

                    setBusy(true);
                    setStatus("جارٍ حفظ النبذة...");
                    container.profiles.updateBio(
                            bio,
                            new ProfileRepository.Callback<Profile>() {
                                @Override
                                public void success(Profile profile) {
                                    runOnUiThread(() -> {
                                        setBusy(false);
                                        setStatus("");
                                        applyProfile(profile);
                                        Toast.makeText(
                                                ProfileActivity.this,
                                                "تم حفظ النبذة",
                                                Toast.LENGTH_SHORT).show();
                                    });
                                }

                                @Override
                                public void error(Exception error) {
                                    runOnUiThread(() -> {
                                        setBusy(false);
                                        setStatus("تعذر حفظ النبذة.");
                                    });
                                }
                            });
                })
                .show();
    }

    /** يشارك رابط الملف الشخصي (يفتح التطبيق مباشرة) مع الاسم. */
    private void shareProfile() {
        String usernameText = currentProfile == null
                ? "" : currentProfile.username;
        String link = ShareLinks.buildUser(usernameText);

        if (link == null) {
            Toast.makeText(
                    this,
                    "حدّد اسم مستخدم من صفحة الحساب أولًا "
                            + "لإنشاء رابط ملفك الشخصي.",
                    Toast.LENGTH_LONG).show();
            return;
        }

        String name = currentProfile == null
                ? "ملفي الشخصي" : nonEmpty(
                        currentProfile.displayName,
                        "ملفي الشخصي");

        String text = name
                + "\n@" + usernameText.replaceFirst("^@+", "")
                + "\n\nتواصل معي على زاجل:\n"
                + link;

        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("text/plain");
        intent.putExtra(Intent.EXTRA_SUBJECT, name);
        intent.putExtra(Intent.EXTRA_TEXT, text);
        startActivity(Intent.createChooser(intent, "مشاركة الملف الشخصي"));
    }

    /** يعرض محادثاتك المباشرة داخل زاجل ويبدأ المكالمة عبر الخلفية. */
    private void chooseCall(boolean video) {
        if (ownProfile) {
            CallPicker.show(this, container, video);
        } else {
            startTargetCall(video);
        }
    }

    private void configureOwnProfileActions() {
        profileActions.removeAllViews();
        ImageButton share = actionButton("مشاركة", R.drawable.ic_share);
        share.setOnClickListener(v -> shareProfile());
        profileActions.addView(share);
    }

    private void configureOtherProfileActions() {
        profileActions.removeAllViews();

        avatarAction.setVisibility(View.GONE);
        avatarFrame.setClickable(false);
        avatarFrame.setFocusable(false);
        avatarFrame.setOnClickListener(null);
        bioView.setClickable(false);
        bioView.setFocusable(false);
        bioView.setText(currentProfile == null
                ? "لا توجد نبذة متاحة"
                : currentProfile.bio);
        bioView.setOnClickListener(null);

        ImageButton message = actionButton("مراسلة", R.drawable.ic_send);
        message.setOnClickListener(v -> openTargetConversation());
        profileActions.addView(message);

        ImageButton voice = actionButton("مكالمة صوتية", R.drawable.ic_call);
        voice.setOnClickListener(v -> startTargetCall(false));
        profileActions.addView(voice);

        ImageButton video = actionButton("مكالمة فيديو", R.drawable.ic_videocam);
        video.setOnClickListener(v -> startTargetCall(true));
        profileActions.addView(video);

        ImageButton share = actionButton("مشاركة", R.drawable.ic_share);
        share.setOnClickListener(v -> shareProfile());
        profileActions.addView(share);
    }

    private void openTargetConversation() {
        if (targetUserId.isEmpty() || ownProfile) {
            Toast.makeText(this, "تعذر تحديد المستخدم.", Toast.LENGTH_SHORT).show();
            return;
        }

        container.chats.openDirectConversation(
                targetUserId,
                new ChatRepository.Callback<Conversation>() {
                    @Override
                    public void success(Conversation conversation) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }
                            if (conversation == null
                                    || conversation.id == null
                                    || conversation.id.trim().isEmpty()) {
                                Toast.makeText(
                                        ProfileActivity.this,
                                        "تعذر فتح المحادثة.",
                                        Toast.LENGTH_SHORT).show();
                                return;
                            }

                            Intent intent = new Intent(
                                    ProfileActivity.this,
                                    ChatActivity.class);
                            intent.putExtra(
                                    ChatActivity.EXTRA_CONVERSATION_ID,
                                    conversation.id);
                            intent.putExtra(
                                    ChatActivity.EXTRA_CONVERSATION_TITLE,
                                    nonEmpty(currentProfile == null
                                                    ? "" : currentProfile.displayName,
                                            "محادثة"));
                            startActivity(intent);
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() ->
                                Toast.makeText(
                                        ProfileActivity.this,
                                        "تعذر فتح المحادثة.",
                                        Toast.LENGTH_SHORT).show());
                    }
                });
    }

    private void startTargetCall(boolean video) {
        if (targetUserId.isEmpty() || ownProfile) {
            Toast.makeText(this, "تعذر تحديد المستخدم.", Toast.LENGTH_SHORT).show();
            return;
        }

        container.chats.openDirectConversation(
                targetUserId,
                new ChatRepository.Callback<Conversation>() {
                    @Override
                    public void success(Conversation conversation) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }
                            if (conversation == null
                                    || conversation.id == null
                                    || conversation.id.trim().isEmpty()) {
                                Toast.makeText(
                                        ProfileActivity.this,
                                        "تعذر بدء المحادثة للمكالمة.",
                                        Toast.LENGTH_SHORT).show();
                                return;
                            }

                            startActivity(CallActivity.outgoing(
                                    ProfileActivity.this,
                                    conversation.id,
                                    nonEmpty(currentProfile == null
                                                    ? "" : currentProfile.displayName,
                                            "مكالمة"),
                                    video));
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() ->
                                Toast.makeText(
                                        ProfileActivity.this,
                                        "تعذر بدء المكالمة.",
                                        Toast.LENGTH_SHORT).show());
                    }
                });
    }

    private void applyProfile(Profile profile) {
        currentProfile = profile;
        profileLoaded = true;

        profileName.setText(
                nonEmpty(profile.displayName, "مستخدم زاجل"));

        renderUsername();
        if (bioView != null) {
            String bio = profile.bio == null ? "" : profile.bio.trim();
            bioView.setText(bio.isEmpty()
                    ? (ownProfile ? "أضف نبذة عنك" : "لا توجد نبذة")
                    : bio);
        }
        if (birthDateView != null) {
            if (profile.birthDate == null || profile.birthDate.isEmpty()) {
                birthDateView.setVisibility(View.GONE);
            } else {
                birthDateView.setText("تاريخ الميلاد: "
                        + displayBirthDate(profile.birthDate));
                birthDateView.setVisibility(View.VISIBLE);
            }
        }
        if (ownProfile && contactsKnown) {
            renderContacts();
        }
        updateInitial();
    }

    private void renderUsername() {
        String value = currentProfile == null
                ? null : currentProfile.username;

        if (value == null || value.trim().isEmpty()) {
            username.setVisibility(View.GONE);
        } else {
            username.setText(
                    "@" + value.trim().replaceFirst("^@", ""));
            username.setVisibility(View.VISIBLE);
        }
    }

    private void showLoadFailure() {
        setStatus("تعذر تحميل بيانات الملف الشخصي. "
                + "اضغط هنا لإعادة المحاولة.");
        profileStatus.setOnClickListener(v -> {
            setStatus("");
            loadProfile();
        });
    }

    // ───────────── الصورة ─────────────

    private void showAvatarFromDisk() {
        File file = container.profiles.cachedAvatarFile();

        if (file == null) {
            setAvatarBitmap(null);
            return;
        }

        Bitmap bitmap = decode(file);
        setAvatarBitmap(bitmap);
    }

    /** ينزّل الصورة الحالية من Backblaze إن لم تكن محفوظة على الجهاز. */
    private void syncAvatar() {
        container.profiles.loadAvatar(
                new ProfileRepository.Callback<File>() {
                    @Override
                    public void success(File file) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            if (file == null) {
                                setAvatarBitmap(null);
                            } else {
                                showAvatarFromDisk();
                            }
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        // بدون إنترنت أو فشل التنزيل: نُبقي المعروض كما هو.
                    }
                });
    }

    private void syncAvatarForProfile(Profile profile) {
        if (profile == null) {
            return;
        }
        container.profiles.loadAvatar(
                targetUserId,
                profile.avatarUrl,
                new ProfileRepository.Callback<File>() {
                    @Override
                    public void success(File file) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }
                            if (file == null) {
                                setAvatarBitmap(null);
                            } else {
                                decoder.execute(() -> {
                                    Bitmap bitmap = decode(file);
                                    runOnUiThread(() -> {
                                        if (!isFinishing()
                                                && !isDestroyed()) {
                                            setAvatarBitmap(bitmap);
                                        }
                                    });
                                });
                            }
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        // A cached or fallback avatar is already retained.
                    }
                });
    }

    private void setAvatarBitmap(Bitmap bitmap) {
        avatarShown = bitmap != null;

        if (bitmap != null) {
            avatarImage.setImageBitmap(bitmap);
            avatarImage.setVisibility(View.VISIBLE);
            avatarInitial.setVisibility(View.GONE);
        } else {
            avatarImage.setImageDrawable(null);
            avatarImage.setVisibility(View.GONE);
            avatarInitial.setVisibility(View.VISIBLE);
            updateInitial();
        }
    }

    private void updateInitial() {
        String name = currentProfile == null
                ? "" : nonEmpty(currentProfile.displayName, "");

        avatarInitial.setText(
                name.isEmpty() ? "ز" : name.substring(0, 1));
    }

    private Bitmap decode(File file) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);

            int sample = 1;

            while (Math.max(bounds.outWidth, bounds.outHeight)
                    / sample > AVATAR_DECODE_SIDE) {
                sample *= 2;
            }

            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;

            return BitmapFactory.decodeFile(
                    file.getAbsolutePath(), options);

        } catch (Exception | OutOfMemoryError error) {
            return null;
        }
    }

    private void showAvatarMenu() {
        if (busy || !ownProfile) {
            return;
        }

        String[] items = avatarShown
                ? new String[] { "اختيار صورة جديدة", "إزالة الصورة" }
                : new String[] { "اختيار صورة" };

        new AlertDialog.Builder(this)
                .setTitle("صورة الملف الشخصي")
                .setItems(items, (dialog, which) -> {
                    if (which == 0) {
                        pickAvatar();
                    } else {
                        confirmRemoveAvatar();
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private void pickAvatar() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");

        try {
            startActivityForResult(intent, REQUEST_PICK_AVATAR);
        } catch (Exception error) {
            setStatus("تعذر فتح نافذة اختيار الصور على جهازك.");
        }
    }

    @Override
    protected void onActivityResult(
            int requestCode, int resultCode, Intent data) {

        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode != REQUEST_PICK_AVATAR
                || resultCode != RESULT_OK
                || data == null
                || data.getData() == null) {
            return;
        }

        uploadAvatar(data.getData());
    }

    private void uploadAvatar(Uri uri) {
        setBusy(true);
        setStatus("جارٍ رفع الصورة...");

        container.profiles.updateAvatar(
                uri,
                new ProfileRepository.Callback<Profile>() {
                    @Override
                    public void success(Profile profile) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            setBusy(false);
                            setStatus("");

                            if (profile != null) {
                                applyProfile(profile);
                            }

                            Toast.makeText(
                                    ProfileActivity.this,
                                    "تم تحديث الصورة",
                                    Toast.LENGTH_SHORT).show();

                            if (container.profiles
                                    .cachedAvatarFile() == null) {
                                syncAvatar();
                            } else {
                                showAvatarFromDisk();
                            }
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            setBusy(false);
                            setStatus("تعذر تحديث الصورة: "
                                    + errorMessage(error));
                        });
                    }
                });
    }

    private void confirmRemoveAvatar() {
        new AlertDialog.Builder(this)
                .setTitle("إزالة الصورة")
                .setMessage("هل تريد إزالة صورة الملف الشخصي؟")
                .setNegativeButton("إلغاء", null)
                .setPositiveButton("إزالة", (dialog, which) ->
                        removeAvatar())
                .show();
    }

    private void removeAvatar() {
        setBusy(true);
        setStatus("جارٍ إزالة الصورة...");

        container.profiles.removeAvatar(
                new ProfileRepository.Callback<Profile>() {
                    @Override
                    public void success(Profile profile) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            setBusy(false);
                            setStatus("");

                            if (profile != null) {
                                applyProfile(profile);
                            }

                            setAvatarBitmap(null);

                            Toast.makeText(
                                    ProfileActivity.this,
                                    "تمت إزالة الصورة",
                                    Toast.LENGTH_SHORT).show();
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }

                            setBusy(false);
                            setStatus("تعذرت إزالة الصورة: "
                                    + errorMessage(error));
                        });
                    }
                });
    }

    // ───────────── أدوات مساعدة ─────────────

    private void setBusy(boolean value) {
        busy = value;

        avatarFrame.setEnabled(!value);
        avatarAction.setEnabled(!value);
        avatarAction.setAlpha(value ? 0.5f : 1f);
    }

    private void setStatus(String message) {
        profileStatus.setOnClickListener(null);
        profileStatus.setClickable(false);
        profileStatus.setText(message);
        profileStatus.setVisibility(
                message == null || message.isEmpty()
                        ? View.GONE : View.VISIBLE);
    }

    private String errorMessage(Exception error) {
        return "تعذر إتمام العملية. تحقق من اتصالك وحاول مرة أخرى.";
    }

    private String displayBirthDate(String value) {
        String[] parts = value.split("-");
        if (parts.length == 3) {
            return parts[2] + "/" + parts[1] + "/" + parts[0];
        }
        return value;
    }

    private void openLogin() {
        Intent intent = new Intent(this, AuthActivity.class);
        intent.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private String nonEmpty(String value, String fallback) {
        return value == null || value.trim().isEmpty()
                ? fallback : value.trim();
    }

    private TextView text(
            String value, float size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);

        if (bold) {
            view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        }

        return view;
    }

    private GradientDrawable round(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        return drawable;
    }
}
