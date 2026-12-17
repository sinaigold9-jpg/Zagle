package com.zajel.app.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Outline;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.ImageView;
import android.widget.TextView;

import com.zajel.app.core.SupabaseClient;
import com.zajel.app.data.B2MediaStorageRepository;
import com.zajel.app.data.SecureSessionStore;
import com.zajel.app.domain.UserSession;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * يحمّل صور الملفات الشخصية لأي مستخدم ويعرضها دائرية.
 *
 * كاش في الذاكرة + كاش على القرص بمعرّف الصورة. المعرّف لا يتكرر
 * (كل صورة جديدة لها معرّف جديد)، فلا حاجة لإبطال الكاش.
 * طلبات المعرّف نفسه تُدمج في تنزيل واحد.
 *
 * الاستخدام:
 *   AvatarLoader.get(context).bind(image, initial, mediaId, name);
 */
public final class AvatarLoader {

    private static final int DECODE_SIDE = 256;
    private static final long FAIL_RETRY_MS = 60_000L;

    private static AvatarLoader instance;

    public static synchronized AvatarLoader get(Context context) {
        if (instance == null) {
            instance = new AvatarLoader(context.getApplicationContext());
        }

        return instance;
    }

    public interface Listener {
        /** bitmap = null عند الفشل. تُستدعى على خيط الواجهة. */
        void onLoaded(Bitmap bitmap);
    }

    private final Context context;
    private final SecureSessionStore sessions;
    private final B2MediaStorageRepository media;
    private final Handler main = new Handler(Looper.getMainLooper());

    private final ExecutorService executor =
            Executors.newFixedThreadPool(2);

    private final LruCache<String, Bitmap> memory =
            new LruCache<String, Bitmap>(
                    (int) (Runtime.getRuntime().maxMemory() / 16 / 1024)) {
                @Override
                protected int sizeOf(String key, Bitmap value) {
                    return value.getByteCount() / 1024;
                }
            };

    private final Map<String, List<Listener>> waiting = new HashMap<>();
    private final Map<String, Long> failed = new HashMap<>();

    private AvatarLoader(Context appContext) {
        this.context = appContext;
        this.sessions = new SecureSessionStore(appContext);
        this.media = new B2MediaStorageRepository(
                new SupabaseClient(appContext));
    }

    /**
     * يعرض الصورة داخل image، أو الحرف الأول داخل initial
     * إن لم توجد صورة أو لم تصل بعد.
     */
    public void bind(
            ImageView image,
            TextView initial,
            String mediaId,
            String name
    ) {
        circle(image);

        String id = mediaId == null ? "" : mediaId.trim();
        String label = name == null ? "" : name.trim();

        if (initial != null) {
            initial.setText(label.isEmpty() ? "؟" : label.substring(0, 1));
            initial.setVisibility(View.VISIBLE);
        }

        image.setTag(id);
        image.setImageDrawable(null);
        image.setVisibility(View.GONE);

        if (id.isEmpty()) {
            return;
        }

        load(id, bitmap -> {
            if (bitmap == null || !id.equals(image.getTag())) {
                return;
            }

            image.setImageBitmap(bitmap);
            image.setVisibility(View.VISIBLE);

            if (initial != null) {
                initial.setVisibility(View.GONE);
            }
        });
    }

    /** يستدعى من خيط الواجهة. */
    public void load(String mediaId, Listener listener) {
        if (mediaId == null || mediaId.trim().isEmpty()
                || listener == null) {
            return;
        }

        final String id = mediaId.trim();

        Bitmap cached = memory.get(id);

        if (cached != null) {
            listener.onLoaded(cached);
            return;
        }

        synchronized (waiting) {
            Long failedAt = failed.get(id);

            if (failedAt != null
                    && System.currentTimeMillis() - failedAt
                            < FAIL_RETRY_MS) {
                return;
            }

            List<Listener> list = waiting.get(id);

            if (list != null) {
                list.add(listener);
                return;
            }

            list = new ArrayList<>();
            list.add(listener);
            waiting.put(id, list);
        }

        executor.execute(() -> fetch(id));
    }

    private void fetch(String id) {
        Bitmap bitmap = null;

        try {
            File file = diskFile(id);

            if (file.isFile() && file.length() > 0) {
                bitmap = decode(file);

                if (bitmap == null) {
                    file.delete();
                }
            }

            if (bitmap == null) {
                UserSession session = sessions.read();

                if (session != null
                        && !session.accessToken.isEmpty()) {
                    media.download(session.accessToken, id, file);
                    bitmap = decode(file);

                    if (bitmap == null) {
                        file.delete();
                    }
                }
            }
        } catch (Exception | OutOfMemoryError ignored) {
            bitmap = null;
        }

        final Bitmap result = bitmap;

        main.post(() -> {
            List<Listener> list;

            synchronized (waiting) {
                list = waiting.remove(id);

                if (result == null) {
                    failed.put(id, System.currentTimeMillis());
                } else {
                    failed.remove(id);
                }
            }

            if (result != null) {
                memory.put(id, result);
            }

            if (list != null) {
                for (Listener item : list) {
                    item.onLoaded(result);
                }
            }
        });
    }

    private File diskFile(String id) {
        File folder = new File(context.getCacheDir(), "avatars");

        if (!folder.isDirectory()) {
            folder.mkdirs();
        }

        return new File(folder, id.replaceAll("[^A-Za-z0-9-]", "_")
                + ".img");
    }

    private Bitmap decode(File file) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);

            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return null;
            }

            int sample = 1;

            while (Math.max(bounds.outWidth, bounds.outHeight)
                    / sample > DECODE_SIDE) {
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

    private static void circle(ImageView image) {
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setOval(0, 0, view.getWidth(), view.getHeight());
            }
        });
        image.setClipToOutline(true);
    }
}
