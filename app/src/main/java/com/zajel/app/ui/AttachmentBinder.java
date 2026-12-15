package com.zajel.app.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.drawable.GradientDrawable;
import android.media.ExifInterface;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.VideoView;

import androidx.core.content.FileProvider;

import com.zajel.app.data.ChatRepository;
import com.zajel.app.domain.Attachment;

import java.io.File;
import java.util.Locale;

/**
 * Draws an attachment inside a chat bubble and opens it.
 * Images, videos and audio stay inside the app.
 */
public final class AttachmentBinder {

    private static final int THUMBNAIL_SIDE = 720;
    private static final int FULL_SIDE = 2048;

    private interface FileAction {
        void run(File file);
    }

    private final Activity activity;
    private final ChatRepository chats;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final LruCache<String, Bitmap> thumbnails =
            new LruCache<String, Bitmap>(
                    (int) (Runtime.getRuntime().maxMemory() / 8192)) {
                @Override
                protected int sizeOf(String key, Bitmap value) {
                    return value.getByteCount() / 1024;
                }
            };

    private Dialog viewer;
    private MediaPlayer player;
    private TextView playingView;
    private String playingLabel;
    private Runnable audioTicker;

    // Changes when playback must stop, so late downloads do not start.
    private int audioRequest;

    public AttachmentBinder(Activity activity, ChatRepository chats) {
        this.activity = activity;
        this.chats = chats;
    }

    public void bind(
            LinearLayout bubble,
            Attachment attachment,
            int textColor
    ) {
        String mime = mimeOf(attachment);

        if (mime.startsWith("image/")) {
            bindImage(bubble, attachment, textColor);
        } else if (mime.startsWith("video/")) {
            bindVideo(bubble, attachment);
        } else if (mime.startsWith("audio/")) {
            bindAudio(bubble, attachment, textColor);
        } else {
            bindFile(bubble, attachment, textColor);
        }
    }

    /** Stops audio. Call before rebuilding the list and in onStop(). */
    public void stopAudio() {
        audioRequest++;

        if (audioTicker != null) {
            handler.removeCallbacks(audioTicker);
            audioTicker = null;
        }

        if (player != null) {
            player.release();
            player = null;
        }

        if (playingView != null) {
            playingView.setText(playingLabel);
            playingView = null;
        }
    }

    /** Call from onDestroy(). */
    public void release() {
        stopAudio();

        if (viewer != null && viewer.isShowing()) {
            viewer.dismiss();
        }

        thumbnails.evictAll();
    }

    // ───────────── images ─────────────

    private void bindImage(
            LinearLayout bubble,
            Attachment attachment,
            int textColor
    ) {
        ImageView image = new ImageView(activity);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setBackgroundColor(Color.argb(60, 0, 0, 0));
        image.setContentDescription("صورة مرفقة");

        bubble.addView(image, new LinearLayout.LayoutParams(
                mediaWidth(), dp(220)));

        TextView note = label("جارٍ تحميل الصورة...", 12, textColor);
        bubble.addView(note);

        image.setOnClickListener(v -> loadThumbnail(
                attachment, image, note, true));

        loadThumbnail(attachment, image, note, false);
    }

    private void loadThumbnail(
            Attachment attachment,
            ImageView image,
            TextView note,
            boolean openAfter
    ) {
        String key = attachment.id + "|" + attachment.storagePath;
        Bitmap cached = thumbnails.get(key);

        if (cached != null) {
            image.setImageBitmap(cached);
            note.setVisibility(TextView.GONE);

            if (openAfter) {
                openImage(attachment);
            }

            return;
        }

        note.setVisibility(TextView.VISIBLE);
        note.setText("جارٍ تحميل الصورة...");

        chats.downloadAttachment(
                attachment,
                new ChatRepository.Callback<File>() {
                    @Override
                    public void success(File file) {
                        Bitmap bitmap = decode(file, THUMBNAIL_SIDE);

                        activity.runOnUiThread(() -> {
                            if (bitmap == null) {
                                note.setText("تعذر عرض هذه الصورة.");
                                image.setOnClickListener(v ->
                                        openExternally(file, attachment));
                                return;
                            }

                            thumbnails.put(key, bitmap);
                            image.setImageBitmap(bitmap);
                            note.setVisibility(TextView.GONE);
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        activity.runOnUiThread(() -> {
                            note.setText("تعذر التحميل. اضغط للمحاولة.");

                            if (openAfter) {
                                showFailure(error);
                            }
                        });
                    }
                });
    }

    private void openImage(Attachment attachment) {
        chats.downloadAttachment(
                attachment,
                new ChatRepository.Callback<File>() {
                    @Override
                    public void success(File file) {
                        Bitmap bitmap = decode(file, FULL_SIDE);

                        activity.runOnUiThread(() -> {
                            if (bitmap != null && isAlive()) {
                                showImage(bitmap);
                            }
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        activity.runOnUiThread(() -> showFailure(error));
                    }
                });
    }

    private void showImage(Bitmap bitmap) {
        ImageView image = new ImageView(activity);
        image.setImageBitmap(bitmap);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);

        ScaleGestureDetector zoom = new ScaleGestureDetector(
                activity,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScale(ScaleGestureDetector detector) {
                        float scale = Math.max(1f, Math.min(5f,
                                image.getScaleX()
                                        * detector.getScaleFactor()));

                        image.setScaleX(scale);
                        image.setScaleY(scale);

                        if (scale == 1f) {
                            image.setTranslationX(0);
                            image.setTranslationY(0);
                        }

                        return true;
                    }
                });

        FrameLayout root = new FrameLayout(activity);
        root.addView(image, new FrameLayout.LayoutParams(-1, -1));

        float[] last = new float[2];

        // The unscaled parent receives touches, so dragging stays smooth.
        root.setOnTouchListener((v, event) -> {
            zoom.onTouchEvent(event);

            if (event.getActionMasked() == MotionEvent.ACTION_MOVE
                    && event.getPointerCount() == 1
                    && !zoom.isInProgress()
                    && image.getScaleX() > 1f) {
                image.setTranslationX(image.getTranslationX()
                        + event.getX() - last[0]);
                image.setTranslationY(image.getTranslationY()
                        + event.getY() - last[1]);
            }

            last[0] = event.getX();
            last[1] = event.getY();
            return true;
        });

        showViewer(root);
    }

    // ───────────── video ─────────────

    private void bindVideo(LinearLayout bubble, Attachment attachment) {
        TextView tile = label("▶", 44, Color.WHITE);
        tile.setGravity(Gravity.CENTER);
        tile.setBackgroundColor(Color.rgb(30, 36, 44));
        tile.setContentDescription("تشغيل الفيديو");

        bubble.addView(tile, new LinearLayout.LayoutParams(
                mediaWidth(), dp(180)));

        tile.setOnClickListener(v -> {
            stopAudio();
            tile.setText("...");
            tile.setEnabled(false);

            fetch(attachment, file -> {
                tile.setText("▶");
                tile.setEnabled(true);

                if (file != null && isAlive()) {
                    showVideo(file, attachment);
                }
            });
        });
    }

    private void showVideo(File file, Attachment attachment) {
        FrameLayout root = new FrameLayout(activity);

        VideoView video = new VideoView(activity);
        root.addView(video, new FrameLayout.LayoutParams(
                -1, -1, Gravity.CENTER));

        LinearLayout controls = new LinearLayout(activity);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        controls.setLayoutDirection(LinearLayout.LAYOUT_DIRECTION_LTR);
        controls.setPadding(dp(8), dp(4), dp(8), dp(12));
        controls.setBackgroundColor(Color.argb(150, 0, 0, 0));

        TextView toggle = label("❚❚", 20, Color.WHITE);
        toggle.setPadding(dp(14), dp(10), dp(14), dp(10));
        controls.addView(toggle);

        SeekBar seek = new SeekBar(activity);
        controls.addView(seek, new LinearLayout.LayoutParams(0, -2, 1));

        root.addView(controls, new FrameLayout.LayoutParams(
                -1, -2, Gravity.BOTTOM));

        Runnable ticker = new Runnable() {
            @Override
            public void run() {
                seek.setProgress(video.getCurrentPosition());
                toggle.setText(video.isPlaying() ? "❚❚" : "▶");
                handler.postDelayed(this, 300);
            }
        };

        video.setOnPreparedListener(media -> {
            seek.setMax(video.getDuration());
            video.start();
        });

        video.setOnErrorListener((media, what, extra) -> {
            viewer.dismiss();
            openExternally(file, attachment);
            return true;
        });

        toggle.setOnClickListener(v -> {
            if (video.isPlaying()) {
                video.pause();
            } else {
                video.start();
            }
        });

        seek.setOnSeekBarChangeListener(
                new SeekBar.OnSeekBarChangeListener() {
                    @Override
                    public void onProgressChanged(
                            SeekBar bar, int value, boolean fromUser) {
                        if (fromUser) {
                            video.seekTo(value);
                        }
                    }

                    @Override
                    public void onStartTrackingTouch(SeekBar bar) { }

                    @Override
                    public void onStopTrackingTouch(SeekBar bar) { }
                });

        showViewer(root);

        viewer.setOnDismissListener(dialog -> {
            handler.removeCallbacks(ticker);
            video.stopPlayback();
        });

        video.setVideoURI(Uri.fromFile(file));
        handler.post(ticker);
    }

    // ───────────── audio ─────────────

    private void bindAudio(
            LinearLayout bubble,
            Attachment attachment,
            int textColor
    ) {
        String title = "▶  رسالة صوتية";

        TextView play = label(title, 15, textColor);
        play.setGravity(Gravity.CENTER_VERTICAL);
        play.setMinWidth(dp(200));
        play.setPadding(0, dp(10), 0, dp(10));
        bubble.addView(play);

        play.setOnClickListener(v -> {
            boolean wasPlaying = playingView == play;
            stopAudio();

            if (wasPlaying) {
                return;
            }

            int request = audioRequest;
            play.setText("جارٍ التحميل...");

            fetch(attachment, file -> {
                play.setText(title);

                if (file != null && request == audioRequest && isAlive()) {
                    startAudio(file, play, title, attachment);
                }
            });
        });
    }

    private void startAudio(
            File file,
            TextView view,
            String title,
            Attachment attachment
    ) {
        stopAudio();

        try {
            player = new MediaPlayer();
            player.setDataSource(file.getAbsolutePath());
            player.prepare();
            player.setOnCompletionListener(done -> stopAudio());
            player.start();

        } catch (Exception error) {
            stopAudio();
            openExternally(file, attachment);
            return;
        }

        playingView = view;
        playingLabel = title;

        audioTicker = new Runnable() {
            @Override
            public void run() {
                if (player == null) {
                    return;
                }

                view.setText("■  " + time(player.getCurrentPosition())
                        + " / " + time(player.getDuration()));
                handler.postDelayed(this, 300);
            }
        };

        handler.post(audioTicker);
    }

    // ───────────── other files ─────────────

    private void bindFile(
            LinearLayout bubble,
            Attachment attachment,
            int textColor
    ) {
        String name = attachment.name == null
                || attachment.name.trim().isEmpty()
                ? "ملف مرفق" : attachment.name;

        TextView view = label("📄  " + name, 14, textColor);
        view.setMaxWidth(mediaWidth());
        view.setPadding(0, dp(8), 0, dp(8));
        bubble.addView(view);

        view.setOnClickListener(v -> {
            view.setEnabled(false);
            view.setText("جارٍ التحميل...");

            fetch(attachment, file -> {
                view.setEnabled(true);
                view.setText("📄  " + name);

                if (file != null && isAlive()) {
                    openExternally(file, attachment);
                }
            });
        });
    }

    private void openExternally(File file, Attachment attachment) {
        try {
            Uri uri = FileProvider.getUriForFile(
                    activity,
                    activity.getPackageName() + ".fileprovider",
                    file);

            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, mimeOf(attachment));
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivity(intent);

        } catch (Exception error) {
            showMessage("لا يوجد تطبيق على الجهاز يفتح هذا الملف.");
        }
    }

    // ───────────── helpers ─────────────

    /** Downloads, then runs the action on the UI thread (null on failure). */
    private void fetch(Attachment attachment, FileAction action) {
        chats.downloadAttachment(
                attachment,
                new ChatRepository.Callback<File>() {
                    @Override
                    public void success(File file) {
                        activity.runOnUiThread(() -> action.run(file));
                    }

                    @Override
                    public void error(Exception error) {
                        activity.runOnUiThread(() -> {
                            action.run(null);
                            showFailure(error);
                        });
                    }
                });
    }

    private void showViewer(FrameLayout root) {
        if (viewer != null && viewer.isShowing()) {
            viewer.dismiss();
        }

        root.setBackgroundColor(Color.BLACK);

        TextView close = label("✕", 24, Color.WHITE);
        close.setGravity(Gravity.CENTER);
        close.setContentDescription("إغلاق");

        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(Color.argb(150, 0, 0, 0));
        close.setBackground(circle);

        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                dp(48), dp(48), Gravity.TOP | Gravity.LEFT);
        params.setMargins(dp(12), dp(24), 0, 0);
        root.addView(close, params);

        viewer = new Dialog(
                activity,
                android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        viewer.setContentView(root);

        Dialog current = viewer;
        close.setOnClickListener(v -> current.dismiss());
        viewer.show();
    }

    private Bitmap decode(File file, int maxSide) {
        try {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), options);

            int sample = 1;

            while (Math.max(options.outWidth, options.outHeight)
                    / sample > maxSide) {
                sample *= 2;
            }

            options.inJustDecodeBounds = false;
            options.inSampleSize = sample;

            Bitmap bitmap = BitmapFactory.decodeFile(
                    file.getAbsolutePath(), options);

            if (bitmap == null) {
                return null;
            }

            // Camera photos store their rotation in EXIF.
            int orientation = new ExifInterface(file.getAbsolutePath())
                    .getAttributeInt(ExifInterface.TAG_ORIENTATION, 1);

            int degrees = orientation == ExifInterface.ORIENTATION_ROTATE_90
                    ? 90
                    : orientation == ExifInterface.ORIENTATION_ROTATE_180
                    ? 180
                    : orientation == ExifInterface.ORIENTATION_ROTATE_270
                    ? 270 : 0;

            if (degrees == 0) {
                return bitmap;
            }

            Matrix matrix = new Matrix();
            matrix.postRotate(degrees);

            return Bitmap.createBitmap(
                    bitmap, 0, 0,
                    bitmap.getWidth(), bitmap.getHeight(),
                    matrix, true);

        } catch (Exception | OutOfMemoryError error) {
            return null;
        }
    }

    private void showFailure(Exception error) {
        String code = error == null || error.getMessage() == null
                ? "unknown_error" : error.getMessage();

        String reason = code.contains("_401")
                ? "انتهت جلسة الدخول. سجّل الخروج ثم الدخول مجددًا."
                : code.contains("media_not_found")
                ? "الملف غير متاح أو انتهت مدته (30 يومًا)."
                : "تعذر تحميل الملف. تحقق من الاتصال وحاول مجددًا.";

        showMessage(reason + "\n\nالرمز التقني:\n" + code);
    }

    private void showMessage(String message) {
        if (isAlive()) {
            new AlertDialog.Builder(activity)
                    .setMessage(message)
                    .setPositiveButton("حسنًا", null)
                                  .show();
        }
    }

    private boolean isAlive() {
        return !activity.isFinishing() && !activity.isDestroyed();
    }

    private String mimeOf(Attachment attachment) {
        return attachment.mimeType == null
                || attachment.mimeType.trim().isEmpty()
                ? "application/octet-stream"
                : attachment.mimeType.trim().toLowerCase(Locale.ROOT);
    }

    private TextView label(String value, float size, int color) {
        TextView view = new TextView(activity);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        return view;
    }

    private String time(int millis) {
        int seconds = millis / 1000;
        return String.format(Locale.US, "%d:%02d",
                seconds / 60, seconds % 60);
    }

    private int mediaWidth() {
        return (int) (activity.getResources()
                .getDisplayMetrics().widthPixels * 0.66f);
    }

    private int dp(float value) {
        return (int) (value * activity.getResources()
                .getDisplayMetrics().density + 0.5f);
    }
}
