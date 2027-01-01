package com.zajel.app.data;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;

import com.zajel.app.core.NetworkStatus;
import com.zajel.app.core.SupabaseClient;
import com.zajel.app.domain.Profile;
import com.zajel.app.domain.UserSession;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Profile data lives in Supabase (name, username, avatar reference).
 * The avatar image itself lives in Backblaze B2, and the profile
 * is cached on the device so it shows without internet.
 */
public final class SupabaseProfileRepository
        implements ProfileRepository {

    private static final String AVATAR_STATE_PREFS =
            "zajel_profile_avatar_state";

    private static final String AVATAR_MIME = "image/jpeg";
    private static final int AVATAR_MAX_SIDE = 1024;
    private static final int AVATAR_JPEG_QUALITY = 85;

                
    private static final String PROFILE_COLUMNS =
            "id,username,display_name,avatar_url,"
                    + "display_name_changed_at,username_changed_at,"
                    + "birth_date,gender,bio";
                

    private final Context appContext;
    private final SupabaseClient api;
    private final SecureSessionStore store;
    private final LocalProfileCache cache;
    private final B2MediaStorageRepository media;
    private final SharedPreferences avatarState;

    private final ExecutorService executor =
            Executors.newSingleThreadExecutor();

    public SupabaseProfileRepository(
            Context context,
            SupabaseClient api,
            SecureSessionStore store
    ) {
        this.appContext = context.getApplicationContext();
        this.api = api;
        this.store = store;
        this.cache = new LocalProfileCache(appContext);
        this.media = new B2MediaStorageRepository(api);
        this.avatarState = appContext.getSharedPreferences(
                AVATAR_STATE_PREFS,
                Context.MODE_PRIVATE
        );
    }

    // ───────────── profile data ─────────────

    @Override
    public void get(Callback<Profile> callback) {
        executor.execute(() -> {
            try {
                UserSession session = requireSession();
                Profile result;

                try {
                    result = fetch(session);
                    cache.save(session.userId, result);
                } catch (Exception error) {
                    Profile saved = cache.load(session.userId);

                    if (saved != null && isConnectionProblem(error)) {
                        result = saved;
                    } else {
                        throw error;
                    }
                }

                callback.success(result);

            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    @Override
    public void getById(String userId, Callback<Profile> callback) {
        executor.execute(() -> {
            try {
                UserSession session = requireSession();
                String id = userId == null ? "" : userId.trim();

                if (id.isEmpty()) {
                    throw new IllegalArgumentException(
                            "معرّف المستخدم غير صالح.");
                }

                JSONObject response = api.request(
                        "GET",
                        "/rest/v1/profiles?id=eq." + id
                                + "&select=" + PROFILE_COLUMNS
                                + "&limit=1",
                        session.accessToken,
                        null
                );

                JSONArray rows = response.optJSONArray("rows");
                JSONObject row = rows == null
                        ? null
                        : rows.optJSONObject(0);

                if (row == null) {
                    throw new IllegalStateException(
                            "لم يتم العثور على بيانات المستخدم.");
                }

                Profile profile = new Profile(
                        id,
                        nullableString(row, "username"),
                        nullableString(row, "display_name"),
                        nullableString(row, "avatar_url"),
                        nullableString(row, "display_name_changed_at"),
                        nullableString(row, "username_changed_at"),
                        Collections.emptyList(),
                        Collections.emptyList(),
                        nullableString(row, "birth_date"),
                        nullableString(row, "gender"),
                        nullableString(row, "bio")
                );

                cache.save(id, profile);
                callback.success(profile);
            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    @Override
    public void update(
            String username,
            String displayName,
            String avatarUrl,
            Callback<Profile> callback
    ) {
        executor.execute(() -> {
            try {
                UserSession session = requireSession();

                String normalizedUsername = normalizeUsername(username);

                JSONObject body = new JSONObject();

                body.put(
                        "username",
                        normalizedUsername.isEmpty()
                                ? JSONObject.NULL
                                : normalizedUsername
                );

                body.put("display_name", nullIfBlank(displayName));
                body.put("avatar_url", nullIfBlank(avatarUrl));

                api.request(
                        "PATCH",
                        profilePath(session),
                        session.accessToken,
                        body
                );

                // PATCH may return an empty response, so read it back.
                Profile saved = fetch(session);

                if (!normalizedUsername.equalsIgnoreCase(
                        normalizeUsername(saved.username))) {
                    throw new IllegalStateException(
                            "لم تتطابق قيمة اسم المستخدم مع القيمة "
                                    + "المحفوظة في قاعدة البيانات."
                    );
                }

                cache.save(session.userId, saved);
                callback.success(saved);

            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    /**
     * Sends only the fields that are not null. The database trigger
     * (supabase/account_profile.sql) enforces the 45-day and 14-day
     * limits and validates every value, so the errors it raises
     * (for example display_name_locked_until:...) reach the caller
     * inside the exception message.
     */
    @Override
    public void updateIdentity(
            String displayName,
            String username,
            Callback<Profile> callback
    ) {
        executor.execute(() -> {
            try {
                UserSession session = requireSession();

                if (!NetworkStatus.isOnline(appContext)) {
                    throw new IOException(
                            "لا يوجد اتصال بالإنترنت. "
                                    + "لا يمكن حفظ التغييرات الآن."
                    );
                }

                JSONObject body = new JSONObject();

                if (displayName != null) {
                    body.put("display_name", nullIfBlank(displayName));
                }

                if (username != null) {
                    String normalized = normalizeUsername(username);

                    body.put(
                            "username",
                            normalized.isEmpty()
                                    ? JSONObject.NULL
                                    : normalized
                    );
                }

                if (body.length() > 0) {
                    api.request(
                            "PATCH",
                            profilePath(session),
                            session.accessToken,
                            body
                    );
                }

                // PATCH may return an empty response, so read it back.
                Profile saved = fetch(session);

                cache.save(session.userId, saved);
                callback.success(saved);

            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    @Override
    public void updateAccountDetails(
            List<String> additionalEmails,
            List<String> additionalPhones,
            String birthDate,
            Callback<Profile> callback
    ) {
        executor.execute(() -> {
            try {
                UserSession session = requireSession();
                if (!NetworkStatus.isOnline(appContext)) {
                    throw new IOException(
                            "لا يوجد اتصال بالإنترنت الآن.");
                }

                JSONObject contacts = new JSONObject()
                        .put("user_id", session.userId)
                        .put("emails", jsonArray(additionalEmails))
                        .put("phones", jsonArray(additionalPhones));
                api.request(
                        "POST",
                        "/rest/v1/profile_additional_contacts"
                                + "?on_conflict=user_id",
                        session.accessToken,
                        contacts);

                api.request(
                        "PATCH",
                        profilePath(session),
                        session.accessToken,
                        new JSONObject().put("birth_date",
                                isBlank(birthDate)
                                        ? JSONObject.NULL : birthDate.trim()));

                Profile saved = fetch(session);
                cache.save(session.userId, saved);
                callback.success(saved);
            } catch (Exception error) {
                callback.error(error);
            }
        });
    }             
                
    @Override
    public void updateGender(
            String gender,
            Callback<Profile> callback
    ) {
        executor.execute(() -> {
            try {
                UserSession session = requireSession();

                if (!NetworkStatus.isOnline(appContext)) {
                    throw new IOException(
                            "لا يوجد اتصال بالإنترنت. "
                                    + "لا يمكن حفظ الجنس الآن."
                    );
                }

                String value = gender == null ? "" : gender.trim();

                if (!value.isEmpty()
                        && !value.equals("male")
                        && !value.equals("female")
                        && !value.equals("custom")) {
                    throw new IllegalArgumentException(
                            "اختيار الجنس غير صالح."
                    );
                }

                JSONObject body = new JSONObject().put(
                        "gender",
                        value.isEmpty() ? JSONObject.NULL : value
                );

                api.request(
                        "PATCH",
                        profilePath(session),
                        session.accessToken,
                        body
                );

                Profile saved = fetch(session);
                cache.save(session.userId, saved);
                callback.success(saved);

            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    @Override
    public void updateBio(String bio, Callback<Profile> callback) {
        executor.execute(() -> {
            try {
                UserSession session = requireSession();

                if (!NetworkStatus.isOnline(appContext)) {
                    throw new IOException(
                            "لا يوجد اتصال بالإنترنت. "
                                    + "لا يمكن حفظ النبذة الآن.");
                }

                JSONObject body = new JSONObject();
                body.put("bio", isBlank(bio) ? JSONObject.NULL : bio.trim());

                api.request(
                        "PATCH",
                        profilePath(session),
                        session.accessToken,
                        body);

                Profile saved = fetch(session);
                cache.save(session.userId, saved);
                callback.success(saved);
            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    @Override
    public Profile cached() {
        try {
            UserSession session = store.read();

            if (session == null || isBlank(session.userId)) {
                return null;
            }

            return cache.load(session.userId);
        } catch (Exception error) {
            return null;
        }
    }

    @Override
    public Profile cached(String userId) {
        return isBlank(userId) ? null : cache.load(userId);
    }
                
    // ───────────── avatar ─────────────

    @Override
    public File cachedAvatarFile() {
        try {
            UserSession session = store.read();

            if (session == null || isBlank(session.userId)
                    || !cache.hasAvatar(session.userId)) {
                return null;
            }

            return cache.avatarFile(session.userId);
        } catch (Exception error) {
            return null;
        }
    }

    @Override
    public File cachedAvatarFile(String userId) {
        if (isBlank(userId) || !cache.hasAvatar(userId)) {
            return null;
        }
        return cache.avatarFile(userId);
    }

    @Override
    public void loadAvatar(Callback<File> callback) {
        executor.execute(() -> {
            try {
                UserSession session = requireSession();
                Profile profile = cache.load(session.userId);

                if (profile == null || isBlank(profile.avatarUrl)) {
                    callback.success(null);
                    return;
                }

                String mediaId = profile.avatarUrl.trim();
                File target = cache.avatarFile(session.userId);

                if (cache.hasAvatar(session.userId)
                        && mediaId.equals(downloadedAvatarId(
                                session.userId))) {
                    callback.success(target);
                    return;
                }

                try {
                    media.download(
                            session.accessToken,
                            mediaId,
                            target
                    );

                    markAvatar(session.userId, mediaId);
                    callback.success(target);

                } catch (Exception error) {
                    // An older local copy is better than no picture.
                    if (cache.hasAvatar(session.userId)) {
                        callback.success(target);
                    } else {
                        throw error;
                    }
                }

            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    @Override
    public void loadAvatar(
            String userId,
            String mediaId,
            Callback<File> callback
    ) {
        executor.execute(() -> {
            try {
                UserSession session = requireSession();
                String id = userId == null ? "" : userId.trim();
                String path = mediaId == null ? "" : mediaId.trim();

                if (isBlank(id) || isBlank(path)) {
                    callback.success(null);
                    return;
                }

                File target = cache.avatarFile(id);
                if (cache.hasAvatar(id)
                        && path.equals(downloadedAvatarId(id))) {
                    callback.success(target);
                    return;
                }

                media.download(session.accessToken, path, target);
                markAvatar(id, path);
                callback.success(target);
            } catch (Exception error) {
                if (!isBlank(userId) && cache.hasAvatar(userId)) {
                    callback.success(cache.avatarFile(userId));
                } else {
                    callback.error(error);
                }
            }
        });
    }

    @Override
    public void updateAvatar(
            Uri source,
            Callback<Profile> callback
    ) {
        executor.execute(() -> {
            File prepared = null;

            try {
                UserSession session = requireSession();

                if (source == null) {
                    throw new IllegalArgumentException(
                            "لم يتم اختيار صورة."
                    );
                }

                if (!NetworkStatus.isOnline(appContext)) {
                    throw new IOException(
                            "لا يوجد اتصال بالإنترنت. "
                                    + "لا يمكن تغيير الصورة الآن."
                    );
                }

                prepared = prepareAvatar(source);

                MediaStorageRepository.StoredMedia stored =
                        media.uploadAvatar(
                                session.accessToken,
                                prepared,
                                AVATAR_MIME
                        );

                if (stored == null || isBlank(stored.path)) {
                    throw new IOException(
                            "لم يُرجع الخادم معرّف الصورة."
                    );
                }

                api.request(
                        "PATCH",
                        profilePath(session),
                        session.accessToken,
                        new JSONObject().put("avatar_url", stored.path)
                );

                Profile saved = fetch(session);

                if (!stored.path.equals(saved.avatarUrl)) {
                    throw new IllegalStateException(
                            "لم يتم حفظ الصورة في الملف الشخصي."
                    );
                }

                cache.save(session.userId, saved);

                // Keep the new picture on the device so it opens offline.
                try {
                    copyFile(prepared, cache.avatarFile(session.userId));
                    markAvatar(session.userId, stored.path);
                } catch (Exception copyError) {
                    clearAvatarMark(session.userId);
                }

                callback.success(saved);

            } catch (Exception error) {
                callback.error(error);

            } finally {
                if (prepared != null) {
                    prepared.delete();
                }
            }
        });
    }

    @Override
    public void removeAvatar(Callback<Profile> callback) {
        executor.execute(() -> {
            try {
                UserSession session = requireSession();

                api.request(
                        "PATCH",
                        profilePath(session),
                        session.accessToken,
                        new JSONObject().put(
                                "avatar_url", JSONObject.NULL)
                );

                Profile saved = fetch(session);

                cache.save(session.userId, saved);
                cache.deleteAvatar(session.userId);
                clearAvatarMark(session.userId);

                callback.success(saved);

            } catch (Exception error) {
                callback.error(error);
            }
        });
    }

    /**
     * Decodes the picked image, fixes its rotation, shrinks it to at
     * most 1024 px and saves a JPEG in the cache folder.
     * The caller deletes the returned file.
     */
    private File prepareAvatar(Uri source) throws Exception {
        ContentResolver resolver = appContext.getContentResolver();

        Bitmap decoded = null;
        Bitmap transformed = null;
        Bitmap flat = null;

        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;

            try (InputStream in = resolver.openInputStream(source)) {
                if (in == null) {
                    throw new IOException(
                            "تعذر فتح الصورة المختارة.");
                }

                BitmapFactory.decodeStream(in, null, bounds);
            }

            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                throw new IllegalArgumentException(
                        "الملف المختار ليس صورة صالحة.");
            }

            int sample = 1;

            while (Math.max(bounds.outWidth, bounds.outHeight)
                    / sample > AVATAR_MAX_SIDE * 2) {
                sample *= 2;
            }

            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;

            try (InputStream in = resolver.openInputStream(source)) {
                if (in == null) {
                    throw new IOException(
                            "تعذر فتح الصورة المختارة.");
                }

                decoded = BitmapFactory.decodeStream(in, null, options);
            }

            if (decoded == null) {
                throw new IllegalArgumentException(
                        "تعذر قراءة الصورة المختارة.");
            }

            int degrees = readRotation(resolver, source);

            float scale = Math.min(
                    1f,
                    (float) AVATAR_MAX_SIDE / Math.max(
                            decoded.getWidth(), decoded.getHeight())
            );

            Matrix matrix = new Matrix();

            if (degrees != 0) {
                matrix.postRotate(degrees);
            }

            if (scale < 1f) {
                matrix.postScale(scale, scale);
            }

            transformed = Bitmap.createBitmap(
                    decoded, 0, 0,
                    decoded.getWidth(), decoded.getHeight(),
                    matrix, true
            );

            // JPEG has no transparency, so draw on a white background.
            flat = Bitmap.createBitmap(
                    transformed.getWidth(),
                    transformed.getHeight(),
                    Bitmap.Config.ARGB_8888
            );

            Canvas canvas = new Canvas(flat);
            canvas.drawColor(Color.WHITE);
            canvas.drawBitmap(transformed, 0, 0, null);

            File output = File.createTempFile(
                    "zajel_avatar_", ".jpg", appContext.getCacheDir());

            boolean written;

            try (FileOutputStream out = new FileOutputStream(output)) {
                written = flat.compress(
                        Bitmap.CompressFormat.JPEG,
                        AVATAR_JPEG_QUALITY,
                        out
                );
            }

            if (!written || output.length() == 0) {
                output.delete();
                throw new IOException("تعذر معالجة الصورة.");
            }

            return output;

        } catch (OutOfMemoryError error) {
            throw new IOException("الصورة كبيرة جدًا على هذا الجهاز.");

        } finally {
            if (flat != null) {
                flat.recycle();
            }

            if (transformed != null && transformed != decoded) {
                transformed.recycle();
            }

            if (decoded != null) {
                decoded.recycle();
            }
        }
                    }
                
    private int readRotation(ContentResolver resolver, Uri source) {
        try (InputStream in = resolver.openInputStream(source)) {
            if (in == null) {
                return 0;
            }

            int orientation = new ExifInterface(in).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL);

            switch (orientation) {
                case ExifInterface.ORIENTATION_ROTATE_90:
                    return 90;
                case ExifInterface.ORIENTATION_ROTATE_180:
                    return 180;
                case ExifInterface.ORIENTATION_ROTATE_270:
                    return 270;
                default:
                    return 0;
            }
        } catch (Exception error) {
            return 0;
        }
    }

    private void copyFile(File from, File to) throws IOException {
        File temporary = new File(to.getAbsolutePath() + ".tmp");

        try (FileInputStream in = new FileInputStream(from);
             FileOutputStream out = new FileOutputStream(temporary)) {

            byte[] chunk = new byte[16 * 1024];
            int count;

            while ((count = in.read(chunk)) != -1) {
                out.write(chunk, 0, count);
            }

            out.flush();
        }

        if (to.exists() && !to.delete()) {
            temporary.delete();
            throw new IOException("cannot_replace_avatar");
        }

        if (!temporary.renameTo(to)) {
            temporary.delete();
            throw new IOException("cannot_save_avatar");
        }
    }

    // ───────────── helpers ─────────────

    private Profile fetch(UserSession session) throws Exception {
        JSONObject response = api.request(
                "GET",
                profilePath(session)
                        + "&select=" + PROFILE_COLUMNS
                        + "&limit=1",
                session.accessToken,
                null
        );

        JSONArray rows = response.optJSONArray("rows");

        JSONObject row = rows == null
                ? null
                : rows.optJSONObject(0);

        if (row == null) {
            throw new IllegalStateException(
                    "لم يتم العثور على بيانات الملف الشخصي "
                            + "في قاعدة البيانات."
            );
        }

        JSONObject contacts = null;

try {
    JSONObject contactsResponse = api.request(
            "GET",
            "/rest/v1/profile_additional_contacts?user_id=eq."
                    + session.userId
                    + "&select=emails,phones&limit=1",
            session.accessToken,
            null
    );

    JSONArray contactsRows =
            contactsResponse.optJSONArray("rows");

    contacts = contactsRows == null
            ? null
            : contactsRows.optJSONObject(0);

} catch (Exception ignored) {
    // Additional contacts are optional.
    // Do not block loading the main profile.
}

        return new Profile(
                session.userId,
                nullableString(row, "username"),
                nullableString(row, "display_name"),
                nullableString(row, "avatar_url"),
                nullableString(row, "display_name_changed_at"),
                nullableString(row, "username_changed_at"),
                stringArray(contacts, "emails"),
                stringArray(contacts, "phones"),
                nullableString(row, "birth_date"),
                nullableString(row, "gender"),
                nullableString(row, "bio")
        );
    }

    private UserSession requireSession() {
        UserSession session = store.read();

        if (session == null
                || isBlank(session.userId)
                || isBlank(session.accessToken)) {
            throw new IllegalStateException(
                    "يجب تسجيل الدخول أولاً."
            );
        }

        return session;
    }

    private String profilePath(UserSession session) {
        return "/rest/v1/profiles?id=eq." + session.userId;
    }

    /** True only for network failures, when cached data is safe to show. */
    private boolean isConnectionProblem(Exception error) {
        return error instanceof IOException
                || !NetworkStatus.isOnline(appContext);
    }

    private String downloadedAvatarId(String userId) {
        return avatarState.getString("avatar_media:" + userId, "");
    }

    private void markAvatar(String userId, String mediaId) {
        avatarState.edit()
                .putString("avatar_media:" + userId, mediaId)
                .apply();
    }

    private void clearAvatarMark(String userId) {
        avatarState.edit()
                .remove("avatar_media:" + userId)
                .apply();
    }

    private String normalizeUsername(String value) {
        String result = value == null ? "" : value.trim();

        while (result.startsWith("@")) {
            result = result.substring(1).trim();
        }

        return result;
    }

    private Object nullIfBlank(String value) {
        return isBlank(value) ? JSONObject.NULL : value.trim();
    }

    private String nullableString(JSONObject row, String key) {
        if (row == null || row.isNull(key)) {
            return "";
        }

        String value = row.optString(key, "");
        return "null".equalsIgnoreCase(value) ? "" : value.trim();
    }

    private List<String> stringArray(JSONObject row, String key) {
        List<String> result = new ArrayList<>();
        JSONArray values = row == null ? null : row.optJSONArray(key);
        if (values != null) {
            for (int i = 0; i < values.length(); i++) {
                String value = values.optString(i, "").trim();
                if (!value.isEmpty()) {
                    result.add(value);
                }
            }
        }
        return result;
    }

    private JSONArray jsonArray(List<String> values) {
        JSONArray result = new JSONArray();
        if (values != null) {
            for (String value : values) {
                if (!isBlank(value)) {
                    result.put(value.trim());
                }
            }
        }
        return result;
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
                }
