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

import com.zajel.app.GroupJoinRequestsActivity;
import com.zajel.app.GroupManagementActivity;
import com.zajel.app.GroupSettingsActivity;
import com.zajel.app.ZajelApplication;
import com.zajel.app.core.AppContainer;
import com.zajel.app.data.ChatDirectory;
import com.zajel.app.data.GroupRepository;
import com.zajel.app.domain.GroupMember;
import com.zajel.app.domain.UserSession;

import java.util.List;

/** قائمة الثلاث نقاط: الخيارات حسب دور المستخدم. */
final class GroupMenu {

    private final Activity activity;
    private final View anchor;
    private final String groupId, title;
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
                        activity.runOnUiThread(() -> open(members));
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

        if (session != null && members != null) {
            for (GroupMember member : members) {
                if (session.userId.equals(member.userId)) {
                    role = member.role;
                    break;
                }
            }
        }

        boolean manager = "owner".equals(role) || "admin".equals(role);

        PopupMenu popup = new PopupMenu(activity, anchor);
        Menu menu = popup.getMenu();

        SharedPreferences prefs =
                activity.getPreferences(Context.MODE_PRIVATE);
        String key = "group_muted_" + groupId;
        boolean muted = prefs.getBoolean(key, false);

        add(menu, muted ? "إلغاء الكتم" : "كتم", () -> {
            prefs.edit().putBoolean(key, !muted).apply();
            toast(muted ? "تم إلغاء الكتم" : "تم الكتم على هذا الجهاز");
        });

        add(menu, "أعضاء المجموعة", () -> showMembers(members));

        if (manager) {
            add(menu, "إدارة الأعضاء",
                    () -> start(GroupManagementActivity.class,
                            GroupManagementActivity.EXTRA_GROUP_ID,
                            GroupManagementActivity.EXTRA_GROUP_TITLE));
            add(menu, "طلبات الانضمام",
                    () -> start(GroupJoinRequestsActivity.class,
                            GroupJoinRequestsActivity.EXTRA_GROUP_ID,
                            GroupJoinRequestsActivity.EXTRA_GROUP_TITLE));
            add(menu, "إعدادات المجموعة",
                    () -> start(GroupSettingsActivity.class,
                            GroupSettingsActivity.EXTRA_GROUP_ID,
                            GroupSettingsActivity.EXTRA_GROUP_TITLE));
        }

        // المالك لا يغادر قبل نقل الملكية.
        if (!role.isEmpty() && !"owner".equals(role)) {
            add(menu, "مغادرة المجموعة", this::confirmLeave);
        }

        popup.show();
    }

    private void add(Menu menu, String label, Runnable action) {
        menu.add(label).setOnMenuItemClickListener(item -> {
            action.run();
            return true;
        });
    }

    private void start(Class<?> target, String idKey, String titleKey) {
        activity.startActivity(new Intent(activity, target)
                .putExtra(idKey, groupId)
                .putExtra(titleKey, title));
    }

    private void showMembers(List<GroupMember> members) {
        StringBuilder text = new StringBuilder();

        if (members != null) {
            for (GroupMember member : members) {
                String role = "owner".equals(member.role) ? "المالك"
                        : "admin".equals(member.role) ? "مسؤول" : "عضو";
                text.append(member.userId).append(" — ")
                        .append(role).append('\n');
            }
        }

        new AlertDialog.Builder(activity)
                .setTitle("أعضاء المجموعة")
                .setMessage(text.toString().trim())
                .setPositiveButton("إغلاق", null)
                .show();
    }

    private void confirmLeave() {
        new AlertDialog.Builder(activity)
                .setTitle("مغادرة المجموعة")
                .setMessage("هل تريد مغادرة " + title + "؟")
                .setNegativeButton("إلغاء", null)
                .setPositiveButton("مغادرة", (d, w) ->
                        new ChatDirectory(activity).leaveGroup(groupId,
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

    private void toast(String message) {
        Toast.makeText(activity, message, Toast.LENGTH_SHORT).show();
    }
}
