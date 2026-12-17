package com.zajel.app;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.zajel.app.core.AppContainer;
import com.zajel.app.data.CallRepository;
import com.zajel.app.domain.CallInfo;
import com.zajel.app.domain.CallSignal;
import com.zajel.app.domain.UserSession;
import com.zajel.app.ui.ChatIcons;

import org.json.JSONObject;
import org.webrtc.AudioSource;
import org.webrtc.AudioTrack;
import org.webrtc.Camera2Enumerator;
import org.webrtc.CameraEnumerator;
import org.webrtc.CameraVideoCapturer;
import org.webrtc.DataChannel;
import org.webrtc.DefaultVideoDecoderFactory;
import org.webrtc.DefaultVideoEncoderFactory;
import org.webrtc.EglBase;
import org.webrtc.IceCandidate;
import org.webrtc.MediaConstraints;
import org.webrtc.MediaStream;
import org.webrtc.MediaStreamTrack;
import org.webrtc.PeerConnection;
import org.webrtc.PeerConnectionFactory;
import org.webrtc.RendererCommon;
import org.webrtc.RtpTransceiver;
import org.webrtc.SdpObserver;
import org.webrtc.SessionDescription;
import org.webrtc.SurfaceTextureHelper;
import org.webrtc.SurfaceViewRenderer;
import org.webrtc.VideoSource;
import org.webrtc.VideoTrack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * شاشة المكالمة الصوتية والفيديو (محادثة مباشرة).
 * الصوت والصورة يمران peer-to-peer عبر WebRTC، وتمر الإشارات عبر
 * SupabaseCallRepository.
 */
public final class CallActivity extends BaseActivity {

    public static final String EXTRA_CONVERSATION_ID =
            "com.zajel.app.call.CONVERSATION_ID";
    public static final String EXTRA_TITLE = "com.zajel.app.call.TITLE";
    public static final String EXTRA_VIDEO = "com.zajel.app.call.VIDEO";

    // فارغ في المكالمة الصادرة، ومعبّأ في المكالمة الواردة.
    public static final String EXTRA_CALL_ID = "com.zajel.app.call.CALL_ID";

    private static final int REQUEST_PERMISSIONS = 7501;
    private static final long POLL_MS = 700;
    private static final long RING_TIMEOUT_MS = 45_000;

    private static final int BG = Color.rgb(15, 23, 32);
    private static final int GLASS = 0x33FFFFFF;
    private static final int RED = Color.rgb(229, 72, 77);
    private static final int GREEN = Color.rgb(43, 182, 115);

    private final Handler handler = new Handler(Looper.getMainLooper());

    private AppContainer container;
    private CallRepository calls;

    private String conversationId;
    private String title;
    private String callId = "";
    private String userId;
    private boolean video;
    private boolean incoming;
    private CallInfo call;

    private boolean mediaReady;
    private boolean finished;
    private boolean connected;
    private boolean remoteDescriptionSet;
    private boolean micMuted;
    private boolean cameraOff;
    private boolean speakerOn;
    private boolean frontCamera = true;

    private long lastSignalId;
    private int pollTick;
    private long ringStartedAt;
    private long connectedAt;
    private int savedAudioMode = AudioManager.MODE_NORMAL;

    private Runnable afterPermissions;

    private final List<IceCandidate> pendingCandidates = new ArrayList<>();

    // WebRTC
    private EglBase egl;
    private PeerConnectionFactory factory;
    private PeerConnection peer;
    private AudioSource audioSource;
    private AudioTrack audioTrack;
    private VideoSource videoSource;
    private VideoTrack videoTrack;
    private CameraVideoCapturer capturer;
    private SurfaceTextureHelper textureHelper;
    private AudioManager audioManager;

    // الواجهة
    private SurfaceViewRenderer remoteView;
    private SurfaceViewRenderer localView;
    private LinearLayout infoBlock;
    private TextView statusText;
    private LinearLayout controls;
    private ImageButton muteButton;
    private ImageButton cameraButton;
    private ImageButton flipButton;
    private ImageButton speakerButton;
    private ImageButton endButton;
    private ImageButton answerButton;

    public static Intent outgoing(
            Context context,
            String conversationId,
            String title,
            boolean video) {

        return new Intent(context, CallActivity.class)
                .putExtra(EXTRA_CONVERSATION_ID, conversationId)
                .putExtra(EXTRA_TITLE, title)
                .putExtra(EXTRA_VIDEO, video);
    }

    public static Intent incoming(
            Context context,
            CallInfo call,
            String title) {

        return new Intent(context, CallActivity.class)
                .putExtra(EXTRA_CONVERSATION_ID, call.conversationId)
                .putExtra(EXTRA_TITLE, title)
                .putExtra(EXTRA_VIDEO, call.isVideo())
                .putExtra(EXTRA_CALL_ID, call.id);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        getWindow().addFlags(
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        container = ((ZajelApplication) getApplication()).container();
        calls = container.calls;

        UserSession session = container.auth.current();

        if (session == null) {
            finish();
            return;
        }

        userId = session.userId;
        conversationId = getIntent().getStringExtra(EXTRA_CONVERSATION_ID);
        title = getIntent().getStringExtra(EXTRA_TITLE);
        video = getIntent().getBooleanExtra(EXTRA_VIDEO, false);

        String extraCallId = getIntent().getStringExtra(EXTRA_CALL_ID);
        incoming = extraCallId != null && !extraCallId.trim().isEmpty();

        if (incoming) {
            callId = extraCallId.trim();
        }

        if (conversationId == null || conversationId.trim().isEmpty()) {
            finish();
            return;
        }

        if (title == null || title.trim().isEmpty()) {
            title = getString(R.string.call_voice);
        }

        audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);

        buildScreen();

        if (incoming) {
            // نراقب حالة المكالمة لنعرف إن ألغاها المتصل قبل الرد.
            setStatus(getString(video
                    ? R.string.call_incoming_video
                    : R.string.call_incoming_voice));
            showControls(true);
            scheduleTick();
        } else {
            showControls(false);
            ensurePermissions(this::beginOutgoing);
        }
    }

    @Override
    protected void onDestroy() {
        finished = true;
        handler.removeCallbacksAndMessages(null);
        releaseMedia();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        hangUp("hangup", R.string.call_ended);
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode,
            String[] permissions,
            int[] results) {

        super.onRequestPermissionsResult(requestCode, permissions, results);

        if (requestCode != REQUEST_PERMISSIONS) {
            return;
        }

        boolean granted = results.length > 0;

        for (int result : results) {
            if (result != PackageManager.PERMISSION_GRANTED) {
                granted = false;
            }
        }

        Runnable next = afterPermissions;
        afterPermissions = null;

        if (granted && next != null) {
            next.run();
            return;
        }

        Toast.makeText(
                this,
                video
                        ? R.string.call_permission_camera
                        : R.string.call_permission_audio,
                Toast.LENGTH_LONG).show();

        if (!incoming) {
            finish();
        }
    }

    private boolean hasPermission(String permission) {
        return checkSelfPermission(permission)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void ensurePermissions(Runnable next) {
        List<String> missing = new ArrayList<>();

        if (!hasPermission(Manifest.permission.RECORD_AUDIO)) {
            missing.add(Manifest.permission.RECORD_AUDIO);
        }

        if (video && !hasPermission(Manifest.permission.CAMERA)) {
            missing.add(Manifest.permission.CAMERA);
        }

        if (missing.isEmpty()) {
            next.run();
            return;
        }

        afterPermissions = next;
        requestPermissions(
                missing.toArray(new String[0]),
                REQUEST_PERMISSIONS);
    }

    // ───────────────────────── الواجهة ─────────────────────────

    private void buildScreen() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        egl = EglBase.create();

        remoteView = new SurfaceViewRenderer(this);
        remoteView.init(egl.getEglBaseContext(), null);
        remoteView.setScalingType(
                RendererCommon.ScalingType.SCALE_ASPECT_FILL);
        remoteView.setEnableHardwareScaler(true);
        remoteView.setVisibility(View.GONE);
        root.addView(remoteView, new FrameLayout.LayoutParams(-1, -1));

        localView = new SurfaceViewRenderer(this);
        localView.init(egl.getEglBaseContext(), null);
        localView.setScalingType(
                RendererCommon.ScalingType.SCALE_ASPECT_FILL);
        localView.setMirror(true);
        localView.setZOrderMediaOverlay(true);
        localView.setVisibility(View.GONE);

        FrameLayout.LayoutParams localParams =
                new FrameLayout.LayoutParams(dp(110), dp(160));
        localParams.gravity = Gravity.TOP | Gravity.END;
        localParams.topMargin = dp(48);
        localParams.setMarginEnd(dp(16));
        root.addView(localView, localParams);

        infoBlock = new LinearLayout(this);
        infoBlock.setOrientation(LinearLayout.VERTICAL);
        infoBlock.setGravity(Gravity.CENTER_HORIZONTAL);

        TextView avatar = new TextView(this);
        avatar.setText(initialOf(title));
        avatar.setTextSize(38);
        avatar.setTextColor(Color.WHITE);
        avatar.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        avatar.setGravity(Gravity.CENTER);
        GradientDrawable avatarBg = new GradientDrawable();
        avatarBg.setShape(GradientDrawable.OVAL);
        avatarBg.setColor(getColor(R.color.zajel_accent));
        avatar.setBackground(avatarBg);
        infoBlock.addView(avatar, new LinearLayout.LayoutParams(
                dp(104), dp(104)));

        TextView name = new TextView(this);
        name.setText(title);
        name.setTextSize(24);
        name.setTextColor(Color.WHITE);
        name.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        name.setGravity(Gravity.CENTER);
        name.setSingleLine(true);
        name.setPadding(dp(24), dp(16), dp(24), dp(4));
        infoBlock.addView(name);

        statusText = new TextView(this);
        statusText.setTextSize(15);
        statusText.setTextColor(Color.argb(200, 255, 255, 255));
        statusText.setGravity(Gravity.CENTER);
        infoBlock.addView(statusText);

        FrameLayout.LayoutParams infoParams = new FrameLayout.LayoutParams(
                -1, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        infoParams.topMargin = dp(120);
        root.addView(infoBlock, infoParams);

        controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER);

        speakerButton = ChatIcons.filled(
                this, R.drawable.ic_volume_up,
                getString(R.string.call_speaker), Color.WHITE, GLASS);
        speakerButton.setOnClickListener(v -> toggleSpeaker());

        cameraButton = ChatIcons.filled(
                this, R.drawable.ic_videocam,
                getString(R.string.call_camera_off), Color.WHITE, GLASS);
        cameraButton.setOnClickListener(v -> toggleCamera());

        flipButton = ChatIcons.filled(
                this, R.drawable.ic_flip_camera,
                getString(R.string.call_flip_camera), Color.WHITE, GLASS);
        flipButton.setOnClickListener(v -> flipCamera());

        muteButton = ChatIcons.filled(
                this, R.drawable.ic_mic,
                getString(R.string.call_mute), Color.WHITE, GLASS);
        muteButton.setOnClickListener(v -> toggleMute());

        endButton = ChatIcons.filled(
                this, R.drawable.ic_call_end,
                getString(R.string.call_end), Color.WHITE, RED);
        endButton.setOnClickListener(
                v -> hangUp("hangup", R.string.call_ended));

        answerButton = ChatIcons.filled(
                this, R.drawable.ic_call,
                getString(R.string.call_answer), Color.WHITE, GREEN);
        answerButton.setOnClickListener(v -> answerIncoming());

        FrameLayout.LayoutParams controlParams = new FrameLayout.LayoutParams(
                -1, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        controlParams.bottomMargin = dp(48);
        root.addView(controls, controlParams);

        setContentView(root);
    }

    /** ringingIncoming: شاشة الرد (رفض + ردّ)، وإلا أزرار المكالمة الجارية. */
    private void showControls(boolean ringingIncoming) {
        controls.removeAllViews();

        if (ringingIncoming) {
            endButton.setContentDescription(getString(R.string.call_decline));
            controls.addView(endButton, ChatIcons.box(this, 64, 28));
            controls.addView(answerButton, ChatIcons.box(this, 64, 28));
            return;
        }

        endButton.setContentDescription(getString(R.string.call_end));
        controls.addView(speakerButton, ChatIcons.box(this, 56, 12));

        if (video) {
            controls.addView(cameraButton, ChatIcons.box(this, 56, 12));
            controls.addView(flipButton, ChatIcons.box(this, 56, 12));
        }

        controls.addView(muteButton, ChatIcons.box(this, 56, 12));
        controls.addView(endButton, ChatIcons.box(this, 56, 12));
        styleToggle(speakerButton, speakerOn);
    }

    private void setStatus(String text) {
        if (statusText != null) {
            statusText.setText(text);
        }
    }

    private static String initialOf(String value) {
        if (value == null || value.trim().isEmpty()) {
            return "?";
        }

        String trimmed = value.trim();
        return new String(Character.toChars(trimmed.codePointAt(0)))
                .toUpperCase(Locale.ROOT);
    }

    private int dp(float value) {
        return ChatIcons.dp(this, value);
  }
  
    // ───────────────────────── تدفق المكالمة ─────────────────────────

    private void beginOutgoing() {
        setStatus(getString(R.string.call_ringing));

        calls.start(
                conversationId,
                video ? CallInfo.TYPE_VIDEO : CallInfo.TYPE_VOICE,
                new CallRepository.Callback<CallInfo>() {
                    @Override
                    public void success(CallInfo info) {
                        runOnUiThread(() -> onCallCreated(info));
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> fail(message(error)));
                    }
                });
    }

    private void onCallCreated(CallInfo info) {
        if (finished) {
            // أنهى المستخدم المكالمة قبل أن يرد الخادم.
            calls.end(info.id, "hangup", noop());
            return;
        }

        call = info;
        callId = info.id;
        ringStartedAt = System.currentTimeMillis();

        if (!prepareConnection()) {
            return;
        }

        createOffer();
        scheduleTick();
    }

    private void answerIncoming() {
        ensurePermissions(() -> {
            answerButton.setEnabled(false);
            setStatus(getString(R.string.call_connecting));

            calls.answer(callId, new CallRepository.Callback<CallInfo>() {
                @Override
                public void success(CallInfo info) {
                    runOnUiThread(() -> onAnswered(info));
                }

                @Override
                public void error(Exception error) {
                    runOnUiThread(() -> fail(message(error)));
                }
            });
        });
    }

    private void onAnswered(CallInfo info) {
        if (finished) {
            return;
        }

        call = info;
        showControls(false);

        // العرض (offer) يصل عبر استعلام الإشارات.
        prepareConnection();
    }

    /** يجهّز الميديا والاتصال النظير. false إذا فشل. */
    private boolean prepareConnection() {
        try {
            setupMedia();
            createPeer();
            mediaReady = peer != null;
        } catch (Exception error) {
            fail(getString(R.string.call_failed));
            return false;
        }

        if (!mediaReady) {
            fail(getString(R.string.call_failed));
            return false;
        }

        return true;
    }

    private void setupMedia() {
        PeerConnectionFactory.initialize(
                PeerConnectionFactory.InitializationOptions
                        .builder(getApplicationContext())
                        .createInitializationOptions());

        factory = PeerConnectionFactory.builder()
                .setVideoEncoderFactory(new DefaultVideoEncoderFactory(
                        egl.getEglBaseContext(), true, true))
                .setVideoDecoderFactory(new DefaultVideoDecoderFactory(
                        egl.getEglBaseContext()))
                .createPeerConnectionFactory();

        audioSource = factory.createAudioSource(new MediaConstraints());
        audioTrack = factory.createAudioTrack("zagl-audio", audioSource);

        if (video) {
            startCamera();
        }

        savedAudioMode = audioManager.getMode();
        audioManager.setMode(AudioManager.MODE_IN_COMMUNICATION);
        audioConfigured = true;
        speakerOn = video;
        audioManager.setSpeakerphoneOn(speakerOn);
        styleToggle(speakerButton, speakerOn);
    }

    private void startCamera() {
        CameraEnumerator enumerator = new Camera2Enumerator(this);

        capturer = findCapturer(enumerator, true);

        if (capturer == null) {
            capturer = findCapturer(enumerator, false);
            frontCamera = false;
        }

        if (capturer == null) {
            Toast.makeText(
                    this,
                    R.string.call_permission_camera,
                    Toast.LENGTH_LONG).show();
            return;
        }

        textureHelper = SurfaceTextureHelper.create(
                "zagl-capture", egl.getEglBaseContext());

        videoSource = factory.createVideoSource(false);
        capturer.initialize(
                textureHelper, this, videoSource.getCapturerObserver());
        capturer.startCapture(960, 540, 30);

        videoTrack = factory.createVideoTrack("zagl-video", videoSource);
        videoTrack.addSink(localView);
        localView.setMirror(frontCamera);
        localView.setVisibility(View.VISIBLE);
    }

    private CameraVideoCapturer findCapturer(
            CameraEnumerator enumerator,
            boolean front) {

        for (String device : enumerator.getDeviceNames()) {
            if (enumerator.isFrontFacing(device) == front) {
                CameraVideoCapturer found =
                        enumerator.createCapturer(device, null);

                if (found != null) {
                    return found;
                }
            }
        }

        return null;
    }

    private void createPeer() {
        List<PeerConnection.IceServer> servers = new ArrayList<>();

        servers.add(PeerConnection.IceServer
                .builder("stun:stun.l.google.com:19302")
                .createIceServer());
        servers.add(PeerConnection.IceServer
                .builder("stun:stun1.l.google.com:19302")
                .createIceServer());

        PeerConnection.RTCConfiguration config =
                new PeerConnection.RTCConfiguration(servers);
        config.sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN;

        peer = factory.createPeerConnection(config, peerObserver);

        if (peer == null) {
            return;
        }

        List<String> streamIds = Collections.singletonList("zagl-stream");

        peer.addTrack(audioTrack, streamIds);

        if (videoTrack != null) {
            peer.addTrack(videoTrack, streamIds);
        }
    }

    private final PeerConnection.Observer peerObserver =
            new PeerConnection.Observer() {

                @Override
                public void onIceCandidate(IceCandidate candidate) {
                    sendCandidate(candidate);
                }

                @Override
                public void onConnectionChange(
                        PeerConnection.PeerConnectionState state) {

                    if (state == PeerConnection.PeerConnectionState.CONNECTED) {
                        runOnUiThread(() -> onConnected());
                    } else if (state
                            == PeerConnection.PeerConnectionState.FAILED) {
                        runOnUiThread(() -> fail(
                                getString(R.string.call_failed)));
                    }
                }

                @Override
                public void onTrack(RtpTransceiver transceiver) {
                    MediaStreamTrack track =
                            transceiver.getReceiver().track();

                    if (track instanceof VideoTrack) {
                        runOnUiThread(() -> showRemoteVideo(
                                (VideoTrack) track));
                    }
                }

                @Override
                public void onSignalingChange(
                        PeerConnection.SignalingState state) { }

                @Override
                public void onIceConnectionChange(
                        PeerConnection.IceConnectionState state) { }

                @Override
                public void onIceConnectionReceivingChange(boolean value) { }

                @Override
                public void onIceGatheringChange(
                        PeerConnection.IceGatheringState state) { }

                @Override
                public void onIceCandidatesRemoved(
                        IceCandidate[] candidates) { }

                @Override
                public void onAddStream(MediaStream stream) { }

                @Override
                public void onRemoveStream(MediaStream stream) { }

                @Override
                public void onDataChannel(DataChannel channel) { }

                @Override
                public void onRenegotiationNeeded() { }
            };

    private void showRemoteVideo(VideoTrack track) {
        if (finished) {
            return;
        }

        track.addSink(remoteView);
        remoteView.setVisibility(View.VISIBLE);
        infoBlock.setVisibility(View.GONE);
    }

    private void onConnected() {
        if (finished || connected) {
            return;
        }

        connected = true;
        connectedAt = System.currentTimeMillis();
        handler.post(timerTick);
    }

    private final Runnable timerTick = new Runnable() {
        @Override
        public void run() {
            if (finished || !connected) {
                return;
            }

            long seconds = (System.currentTimeMillis() - connectedAt) / 1000;

            setStatus(String.format(
                    Locale.US, "%02d:%02d", seconds / 60, seconds % 60));

            handler.postDelayed(this, 1000);
        }
    };
  
    // ───────────────────────── الإشارات ─────────────────────────

    private boolean polling;
    private boolean audioConfigured;

    private final Runnable tick = this::onTick;

    private void createOffer() {
        PeerConnection pc = peer;

        if (pc == null) {
            return;
        }

        pc.createOffer(new SdpAdapter() {
            @Override
            public void onCreateSuccess(SessionDescription sdp) {
                PeerConnection current = peer;

                if (current == null) {
                    return;
                }

                current.setLocalDescription(new SdpAdapter() {
                    @Override
                    public void onSetSuccess() {
                        sendSdp(CallSignal.OFFER, sdp);
                    }
                }, sdp);
            }
        }, new MediaConstraints());
    }

    private void createAnswer() {
        PeerConnection pc = peer;

        if (pc == null) {
            return;
        }

        pc.createAnswer(new SdpAdapter() {
            @Override
            public void onCreateSuccess(SessionDescription sdp) {
                PeerConnection current = peer;

                if (current == null) {
                    return;
                }

                current.setLocalDescription(new SdpAdapter() {
                    @Override
                    public void onSetSuccess() {
                        sendSdp(CallSignal.ANSWER, sdp);
                    }
                }, sdp);
            }
        }, new MediaConstraints());
    }

    private void sendSdp(String type, SessionDescription sdp) {
        try {
            JSONObject json = new JSONObject()
                    .put("type", sdp.type.canonicalForm())
                    .put("sdp", sdp.description);

            calls.sendSignal(callId, type, json.toString(), noop());
        } catch (Exception ignored) {
            // يفشل الاتصال لاحقًا بمهلة الرنين إن لم تصل الإشارة.
        }
    }

    private void sendCandidate(IceCandidate candidate) {
        if (callId.isEmpty()) {
            return;
        }

        try {
            JSONObject json = new JSONObject()
                    .put("sdpMid", candidate.sdpMid)
                    .put("sdpMLineIndex", candidate.sdpMLineIndex)
                    .put("candidate", candidate.sdp);

            calls.sendSignal(
                    callId, CallSignal.CANDIDATE, json.toString(), noop());
        } catch (Exception ignored) {
            // ICE candidates كثيرة، وفقد واحد منها لا يوقف المكالمة.
        }
    }

    private void onTick() {
        if (finished) {
            return;
        }

        pollTick++;

        if (mediaReady) {
            pollSignals();
        }

        if (!callId.isEmpty() && (!mediaReady || pollTick % 3 == 0)) {
            refreshStatus();
        }

        if (!incoming
                && !connected
                && ringStartedAt > 0
                && System.currentTimeMillis() - ringStartedAt
                        > RING_TIMEOUT_MS) {
            hangUp("timeout", R.string.call_missed);
            return;
        }

        scheduleTick();
    }

    private void scheduleTick() {
        handler.removeCallbacks(tick);
        handler.postDelayed(tick, POLL_MS);
    }

    private void pollSignals() {
        if (polling || callId.isEmpty()) {
            return;
        }

        polling = true;

        calls.signalsAfter(
                callId,
                lastSignalId,
                new CallRepository.Callback<List<CallSignal>>() {
                    @Override
                    public void success(List<CallSignal> signals) {
                        runOnUiThread(() -> {
                            polling = false;
                            handleSignals(signals);
                        });
                    }

                    @Override
                    public void error(Exception error) {
                        runOnUiThread(() -> polling = false);
                    }
                });
    }

    private void refreshStatus() {
        calls.get(callId, new CallRepository.Callback<CallInfo>() {
            @Override
            public void success(CallInfo info) {
                runOnUiThread(() -> onStatus(info));
            }

            @Override
            public void error(Exception error) { }
        });
    }

    private void onStatus(CallInfo info) {
        if (finished) {
            return;
        }

        call = info;

        if (info.isFinished()) {
            closeCall(finishedMessage(info));
            return;
        }

        if (!incoming && info.isActive() && !connected) {
            setStatus(getString(R.string.call_connecting));
        }
    }

    private String finishedMessage(CallInfo info) {
        switch (info.status) {
            case CallInfo.STATUS_REJECTED:
                return getString(R.string.call_rejected);
            case CallInfo.STATUS_MISSED:
                return getString(R.string.call_missed);
            case CallInfo.STATUS_CANCELLED:
                return getString(R.string.call_cancelled);
            default:
                return getString(R.string.call_ended);
        }
    }

    private void handleSignals(List<CallSignal> signals) {
        for (CallSignal signal : signals) {
            if (signal.id > lastSignalId) {
                lastSignalId = signal.id;
            }

            if (finished || peer == null) {
                return;
            }

            switch (signal.type) {
                case CallSignal.OFFER:
                    onRemoteOffer(signal.payload);
                    break;
                case CallSignal.ANSWER:
                    onRemoteAnswer(signal.payload);
                    break;
                case CallSignal.CANDIDATE:
                    onRemoteCandidate(signal.payload);
                    break;
                default:
                    break;
            }
        }
    }

    private void onRemoteOffer(String payload) {
        if (!incoming || remoteDescriptionSet) {
            return;
        }

        SessionDescription offer =
                parseSdp(SessionDescription.Type.OFFER, payload);

        if (offer == null) {
            return;
        }

        peer.setRemoteDescription(new SdpAdapter() {
            @Override
            public void onSetSuccess() {
                runOnUiThread(() -> {
                    remoteDescriptionSet = true;
                    drainCandidates();
                    createAnswer();
                });
            }
        }, offer);
    }

    private void onRemoteAnswer(String payload) {
        if (incoming || remoteDescriptionSet) {
            return;
        }

        SessionDescription answer =
                parseSdp(SessionDescription.Type.ANSWER, payload);

        if (answer == null) {
            return;
        }

        peer.setRemoteDescription(new SdpAdapter() {
            @Override
            public void onSetSuccess() {
                runOnUiThread(() -> {
                    remoteDescriptionSet = true;
                    drainCandidates();

                    if (!connected) {
                        setStatus(getString(R.string.call_connecting));
                    }
                });
            }
        }, answer);
    }

    private void onRemoteCandidate(String payload) {
        try {
            JSONObject json = new JSONObject(payload);

            IceCandidate candidate = new IceCandidate(
                    json.optString("sdpMid"),
                    json.optInt("sdpMLineIndex"),
                    json.getString("candidate"));

            if (remoteDescriptionSet && peer != null) {
                peer.addIceCandidate(candidate);
            } else {
                pendingCandidates.add(candidate);
            }
        } catch (Exception ignored) {
            // إشارة تالفة: نتجاهلها.
        }
    }

    private void drainCandidates() {
        if (peer != null) {
            for (IceCandidate candidate : pendingCandidates) {
                peer.addIceCandidate(candidate);
            }
        }

        pendingCandidates.clear();
    }

    private SessionDescription parseSdp(
            SessionDescription.Type type,
            String payload) {

        try {
            return new SessionDescription(
                    type, new JSONObject(payload).getString("sdp"));
        } catch (Exception error) {
            return null;
        }
    }

    // ───────────────────────── التحكم والإنهاء ─────────────────────────

    private void toggleMute() {
        if (audioTrack == null) {
            return;
        }

        micMuted = !micMuted;
        audioTrack.setEnabled(!micMuted);

        ChatIcons.swap(
                muteButton,
                micMuted ? R.drawable.ic_mic_off : R.drawable.ic_mic,
                getString(micMuted
                        ? R.string.call_unmute
                        : R.string.call_mute));
        styleToggle(muteButton, micMuted);
    }

    private void toggleCamera() {
        if (videoTrack == null) {
            return;
        }

        cameraOff = !cameraOff;
        videoTrack.setEnabled(!cameraOff);
        localView.setVisibility(cameraOff ? View.INVISIBLE : View.VISIBLE);

        ChatIcons.swap(
                cameraButton,
                cameraOff
                        ? R.drawable.ic_videocam_off
                        : R.drawable.ic_videocam,
                getString(cameraOff
                        ? R.string.call_camera_on
                        : R.string.call_camera_off));
        styleToggle(cameraButton, cameraOff);
    }

    private void flipCamera() {
        if (capturer == null) {
            return;
        }

        capturer.switchCamera(null);
        frontCamera = !frontCamera;
        localView.setMirror(frontCamera);
    }

    private void toggleSpeaker() {
        speakerOn = !speakerOn;
        audioManager.setSpeakerphoneOn(speakerOn);
        styleToggle(speakerButton, speakerOn);
    }

    /** مفعّل: خلفية بيضاء وأيقونة داكنة، وإلا زجاجي شفاف. */
    private void styleToggle(ImageButton button, boolean on) {
        button.setColorFilter(on ? BG : Color.WHITE);
        button.setBackground(ChatIcons.circle(on ? Color.WHITE : GLASS));
    }

    private void hangUp(String reason, int messageRes) {
        if (finished) {
            return;
        }

        if (!callId.isEmpty()) {
            calls.end(callId, reason, noop());
        }

        closeCall(getString(messageRes));
    }

    private void fail(String message) {
        if (finished) {
            return;
        }

        if (!callId.isEmpty()) {
            calls.end(callId, "error", noop());
        }

        closeCall(message);
    }

    private void closeCall(String message) {
        if (finished) {
            return;
        }

        finished = true;
        handler.removeCallbacksAndMessages(null);

        setStatus(message);
        controls.setVisibility(View.GONE);
        infoBlock.setVisibility(View.VISIBLE);

        releaseMedia();
        handler.postDelayed(this::finish, 1200);
    }

    private void releaseMedia() {
        if (capturer != null) {
            try {
                capturer.stopCapture();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }

            capturer.dispose();
            capturer = null;
        }

        if (peer != null) {
            peer.close();
            peer.dispose();
            peer = null;
        }

        if (videoTrack != null) {
            videoTrack.dispose();
            videoTrack = null;
        }

        if (videoSource != null) {
            videoSource.dispose();
            videoSource = null;
        }

        if (textureHelper != null) {
            textureHelper.dispose();
            textureHelper = null;
        }

        if (audioTrack != null) {
            audioTrack.dispose();
            audioTrack = null;
        }

        if (audioSource != null) {
            audioSource.dispose();
            audioSource = null;
        }

        if (factory != null) {
            factory.dispose();
            factory = null;
        }

        if (remoteView != null) {
            remoteView.release();
        }

        if (localView != null) {
            localView.release();
        }

        if (egl != null) {
            egl.release();
            egl = null;
        }

        if (audioConfigured && audioManager != null) {
            audioManager.setMode(savedAudioMode);
            audioManager.setSpeakerphoneOn(false);
            audioConfigured = false;
        }

        mediaReady = false;
    }

    /** رسالة عربية من الخادم إن وُجدت، وإلا رسالة عامة. */
    private String message(Exception error) {
        String text = error.getMessage();

        if (text != null && !text.isEmpty()) {
            int first = text.codePointAt(0);

            if (first >= 0x0600 && first <= 0x06FF) {
                return text;
            }
        }

        return getString(R.string.call_failed);
    }

    private <T> CallRepository.Callback<T> noop() {
        return new CallRepository.Callback<T>() {
            @Override
            public void success(T value) { }

            @Override
            public void error(Exception error) { }
        };
    }

    /** مراقب SDP بسلوك افتراضي: الفشل ينهي المكالمة برسالة. */
    private abstract class SdpAdapter implements SdpObserver {

        @Override
        public void onCreateSuccess(SessionDescription description) { }

        @Override
        public void onSetSuccess() { }

        @Override
        public void onCreateFailure(String error) {
            runOnUiThread(() -> fail(getString(R.string.call_failed)));
        }

        @Override
        public void onSetFailure(String error) {
            runOnUiThread(() -> fail(getString(R.string.call_failed)));
        }
    }
              }
