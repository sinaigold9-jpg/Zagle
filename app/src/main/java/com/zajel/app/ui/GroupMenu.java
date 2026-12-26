package com.zajel.app.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.view.Menu;
import android.view.View;
import android.widget.PopupMenu;
import android.widget.Toast;

import com.zajel.app.GroupDetailsActivity;
import com.zajel.app.ZajelApplication;
import com.zajel.app.core.AppContainer;
import com.zajel.app.core.ShareLinks;
import com.zajel.app.data.ChatDirectory;
import com.zajel.app.data.GroupRepository;
import com.zajel.app.domain.GroupMember;
import com.zajel.app.domain.UserSession;

import java.util.List;

/** قائمة الثلاث نقاط للمجموعة. */
final class GroupMenu {

    private final Activity activity;
    private final View anchor;
    private final String groupId;
    private final String title;
    private final AppContainer container;

    GroupMenu(Activity activity, View anchor,
              String groupId, String title) {
        this.activity = activity;
        this.anchor = anchor;
        this.groupId = groupId;
        this.title = title;
        this.container = ((ZajelApplication)
                activity.getApplication()).container();
    }

    void show() {
        anchor.setEnabled(false);

        container.groups.members(groupId,
                new GroupRepository.Callback<List<GroupMember>>() {
                    @Override
                    public void success(List<GroupMember> members) {
                        activity.runOnUiThread(
                                () -> open(members));
                    }

                    @Override
                    public void error(Exception error) {
                        activity.runOnUiThread(() -> {
                            anchor.setEnabled(true);
                            toast("تعذر تحميل خيارات المجموعة");
                        });
                    }
                });
    }

    private void open(List<GroupMember> members) {
        anchor.setEnabled(true);

        if (activity.isFinishing() || activity.isDestroyed()) {
            return;
        }

        UserSession session = container.auth.current();
        String role = "";

        if (session != null && session.userId != null
                && members != null) {
            for (GroupMember member : members) {
                if (member != null
                        && session.userId.equals(member.userId)) {
                    role = member.role;
                    break;
                }
            }
        }
        final String memberRole = role;
        PopupMenu popup = new PopupMenu(activity, anchor);
        Menu menu = popup.getMenu();

        add(menu, "معلومات المجموعة", () -> {
            Intent intent = new Intent(
                    activity, GroupDetailsActivity.class);

            intent.putExtra(
                    GroupDetailsActivity.EXTRA_GROUP_ID, groupId);

            intent.putExtra(
                    GroupDetailsActivity.EXTRA_GROUP_TITLE, title);

            activity.startActivity(intent);
        });

        SharedPreferences prefs =
                activity.getPreferences(Context.MODE_PRIVATE);

        String key = "group_muted_" + groupId;
        boolean muted = prefs.getBoolean(key, false);

        add(menu, muted ? "إلغاء الكتم" : "كتم", () -> {
            boolean newMuted = !muted;

            container.groups.setMuted(
                    groupId,
                    newMuted,
                    new GroupRepository.Callback<String>() {
                        @Override
                        public void success(String value) {
                            activity.runOnUiThread(() -> {
                                if (activity.isFinishing()
                                        || activity.isDestroyed()) {
                                    return;
                                }

                                prefs.edit()
                                        .putBoolean(key, newMuted)
                                        .apply();

                                toast(newMuted
                                        ? "تم كتم المجموعة"
                                        : "تم إلغاء كتم المجموعة");
                            });
                        }

                        @Override
                        public void error(Exception error) {
                            activity.runOnUiThread(() -> {
                                if (activity.isFinishing()
                                        || activity.isDestroyed()) {
                                    return;
                                }

                                toast("تعذر تغيير كتم المجموعة.");
                            });
                        }
                    });
        });
        
        
        add(menu, "مشاركة المجموعة", this::shareGroup);

        add(menu, "مغادرة المجموعة", () -> {
           if ("owner".equals(memberRole)) {
                new AlertDialog.Builder(activity)
                        .setTitle("مغادرة المجموعة")
                        .setMessage(
                                "يجب نقل ملكية المجموعة قبل مغادرتها.")
                        .setPositiveButton("حسنًا", null)
                        .show();
                return;
            }

            confirmLeave();
        });

        popup.show();
    }

    private void shareGroup() {
        String link = ShareLinks.build(
                ShareLinks.Kind.GROUP, groupId);

        if (link == null) {
            toast("تعذر إنشاء رابط المجموعة.");
            return;
        }

        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("text/plain");
        intent.putExtra(
                Intent.EXTRA_TEXT,
                title + "\n" + link);

        activity.startActivity(
                Intent.createChooser(intent, "مشاركة المجموعة"));
    }

    private void confirmLeave() {
        new AlertDialog.Builder(activity)
                .setTitle("مغادرة المجموعة")
                .setMessage("هل تريد مغادرة " + title + "؟")
                .setNegativeButton("إلغاء", null)
                .setPositiveButton("مغادرة", (dialog, which) ->
                        new ChatDirectory(activity).leaveGroup(
                                groupId,
                                new ChatDirectory.Callback<Void>() {
                                    @Override
                                    public void success(Void value) {
                                        toast("غادرت المجموعة");
                                        activity.finish();
                                    }

                                    @Override
                                    public void error(Exception error) {
                                        toast("تعذرت المغادرة");
                                    }
                                }))
                .show();
    }

    private void add(Menu menu, String label, Runnable action) {
        menu.add(label).setOnMenuItemClickListener(item -> {
            action.run();
            return true;
        });
    }

    private void toast(String message) {
        Toast.makeText(
                activity, message, Toast.LENGTH_SHORT).show();
    }
}
