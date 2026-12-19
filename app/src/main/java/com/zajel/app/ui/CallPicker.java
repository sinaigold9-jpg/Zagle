package com.zajel.app.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.widget.Toast;

import com.zajel.app.CallActivity;
import com.zajel.app.core.AppContainer;
import com.zajel.app.core.NetworkStatus;
import com.zajel.app.data.ChatRepository;
import com.zajel.app.domain.Conversation;

import java.util.ArrayList;
import java.util.List;

/**
 * يعرض محادثات المستخدم المباشرة داخل زاجل ليختار منها من يتصل به.
 * لا يقرأ جهات اتصال الهاتف؛ المكالمة تمر عبر خلفية زاجل (CallActivity).
 */
public final class CallPicker {

    private static final String SELF_TITLE = "دردشتي مع نفسي";

    private CallPicker() { }

    public static void show(
            Activity activity,
            AppContainer container,
            boolean video
    ) {
        if (!NetworkStatus.isOnline(activity)) {
            Toast.makeText(
                    activity,
                    "لا يوجد اتصال بالإنترنت. لا يمكن بدء مكالمة الآن.",
                    Toast.LENGTH_SHORT).show();
            return;
        }

        container.chats.conversations(
                new ChatRepository.Callback<List<Conversation>>() {
                    @Override
                    public void success(List<Conversation> rows) {
                        activity.runOnUiThread(() ->
                                present(activity, rows, video));
                    }

                    @Override
                    public void error(Exception error) {
                        activity.runOnUiThread(() -> {
                            if (alive(activity)) {
                                Toast.makeText(
                                        activity,
                                        "تعذر تحميل المحادثات. حاول مرة أخرى.",
                                        Toast.LENGTH_SHORT).show();
                            }
                        });
                    }
                });
    }

    private static void present(
            Activity activity,
            List<Conversation> rows,
            boolean video
    ) {
        if (!alive(activity)) {
            return;
        }

        List<Conversation> direct = new ArrayList<>();

        if (rows != null) {
            for (Conversation c : rows) {
                if (c != null
                        && c.direct
                        && c.id != null
                        && !c.id.trim().isEmpty()
                        && !SELF_TITLE.equals(c.title)) {
                    direct.add(c);
                }
            }
        }

        if (direct.isEmpty()) {
            new AlertDialog.Builder(activity)
                    .setTitle(video ? "مكالمة فيديو" : "مكالمة صوتية")
                    .setMessage("لا توجد محادثات مباشرة بعد. ابحث عن "
                            + "شخص من الرئيسية وابدأ محادثة معه، "
                            + "ثم اتصل به.")
                    .setPositiveButton("حسنًا", null)
                    .show();
            return;
        }

        String[] titles = new String[direct.size()];

        for (int i = 0; i < direct.size(); i++) {
            String title = direct.get(i).title;
            titles[i] = title == null || title.trim().isEmpty()
                    ? "مستخدم زاجل"
                    : title.trim();
        }

        new AlertDialog.Builder(activity)
                .setTitle(video
                        ? "مكالمة فيديو مع..."
                        : "مكالمة صوتية مع...")
                .setItems(titles, (dialog, which) -> {
                    Conversation chosen = direct.get(which);

                    activity.startActivity(CallActivity.outgoing(
                            activity,
                            chosen.id,
                            titles[which],
                            video));
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private static boolean alive(Activity activity) {
        return !activity.isFinishing() && !activity.isDestroyed();
    }
}
