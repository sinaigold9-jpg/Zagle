package com.zajel.app;

import android.app.Activity;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.zajel.app.core.AppContainer;
import com.zajel.app.domain.UserSession;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;

public final class DeepLinkContentActivity extends Activity {

    private static final String API_BASE =
            "https://zagle.sinaigold9.workers.dev";

    private LinearLayout root;
    private TextView status;

    private String pendingUrl;
    private String kind;
    private String resourceId;
    private String postId;

    private AppContainer container;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        container =
                ((ZajelApplication) getApplication()).container();

        renderLoading();

        pendingUrl =
                DeepLinkActivity.getPendingDeepLink(this);

        if (pendingUrl == null || pendingUrl.trim().isEmpty()) {
            showError("لا يوجد رابط محفوظ لفتحه.");
            return;
        }

        if (!parseDeepLink(pendingUrl)) {
            showError("نوع الرابط غير مدعوم أو أن الرابط غير صالح.");
            return;
        }

        loadContent();
    }

    private boolean parseDeepLink(String value) {
        try {
            Uri uri = Uri.parse(value);

            if (!"https".equalsIgnoreCase(uri.getScheme())
                    || !"zagle.pages.dev".equalsIgnoreCase(uri.getHost())) {
                return false;
            }

            List<String> parts = uri.getPathSegments();

            if (parts.size() < 2) {
                return false;
            }

            kind = parts.get(0);

            if (!"group".equals(kind)
                    && !"channel".equals(kind)) {
                return false;
            }

            resourceId = parts.get(1);

            if (resourceId.trim().isEmpty()) {
                return false;
            }

            if (parts.size() == 2) {
                postId = null;
                return true;
            }

            if (parts.size() == 3
                    && "posts".equals(parts.get(2))) {
                postId = null;
                return true;
            }

            if (parts.size() == 4
                    && "posts".equals(parts.get(2))) {
                postId = parts.get(3);
                return !postId.trim().isEmpty();
            }

            return false;

        } catch (Exception error) {
            return false;
        }
    }

    private void renderLoading() {
        ScrollView scroll = new ScrollView(this);

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(36, 48, 36, 32);
        root.setBackgroundColor(Color.WHITE);

        scroll.addView(root);
        setContentView(scroll);

        TextView title = new TextView(this);
        title.setText("زاجل");
        title.setTextSize(25);
        title.setTextColor(Color.rgb(24, 45, 61));
        root.addView(title);

        status = new TextView(this);
        status.setText("جارٍ تحميل المحتوى...");
        status.setTextSize(16);
        status.setTextColor(Color.DKGRAY);
        status.setPadding(0, 24, 0, 16);
        root.addView(status);
    }

    private void loadContent() {
        status.setText("جارٍ جلب بيانات الرابط من الخادم...");

        new Thread(() -> {
            try {
                UserSession session = container.auth.current();

                if (session == null) {
                    throw new Exception(
                            "يجب تسجيل الدخول لفتح هذا الرابط."
                    );
                }

                String token = session.accessToken;

                String resourcePath =
                        "/v1/deep-links/"
                                + kind
                                + "/"
                                + Uri.encode(resourceId);

                JSONObject resourceResponse =
                        request(resourcePath, token);

                JSONObject resource =
                        resourceResponse.optJSONObject(kind);

                if (resource == null) {
                    throw new Exception(
                            "لم يتم العثور على بيانات المجموعة أو القناة."
                    );
                }

                JSONObject specificPost = null;
                JSONArray posts = new JSONArray();

                if (postId != null) {

                    String postPath =
                            resourcePath
                                    + "/posts/"
                                    + Uri.encode(postId);

                    JSONObject postResponse =
                            request(postPath, token);

                    specificPost =
                            postResponse.optJSONObject("post");

                    if (specificPost == null) {
                        throw new Exception(
                                "لم يتم العثور على المنشور المطلوب."
                        );
                    }

                } else {

                    JSONObject postsResponse =
                            request(resourcePath + "/posts", token);

                    posts = postsResponse.optJSONArray("posts");

                    if (posts == null) {
                        posts = new JSONArray();
                    }
                }

                JSONObject finalPost = specificPost;
                JSONArray finalPosts = posts;

                runOnUiThread(() ->
                        showContent(resource, finalPost, finalPosts)
                );

            } catch (Exception error) {
                String message = error.getMessage();

                runOnUiThread(() ->
                        showError(
                                message == null
                                        ? "تعذر تحميل المحتوى."
                                        : message
                        )
                );
            }
        }).start();
    }

    private JSONObject request(
            String path,
            String accessToken
    ) throws Exception {

        HttpURLConnection connection =
                (HttpURLConnection) new URL(API_BASE + path)
                        .openConnection();

        try {
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(20000);

            connection.setRequestProperty(
                    "Accept",
                    "application/json"
            );

            if (accessToken != null
                    && !accessToken.trim().isEmpty()) {

                connection.setRequestProperty(
                        "Authorization",
                        "Bearer " + accessToken
                );
            }

            int code = connection.getResponseCode();

            InputStream stream =
                    code >= 400
                            ? connection.getErrorStream()
                            : connection.getInputStream();

            String response = readStream(stream);

            if (code == 401) {
                throw new Exception(
                        "انتهت صلاحية الجلسة أو يلزم تسجيل الدخول."
                );
            }

            if (code == 403 || code == 404) {
                throw new Exception(
                        "المحتوى غير متاح أو ليس لديك صلاحية الوصول إليه."
                );
            }

            if (code < 200 || code >= 300) {
                throw new Exception(
                        "فشل الاتصال بالخادم. رمز الاستجابة: " + code
                );
            }

            return new JSONObject(response);

        } finally {
            connection.disconnect();
        }
    }

    private String readStream(InputStream stream)
            throws Exception {

        if (stream == null) {
            return "";
        }

        StringBuilder result = new StringBuilder();

        try (BufferedReader reader =
                     new BufferedReader(
                             new InputStreamReader(stream, "UTF-8")
                     )) {

            String line;

            while ((line = reader.readLine()) != null) {
                result.append(line);
            }
        }

        return result.toString();
    }

    private void showContent(
            JSONObject resource,
            JSONObject specificPost,
            JSONArray posts
    ) {
        root.removeAllViews();

        String titleValue =
                resource.optString("title", "بدون عنوان");

        String description =
                resource.optString("description", "");

        addText(
                "زاجل",
                25,
                Color.rgb(24, 45, 61)
        );

        addText(
                "channel".equals(kind)
                        ? "محتوى القناة"
                        : "محتوى المجموعة",
                15,
                Color.GRAY
        );

        addText(
                titleValue,
                23,
                Color.rgb(24, 45, 61)
        );

        if (!description.isEmpty()) {
            addText(
                    description,
                    16,
                    Color.DKGRAY
            );
        }

        addText(
                "المنشورات",
                19,
                Color.rgb(24, 45, 61)
        );

        if (specificPost != null) {

            addPost(specificPost);

        } else if (posts.length() == 0) {

            addText(
                    "لا توجد منشورات متاحة حاليًا.",
                    15,
                    Color.GRAY
            );

        } else {

            for (int i = 0; i < posts.length(); i++) {
                JSONObject post = posts.optJSONObject(i);

                if (post != null) {
                    addPost(post);
                }
            }
        }

        status = new TextView(this);
        status.setText("تم فتح المحتوى بنجاح.");
        status.setTextColor(Color.rgb(20, 130, 90));
        status.setTextSize(14);
        status.setPadding(0, 24, 0, 12);
        root.addView(status);

        // لا نمسح الرابط إلا بعد نجاح تحميل البيانات وعرضها.
        DeepLinkActivity.clearPendingDeepLink(this);
    }

    private void addPost(JSONObject post) {
        String body = post.optString("body", "");

        if (body.trim().isEmpty()) {
            body = "منشور بدون نص.";
        }

        TextView item = new TextView(this);
        item.setText(body);
        item.setTextSize(16);
        item.setTextColor(Color.rgb(45, 55, 65));
        item.setPadding(18, 18, 18, 18);
        item.setBackgroundColor(Color.rgb(243, 247, 249));

        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(
                        -1,
                        -2
                );

        params.setMargins(0, 8, 0, 12);

        root.addView(item, params);
    }

    private void addText(
            String value,
            int size,
            int color
    ) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        text.setGravity(Gravity.CENTER_VERTICAL);
        text.setPadding(0, 10, 0, 10);

        root.addView(text);
    }

    private void showError(String message) {
        status.setText(message);
        status.setTextColor(Color.rgb(190, 45, 45));

        // الرابط يظل محفوظًا حتى إصلاح المشكلة وإعادة المحاولة.
    }
}
