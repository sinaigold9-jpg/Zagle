package com.zajel.app;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.zajel.app.core.AppContainer;
import com.zajel.app.core.InviteConfig;
import com.zajel.app.data.ContactsRepository;
import com.zajel.app.domain.ContactEntry;

import java.util.List;

public final class ContactsActivity extends Activity {

    private static final int CONTACTS_PERMISSION = 42;

    private AppContainer container;
    private LinearLayout list;
    private TextView status;

    private int ink;
    private int muted;
    private int accent;
    private int accentText;
    private int background;
    private int surface;
    private int card;
    private int divider;
    private int input;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);

        loadColors();
        container = ((ZajelApplication) getApplication()).container();

        render();

        if (checkSelfPermission(Manifest.permission.READ_CONTACTS)
                == PackageManager.PERMISSION_GRANTED) {
            load();
        } else {
            requestPermissions(
                    new String[]{Manifest.permission.READ_CONTACTS},
                    CONTACTS_PERMISSION);
        }
    }

    private void loadColors() {
        ink = getColor(R.color.zajel_ink);
        muted = getColor(R.color.zajel_muted);
        accent = getColor(R.color.zajel_accent);
        accentText = getColor(R.color.zajel_accent_text);
        background = getColor(R.color.zajel_background);
        surface = getColor(R.color.zajel_surface);
        card = getColor(R.color.zajel_card);
        divider = getColor(R.color.zajel_divider);
        input = getColor(R.color.zajel_input);
    }

    private void render() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(background);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(18), dp(14), dp(18), dp(14));
        header.setBackgroundColor(surface);

        TextView back = new TextView(this);
        back.setText("‹");
        back.setTextSize(34);
        back.setTextColor(ink);
        back.setGravity(Gravity.CENTER);
        header.addView(
                back,
                new LinearLayout.LayoutParams(dp(42), dp(48)));
        back.setOnClickListener(v -> finish());

        TextView title = new TextView(this);
        title.setText("جهات الاتصال");
        title.setTextSize(23);
        title.setTextColor(ink);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setPadding(dp(8), 0, 0, 0);

        header.addView(
                title,
                new LinearLayout.LayoutParams(0, -2, 1));

        root.addView(header);

        View line = new View(this);
        line.setBackgroundColor(divider);
        root.addView(
                line,
                new LinearLayout.LayoutParams(-1, dp(1)));

        TextView subtitle = new TextView(this);
        subtitle.setText("الأشخاص الموجودون في دفتر هاتفك");
        subtitle.setTextSize(14);
        subtitle.setTextColor(muted);
        subtitle.setPadding(dp(18), dp(14), dp(18), dp(8));
        root.addView(subtitle);

        status = new TextView(this);
        status.setText("جارٍ تحميل جهات الاتصال...");
        status.setTextSize(14);
        status.setTextColor(muted);
        status.setPadding(dp(18), dp(8), dp(18), dp(12));
        root.addView(status);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.setVerticalScrollBarEnabled(true);
        scroll.setSmoothScrollingEnabled(true);
        scroll.setClipToPadding(false);
        scroll.setPadding(0, 0, 0, dp(12));

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(12), dp(4), dp(12), dp(20));

        scroll.addView(
                list,
                new ScrollView.LayoutParams(-1, -2));

        root.addView(
                scroll,
                new LinearLayout.LayoutParams(-1, 0, 1));

        setContentView(root);
    }

    @Override
    public void onRequestPermissionsResult(
            int request,
            String[] permissions,
            int[] results) {

        super.onRequestPermissionsResult(request, permissions, results);

        if (request == CONTACTS_PERMISSION
                && results.length > 0
                && results[0] == PackageManager.PERMISSION_GRANTED) {
            load();
        } else if (request == CONTACTS_PERMISSION) {
            status.setText(
                    "يلزم السماح بالوصول إلى جهات الاتصال لعرض الأسماء.");
        }
    }

    private void load() {
        status.setText("جارٍ تحميل جهات الاتصال...");
        list.removeAllViews();

        container.contacts.readDeviceContacts(
                new ContactsRepository.Callback<List<ContactEntry>>() {

                    @Override
                    public void success(List<ContactEntry> rows) {
                        runOnUiThread(() -> {
                            list.removeAllViews();

                            if (rows == null || rows.isEmpty()) {
                                status.setText(
                                        "لا توجد جهات اتصال بأرقام هاتف.");
                                return;
                            }

                            status.setText(
                                    "عدد جهات الاتصال: " + rows.size());

                            for (ContactEntry contact : rows) {
                                addContact(contact);
                            }
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> {
                            list.removeAllViews();
                            status.setText(
                                    "تعذرت قراءة جهات الاتصال. تحقق من الإذن وحاول مجددًا.");

                            Button retry = new Button(
                                    ContactsActivity.this);
                            retry.setText("إعادة المحاولة");
                            styleButton(retry);
                            retry.setOnClickListener(v -> load());
                            list.addView(retry);
                        });
                    }
                });
    }

    private void addContact(ContactEntry contact) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(10), dp(12), dp(10));
        row.setBackground(round(card, dp(14)));

        LinearLayout.LayoutParams rowParams =
                new LinearLayout.LayoutParams(-1, -2);
        rowParams.setMargins(0, 0, 0, dp(8));
        row.setLayoutParams(rowParams);

        TextView avatar = new TextView(this);
        String nameText = contact.name == null
                ? ""
                : contact.name.trim();

        avatar.setText(nameText.isEmpty()
                ? "؟"
                : nameText.substring(0, 1));
        avatar.setTextSize(19);
        avatar.setTextColor(accent);
        avatar.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        avatar.setGravity(Gravity.CENTER);
        avatar.setBackground(round(input, dp(28)));

        row.addView(
                avatar,
                new LinearLayout.LayoutParams(dp(48), dp(48)));

        LinearLayout details = new LinearLayout(this);
        details.setOrientation(LinearLayout.VERTICAL);
        details.setPadding(dp(12), 0, dp(8), 0);

        TextView name = new TextView(this);
        name.setText(nameText.isEmpty() ? "جهة اتصال" : nameText);
        name.setTextSize(16);
        name.setTextColor(ink);
        name.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        details.addView(name);

        TextView identifier = new TextView(this);
        identifier.setText(contact.identifier());
        identifier.setTextSize(12);
        identifier.setTextColor(muted);
        identifier.setPadding(0, dp(4), 0, 0);
        details.addView(identifier);

        row.addView(
                details,
                new LinearLayout.LayoutParams(0, -2, 1));

        Button invite = new Button(this);
        invite.setText("دعوة");
        invite.setTextSize(12);
        invite.setMinWidth(0);
        invite.setMinimumWidth(0);
        invite.setPadding(dp(8), 0, dp(8), 0);
        styleButton(invite);
        invite.setOnClickListener(v -> invite(contact));

        row.addView(
                invite,
                new LinearLayout.LayoutParams(-2, dp(44)));

        list.addView(row);
    }

    private void styleButton(Button button) {
        button.setTextColor(accentText);
        button.setBackgroundTintList(
                ColorStateList.valueOf(accent));
    }

    private void invite(ContactEntry contact) {
        Intent share = new Intent(Intent.ACTION_SEND);
        share.setType("text/plain");
        share.putExtra(
                Intent.EXTRA_TEXT,
                "انضم إلى Zajel للتواصل بأمان: "
                        + InviteConfig.ZAJEL_INVITE_URL);

        startActivity(Intent.createChooser(share, "إرسال دعوة"));
    }

    private GradientDrawable round(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        return drawable;
    }

    private int dp(float value) {
        return (int) (value * getResources()
                .getDisplayMetrics().density + 0.5f);
    }
}
