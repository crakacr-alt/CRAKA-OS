package io.craka.os.vision;

import android.Manifest;
import android.app.ActivityManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.provider.OpenableColumns;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import com.google.mediapipe.framework.image.BitmapImageBuilder;
import com.google.mediapipe.framework.image.MPImage;
import com.google.mediapipe.tasks.core.BaseOptions;
import com.google.mediapipe.tasks.vision.core.RunningMode;
import com.google.mediapipe.tasks.vision.objectdetector.ObjectDetector;
import java.io.File;
import java.io.ByteArrayOutputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public final class VisionActivity extends ComponentActivity {
    private enum Mode { OFF, SCAN, EDGE, ASK }
    private static final int DARK = 0xff0a1218;
    private static final int PANEL = 0xff142631;
    private static final int MINT = 0xff83f7b7;
    private static final int TEXT = 0xffe6f4f1;
    private static final int MUTED = 0xffabc8c0;
    private static final int LIMIT = 640;
    private static final String BUNDLED_DETECTOR = "efficientdet_lite0.tflite";
    private static final long MODEL_LIMIT = 128L * 1024 * 1024;
    private static final long STALE_MS = 1400L;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final AtomicBoolean frameBusy = new AtomicBoolean();
    private PreviewView preview;
    private VisionOverlay overlay;
    private TextView status;
    private TextView result;
    private Button scan;
    private Button edge;
    private Button stop;
    private Button model;
    private Button permissionAction;
    private Button readResult;
    private Button askMode;
    private Button askSubmit;
    private Button askModel;
    private EditText question;
    private ProcessCameraProvider provider;
    private Preview cameraPreview;
    private ObjectDetector detector;
    private boolean bundledDetector;
    private Mode mode = Mode.OFF;
    private Mode awaitingPermission = Mode.OFF;
    private Mode permissionRecovery = Mode.OFF;
    private boolean choosingModel;
    private boolean questionBusy;
    private boolean questionReady;
    private volatile boolean importCancelled;
    private LocalQuestion runningQuestion;
    private boolean foreground;
    private boolean importing;
    private volatile boolean destroyed;
    // Read by the bounded frame worker as well as the UI thread.
    private volatile int epoch;
    private long started;

    private final ActivityResultLauncher<String> cameraPermission =
        registerForActivityResult(new ActivityResultContracts.RequestPermission(), allowed -> {
            Mode requested = awaitingPermission;
            awaitingPermission = Mode.OFF;
            if (allowed && requested != Mode.OFF && foreground) startMode(requested);
            else if (allowed && requested != Mode.OFF) awaitingPermission = requested;
            else if (requested != Mode.OFF) {
                permissionRecovery = requested;
                showPermissionRecovery();
            }
        });

    private final ActivityResultLauncher<Intent> modelPicker =
        registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), answer -> {
            choosingModel = false;
            if (answer.getResultCode() == RESULT_OK && answer.getData() != null
                    && answer.getData().getData() != null) importDetector(answer.getData().getData());
            else {
                setStatus(R.string.vision_import_cancelled);
                updateControls();
            }
        });

    private final ActivityResultLauncher<Intent> askModelPicker =
        registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), answer -> {
            choosingModel = false;
            if (answer.getResultCode() == RESULT_OK && answer.getData() != null
                    && answer.getData().getData() != null) importQuestionModel(answer.getData().getData());
            else {
                setStatus(R.string.vision_import_cancelled);
                updateControls();
            }
        });

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setStatusBarColor(DARK);
        getWindow().setNavigationBarColor(DARK);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(DARK);
        root.setPadding(dp(12), dp(8), dp(12), dp(12));
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                Insets safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                view.setPadding(dp(12) + safe.left, dp(8) + safe.top, dp(12) + safe.right, dp(12) + safe.bottom);
            } else {
                view.setPadding(dp(12) + insets.getSystemWindowInsetLeft(), dp(8) + insets.getSystemWindowInsetTop(),
                    dp(12) + insets.getSystemWindowInsetRight(), dp(12) + insets.getSystemWindowInsetBottom());
            }
            return insets;
        });
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = label(R.string.vision_title, 20, MINT);
        title.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        Button close = button(R.string.vision_close, () -> finish());
        close.setMaxWidth(dp(156));
        header.addView(close, new LinearLayout.LayoutParams(-2, -2));
        root.addView(header, new LinearLayout.LayoutParams(-1, -2));
        status = label(R.string.vision_idle, 13, MINT);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        root.addView(status, new LinearLayout.LayoutParams(-1, -2));

        var config = getResources().getConfiguration();
        boolean wide = config.screenWidthDp >= 600 && config.screenWidthDp > config.screenHeightDp;
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        FrameLayout stage = new FrameLayout(this);
        stage.setBackgroundColor(Color.BLACK);
        preview = new PreviewView(this);
        preview.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);
        preview.setScaleType(PreviewView.ScaleType.FILL_CENTER);
        preview.setVisibility(View.INVISIBLE);
        overlay = new VisionOverlay(this);
        stage.addView(preview, new FrameLayout.LayoutParams(-1, -1));
        stage.addView(overlay, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams stageParams = wide
            ? new LinearLayout.LayoutParams(0, -1, 1)
            : new LinearLayout.LayoutParams(-1, 0, 1);
        stageParams.setMargins(0, dp(8), wide ? dp(8) : 0, dp(8));
        body.addView(stage, stageParams);

        ScrollView controlsScroll = new ScrollView(this);
        controlsScroll.setFillViewport(false);
        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.VERTICAL);
        controls.setPadding(dp(2), dp(2), dp(2), dp(8));
        controlsScroll.addView(controls, new ScrollView.LayoutParams(-1, -2));
        LinearLayout.LayoutParams controlsParams = wide
            ? new LinearLayout.LayoutParams(dp(Math.min(340, Math.max(220, config.screenWidthDp / 3))), -1)
            : new LinearLayout.LayoutParams(-1, 0, config.fontScale > 1.25f ? 1.35f : .85f);
        body.addView(controlsScroll, controlsParams);

        result = label(R.string.vision_no_results, 13, TEXT);
        result.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_NONE);
        controls.addView(result, new LinearLayout.LayoutParams(-1, -2));
        readResult = button(R.string.vision_read_result, () -> {
            if (result.getText().length() > 0) result.announceForAccessibility(result.getText());
        });
        controls.addView(readResult, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation((config.fontScale > 1.25f || (wide && config.screenWidthDp < 960)
            || config.screenWidthDp < 340) ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        scan = button(R.string.vision_scan, () -> startMode(Mode.SCAN));
        edge = button(R.string.vision_edges, () -> startMode(Mode.EDGE));
        stop = button(R.string.vision_stop, this::stopRequested);
        addButton(row, scan); addButton(row, edge); addButton(row, stop);
        controls.addView(row, new LinearLayout.LayoutParams(-1, -2));
        model = button(R.string.vision_model, this::requestModel);
        controls.addView(model, new LinearLayout.LayoutParams(-1, -2));
        askMode = button(R.string.vision_ask_mode, () -> startMode(Mode.ASK));
        controls.addView(askMode, new LinearLayout.LayoutParams(-1, -2));
        question = new EditText(this);
        question.setTextColor(TEXT);
        question.setHintTextColor(MUTED);
        question.setHint(R.string.vision_question_hint);
        question.setTextSize(15);
        question.setTypeface(Typeface.MONOSPACE);
        question.setMinHeight(dp(48));
        question.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
            | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        question.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        question.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        question.setSaveEnabled(false);
        question.setFilters(new InputFilter[]{new InputFilter.LengthFilter(QuestionPolicy.MAX_PROMPT)});
        question.setMinLines(2);
        question.setMaxLines(5);
        controls.addView(question, new LinearLayout.LayoutParams(-1, -2));
        askSubmit = button(R.string.vision_ask_submit, this::askFrame);
        controls.addView(askSubmit, new LinearLayout.LayoutParams(-1, -2));
        askModel = button(R.string.vision_ask_model, this::requestQuestionModel);
        controls.addView(askModel, new LinearLayout.LayoutParams(-1, -2));
        permissionAction = button(R.string.vision_permission_retry, this::recoverCameraPermission);
        permissionAction.setVisibility(View.GONE);
        controls.addView(permissionAction, new LinearLayout.LayoutParams(-1, -2));
        TextView notice = label(R.string.vision_privacy, 12, MUTED);
        controls.addView(notice, new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);
        root.requestApplyInsets();
        bundledDetector = findBundledDetector();
        worker.execute(this::cleanInterruptedImports);
        updateControls();
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private TextView label(int resource, int sp, int color) {
        TextView text = new TextView(this);
        text.setText(resource);
        text.setTextSize(sp);
        text.setTextColor(color);
        text.setTypeface(Typeface.MONOSPACE);
        return text;
    }

    private Button button(int resource, Runnable action) {
        Button b = new Button(this);
        b.setText(resource);
        b.setTextColor(TEXT);
        b.setTextSize(12);
        b.setTypeface(Typeface.MONOSPACE);
        b.setAllCaps(false);
        b.setMinHeight(dp(48));
        b.setMinimumHeight(dp(48));
        b.setMinimumWidth(dp(48));
        b.setSingleLine(false);
        b.setPadding(dp(10), dp(8), dp(10), dp(8));
        b.setBackgroundColor(PANEL);
        b.setOnClickListener(v -> action.run());
        return b;
    }

    private void addButton(LinearLayout row, Button button) {
        LinearLayout.LayoutParams params = row.getOrientation() == LinearLayout.VERTICAL
            ? new LinearLayout.LayoutParams(-1, -2)
            : new LinearLayout.LayoutParams(0, -2, 1);
        params.setMargins(dp(2), dp(8), dp(2), dp(4));
        row.addView(button, params);
    }

    private void setStatus(int text) {
        if (!destroyed && !TextUtils.equals(status.getText(), getText(text))) status.setText(text);
    }

    private void showResult(CharSequence text) {
        if (!destroyed && !TextUtils.equals(result.getText(), text)) result.setText(text);
    }

    private void showResult(int text) { showResult(getText(text)); }

    private void updateControls() {
        boolean available = !importing && !choosingModel && !questionBusy;
        scan.setEnabled(available && mode != Mode.SCAN);
        edge.setEnabled(available && mode != Mode.EDGE);
        stop.setEnabled(mode != Mode.OFF || questionBusy || importing);
        stop.setText(questionBusy || importing ? R.string.vision_cancel_work : R.string.vision_stop);
        model.setEnabled(available);
        askMode.setEnabled(available && mode != Mode.ASK);
        askSubmit.setEnabled(available && mode == Mode.ASK && questionReady);
        askModel.setEnabled(available);
        model.setText(modelFile().isFile() ? R.string.vision_model_installed :
            bundledDetector ? R.string.vision_model_bundled : R.string.vision_model);
        askModel.setText(questionModelFile().isFile() ? R.string.vision_ask_model_installed : R.string.vision_ask_model);
        question.setEnabled(!questionBusy && !importing);
        question.setVisibility(mode == Mode.ASK ? View.VISIBLE : View.GONE);
        askSubmit.setVisibility(mode == Mode.ASK ? View.VISIBLE : View.GONE);
        permissionAction.setVisibility(permissionRecovery == Mode.OFF ? View.GONE : View.VISIBLE);
        scan.setAlpha(scan.isEnabled() ? 1f : .45f);
        edge.setAlpha(edge.isEnabled() ? 1f : .45f);
        stop.setAlpha(stop.isEnabled() ? 1f : .45f);
        model.setAlpha(model.isEnabled() ? 1f : .45f);
        askMode.setAlpha(askMode.isEnabled() ? 1f : .45f);
        askSubmit.setAlpha(askSubmit.isEnabled() ? 1f : .45f);
        askModel.setAlpha(askModel.isEnabled() ? 1f : .45f);
    }

    @Override protected void onResume() {
        super.onResume();
        foreground = true;
        if (permissionRecovery != Mode.OFF) {
            if (cameraGranted()) {
                permissionRecovery = Mode.OFF;
                setStatus(R.string.vision_permission_granted);
                updateControls();
            } else showPermissionRecovery();
        }
        if (awaitingPermission != Mode.OFF
                && ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            Mode requested = awaitingPermission;
            awaitingPermission = Mode.OFF;
            startMode(requested);
        }
    }

    @Override protected void onPause() {
        foreground = false;
        if (runningQuestion != null) runningQuestion.cancel();
        if (importing) importCancelled = true;
        question.setText("");
        stopMode(R.string.vision_idle);
        super.onPause();
    }

    @Override protected void onDestroy() {
        destroyed = true;
        ui.removeCallbacksAndMessages(null);
        worker.shutdown();
        super.onDestroy();
    }

    private boolean findBundledDetector() {
        try {
            String[] assets = getAssets().list("");
            if (assets != null) for (String name : assets) if (BUNDLED_DETECTOR.equals(name)) return true;
        } catch (java.io.IOException ignored) { }
        return false;
    }

    private File modelFile() { return new File(getFilesDir(), "detector.tflite"); }
    private File questionModelFile() { return new File(getFilesDir(), "question.litertlm"); }

    private boolean cameraGranted() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean requestedCamera() {
        return getSharedPreferences("vision-permissions", MODE_PRIVATE).getBoolean("camera-requested", false);
    }

    private void askCameraPermission(Mode requested) {
        permissionRecovery = Mode.OFF;
        awaitingPermission = requested;
        getSharedPreferences("vision-permissions", MODE_PRIVATE).edit().putBoolean("camera-requested", true).apply();
        updateControls();
        cameraPermission.launch(Manifest.permission.CAMERA);
    }

    private void showPermissionRecovery() {
        if (destroyed || permissionRecovery == Mode.OFF) return;
        boolean rationale = shouldShowRequestPermissionRationale(Manifest.permission.CAMERA);
        boolean settings = PermissionRecovery.action(requestedCamera(), rationale) == PermissionRecovery.Action.SETTINGS;
        permissionAction.setText(settings ? R.string.vision_permission_settings : R.string.vision_permission_retry);
        setStatus(settings ? R.string.vision_permission_settings_needed : R.string.vision_permission_rationale);
        updateControls();
    }

    private void recoverCameraPermission() {
        if (permissionRecovery == Mode.OFF) return;
        Mode requested = permissionRecovery;
        if (cameraGranted()) {
            permissionRecovery = Mode.OFF;
            startMode(requested);
            return;
        }
        if (PermissionRecovery.action(requestedCamera(), shouldShowRequestPermissionRationale(Manifest.permission.CAMERA))
                == PermissionRecovery.Action.SETTINGS) {
            try {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", getPackageName(), null)));
            } catch (RuntimeException error) { setStatus(R.string.vision_permission_settings_needed); }
        } else askCameraPermission(requested);
    }

    private void cleanInterruptedImports() {
        ModelAccess.LOCK.lock();
        try {
            File[] items = getFilesDir().listFiles((dir, name) ->
                (name.startsWith("detector-") && name.endsWith(".part"))
                    || (name.startsWith("vision-") && (name.endsWith(".part") || name.endsWith(".part.litertlm"))));
            if (items != null) for (File file : items) if (file.isFile()) file.delete();
        } finally { ModelAccess.LOCK.unlock(); }
    }

    private void startMode(Mode requested) {
        if (!foreground || importing || choosingModel || questionBusy || destroyed) return;
        if (requested == Mode.SCAN && !modelFile().isFile() && !bundledDetector) {
            setStatus(R.string.vision_model_needed);
            return;
        }
        if (requested == Mode.ASK && !questionModelFile().isFile()) {
            setStatus(R.string.vision_ask_model_needed);
            return;
        }
        if (!cameraGranted()) {
            if (!requestedCamera()) askCameraPermission(requested);
            else {
                permissionRecovery = requested;
                showPermissionRecovery();
            }
            return;
        }
        permissionRecovery = Mode.OFF;
        stopMode(R.string.vision_starting);
        mode = requested;
        preview.setVisibility(View.VISIBLE);
        started = SystemClock.elapsedRealtime();
        final int requestEpoch = epoch;
        updateControls();
        var cameraFuture = ProcessCameraProvider.getInstance(this);
        cameraFuture.addListener(() -> {
            if (!current(requestEpoch, requested)) return;
            try {
                provider = cameraFuture.get();
                if (!provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
                    stopMode(R.string.vision_no_camera);
                    return;
                }
                cameraPreview = new Preview.Builder().build();
                cameraPreview.setSurfaceProvider(preview.getSurfaceProvider());
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, cameraPreview);
                ui.post(sample);
            } catch (Exception e) {
                stopMode(R.string.vision_no_camera);
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private boolean current(int token, Mode requested) {
        return !destroyed && foreground && epoch == token && mode == requested;
    }

    private void stopMode(int message) {
        ++epoch;
        mode = Mode.OFF;
        questionReady = false;
        ui.removeCallbacks(sample);
        if (provider != null && cameraPreview != null) provider.unbind(cameraPreview);
        cameraPreview = null;
        preview.setVisibility(View.INVISIBLE);
        overlay.clear();
        showResult(R.string.vision_no_results);
        setStatus(message);
        updateControls();
        if (!worker.isShutdown()) worker.execute(this::closeDetector);
    }

    private void stopRequested() {
        if (runningQuestion != null && questionBusy) {
            runningQuestion.cancel();
            setStatus(R.string.vision_cancelling);
        } else if (importing) {
            importCancelled = true;
            setStatus(R.string.vision_cancelling);
        } else stopMode(R.string.vision_idle);
    }

    private void closeDetector() {
        if (detector != null) {
            try { detector.close(); } finally { detector = null; }
        }
    }

    private final Runnable sample = new Runnable() {
        @Override public void run() {
            if (!foreground || mode == Mode.OFF) return;
            PowerManager power = getSystemService(PowerManager.class);
            if (power.getCurrentThermalStatus() >= PowerManager.THERMAL_STATUS_SEVERE) {
                stopMode(R.string.vision_hot);
                return;
            }
            long wait = mode == Mode.EDGE ? 350 : 700;
            if (power.isPowerSaveMode() || power.getCurrentThermalStatus() >= PowerManager.THERMAL_STATUS_MODERATE)
                wait *= 2;
            if (preview.getPreviewStreamState().getValue() == PreviewView.StreamState.STREAMING) {
                if (mode == Mode.ASK) {
                    if (!questionReady) {
                        questionReady = true;
                        setStatus(R.string.vision_ask_ready);
                        updateControls();
                    }
                } else if (frameBusy.compareAndSet(false, true)) captureFrame();
            } else if (SystemClock.elapsedRealtime() - started > 10_000) {
                stopMode(R.string.vision_no_camera);
                return;
            }
            if (mode != Mode.OFF) ui.postDelayed(this, wait);
        }
    };

    private void captureFrame() {
        if ((long) preview.getWidth() * preview.getHeight() > 4_000_000L) {
            frameBusy.set(false);
            stopMode(R.string.vision_window_large);
            return;
        }
        Bitmap frame;
        try { frame = preview.getBitmap(); }
        catch (RuntimeException problem) {
            frameBusy.set(false);
            stopMode(R.string.vision_no_camera);
            return;
        }
        if (frame == null || frame.isRecycled() || frame.getWidth() < 1 || frame.getHeight() < 1) {
            if (frame != null && !frame.isRecycled()) frame.recycle();
            frameBusy.set(false);
            if (SystemClock.elapsedRealtime() - started > 10_000) stopMode(R.string.vision_empty_preview);
            return;
        }
        int token = epoch;
        Mode requested = mode;
        long captured = SystemClock.elapsedRealtime();
        int screenWidth = preview.getWidth(), screenHeight = preview.getHeight();
        worker.execute(() -> {
            Bitmap scaled = null;
            Bitmap edges = null;
            boolean success = false;
            try {
                // Stop/mode changes invalidate queued snapshots before native inference.
                if (destroyed || epoch != token) return;
                float factor = Math.min(1f, (float) LIMIT / Math.max(frame.getWidth(), frame.getHeight()));
                int w = Math.max(1, Math.round(frame.getWidth() * factor));
                int h = Math.max(1, Math.round(frame.getHeight() * factor));
                scaled = Bitmap.createScaledBitmap(frame, w, h, true);
                if (!initializedFrame(scaled)) {
                    ui.post(() -> {
                        if (current(token, requested)) {
                            overlay.clear();
                            showResult(R.string.vision_wait_frame);
                            if (SystemClock.elapsedRealtime() - started > 10_000)
                                stopMode(R.string.vision_empty_preview);
                            else setStatus(R.string.vision_starting);
                        }
                    });
                    return;
                }
                if (destroyed || epoch != token) return;
                List<VisionOverlay.Box> boxes = Collections.emptyList();
                if (requested == Mode.EDGE) {
                    int[] pixels = new int[w * h];
                    scaled.getPixels(pixels, 0, w, 0, 0, w, h);
                    edges = Bitmap.createBitmap(EdgeMap.detect(pixels, w, h), w, h, Bitmap.Config.ARGB_8888);
                } else {
                    if (detector == null) detector = loadDetector(modelFile());
                    if (destroyed || epoch != token) return;
                    boxes = classify(scaled);
                }
                Bitmap deliveredEdges = edges;
                List<VisionOverlay.Box> deliveredBoxes = boxes;
                ui.post(() -> {
                    if (!current(token, requested) || preview.getWidth() != screenWidth
                            || preview.getHeight() != screenHeight) {
                        if (deliveredEdges != null) deliveredEdges.recycle();
                        return;
                    }
                    if (SystemClock.elapsedRealtime() - captured > STALE_MS) {
                        if (deliveredEdges != null) deliveredEdges.recycle();
                        overlay.clear();
                        setStatus(R.string.vision_slow);
                        showResult(R.string.vision_wait_frame);
                        return;
                    }
                    setStatus(requested == Mode.EDGE ? R.string.vision_edge_live : R.string.vision_scan_live);
                    overlay.update(deliveredBoxes, deliveredEdges, captured + STALE_MS);
                    if (requested == Mode.EDGE) showResult(R.string.vision_edge_limit);
                    else if (deliveredBoxes.isEmpty()) showResult(R.string.vision_no_objects);
                    else {
                        StringBuilder text = new StringBuilder();
                        for (VisionOverlay.Box box : deliveredBoxes) {
                            if (text.length() > 0) text.append("  ·  ");
                            text.append(box.label);
                        }
                        showResult(text.toString());
                    }
                    ui.postDelayed(() -> {
                        if (current(token, requested) && !overlay.fresh())
                            showResult(R.string.vision_wait_frame);
                    }, STALE_MS + 20);
                });
                success = true;
            } catch (Exception | LinkageError error) {
                ui.post(() -> { if (current(token, requested)) stopMode(
                    requested == Mode.SCAN ? R.string.vision_model_error : R.string.vision_no_camera); });
            } finally {
                if (!success && edges != null) edges.recycle();
                if (scaled != null && scaled != frame) scaled.recycle();
                frame.recycle();
                frameBusy.set(false);
            }
        });
    }

    private boolean initializedFrame(Bitmap bitmap) {
        int[] sampleColors = new int[25];
        int i = 0;
        for (int y = 0; y < 5; y++) for (int x = 0; x < 5; x++) {
            int px = Math.min(bitmap.getWidth() - 1, bitmap.getWidth() * (2 * x + 1) / 10);
            int py = Math.min(bitmap.getHeight() - 1, bitmap.getHeight() * (2 * y + 1) / 10);
            sampleColors[i++] = bitmap.getPixel(px, py);
        }
        return QuestionPolicy.hasVisibleInformation(sampleColors);
    }

    private boolean lowBattery() {
        BatteryManager manager = getSystemService(BatteryManager.class);
        int level = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
        return !manager.isCharging() && level >= 0 && level <= 10;
    }

    private ActivityManager.MemoryInfo memoryInfo() {
        ActivityManager.MemoryInfo information = new ActivityManager.MemoryInfo();
        getSystemService(ActivityManager.class).getMemoryInfo(information);
        return information;
    }

    private boolean thermalUnsafe() {
        return getSystemService(PowerManager.class).getCurrentThermalStatus()
            >= PowerManager.THERMAL_STATUS_SEVERE;
    }

    private boolean questionStartSafe() {
        ActivityManager.MemoryInfo info = memoryInfo();
        return QuestionPolicy.permitsStart(questionModelFile().length(), info.availMem,
            info.lowMemory, thermalUnsafe(), lowBattery());
    }

    private boolean questionRunSafe() {
        ActivityManager.MemoryInfo info = memoryInfo();
        return QuestionPolicy.permitsContinue(info.availMem, info.lowMemory, thermalUnsafe(), lowBattery());
    }

    private void askFrame() {
        if (!foreground || mode != Mode.ASK || !questionReady || questionBusy || importing) return;
        if (!questionStartSafe()) {
            setStatus(R.string.vision_ask_resources);
            return;
        }
        if ((long) preview.getWidth() * preview.getHeight() > 4_000_000L) {
            stopMode(R.string.vision_window_large);
            return;
        }
        if (preview.getPreviewStreamState().getValue() != PreviewView.StreamState.STREAMING) {
            setStatus(R.string.vision_empty_preview);
            return;
        }
        Bitmap frame;
        try { frame = preview.getBitmap(); }
        catch (RuntimeException error) { frame = null; }
        if (frame == null || frame.isRecycled() || frame.getWidth() < 1 || frame.getHeight() < 1) {
            if (frame != null && !frame.isRecycled()) frame.recycle();
            setStatus(R.string.vision_empty_preview);
            return;
        }
        final Bitmap snapshot = frame;
        final String prompt = QuestionPolicy.prompt(question.getText().toString(), getString(R.string.vision_default_question));
        final String instruction = getString(R.string.vision_visual_instruction);
        final LocalQuestion local = new LocalQuestion();
        runningQuestion = local;
        questionBusy = true;
        stopMode(R.string.vision_asking);
        showResult(R.string.vision_ask_processing);
        worker.execute(() -> {
            String answer = null;
            boolean cancelled = false;
            boolean invalidFrame = false;
            Bitmap scaled = null;
            byte[] jpeg = null;
            try {
                if (local.isCancelled() || !questionStartSafe()) throw new CancellationException();
                float factor = Math.min(1f, (float) LIMIT / Math.max(snapshot.getWidth(), snapshot.getHeight()));
                scaled = Bitmap.createScaledBitmap(snapshot, Math.max(1, Math.round(snapshot.getWidth() * factor)),
                    Math.max(1, Math.round(snapshot.getHeight() * factor)), true);
                if (!initializedFrame(scaled)) {
                    invalidFrame = true;
                    return;
                }
                ByteArrayOutputStream encoded = new ByteArrayOutputStream();
                if (!scaled.compress(Bitmap.CompressFormat.JPEG, 85, encoded))
                    throw new IllegalStateException("Frame unavailable");
                jpeg = encoded.toByteArray();
                if (jpeg.length > QuestionPolicy.MAX_JPEG) throw new IllegalStateException("Frame exceeds limit");
                answer = local.answer(questionModelFile().getAbsolutePath(), jpeg, prompt, instruction, this::questionRunSafe);
            } catch (CancellationException error) {
                cancelled = true;
            } catch (Exception | LinkageError error) {
                answer = null;
            } finally {
                if (jpeg != null) java.util.Arrays.fill(jpeg, (byte) 0);
                if (scaled != null && scaled != snapshot && !scaled.isRecycled()) scaled.recycle();
                if (!snapshot.isRecycled()) snapshot.recycle();
                final String message = answer;
                final boolean stopped = cancelled || local.isCancelled();
                final boolean noFrame = invalidFrame;
                ui.post(() -> {
                    if (destroyed || runningQuestion != local) return;
                    runningQuestion = null;
                    questionBusy = false;
                    if (foreground) {
                        if (stopped) {
                            setStatus(R.string.vision_ask_cancelled);
                            showResult(R.string.vision_no_results);
                        } else if (noFrame) {
                            setStatus(R.string.vision_empty_preview);
                            showResult(R.string.vision_no_results);
                        } else if (message == null || message.trim().isEmpty()) {
                            setStatus(R.string.vision_ask_error);
                            showResult(R.string.vision_no_results);
                        } else {
                            question.setText("");
                            setStatus(R.string.vision_ask_done);
                            showResult(message);
                        }
                    } else {
                        setStatus(R.string.vision_idle);
                        showResult(R.string.vision_no_results);
                    }
                    updateControls();
                });
            }
        });
    }

    private ObjectDetector loadDetector(File file) throws Exception {
        if (!file.isFile() && bundledDetector) {
            return createDetector(BaseOptions.builder().setModelAssetPath(BUNDLED_DETECTOR).build());
        }
        try (ParcelFileDescriptor fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)) {
            return createDetector(BaseOptions.builder().setModelAssetFileDescriptor(fd.getFd()).build());
        }
    }

    private ObjectDetector createDetector(BaseOptions modelOptions) {
        ObjectDetector.ObjectDetectorOptions options = ObjectDetector.ObjectDetectorOptions.builder()
            .setBaseOptions(modelOptions).setRunningMode(RunningMode.IMAGE)
            .setMaxResults(6).setScoreThreshold(.55f).build();
        return ObjectDetector.createFromOptions(this, options);
    }

    private List<VisionOverlay.Box> classify(Bitmap bitmap) {
        List<VisionOverlay.Box> boxes = new ArrayList<>();
        MPImage input = new BitmapImageBuilder(bitmap).build();
        try {
            for (var detection : detector.detect(input).detections()) {
                if (detection.categories().isEmpty()) continue;
                var category = detection.categories().get(0);
                if (!Float.isFinite(category.score()) || category.score() < .55f) continue;
                RectF b = detection.boundingBox();
                float l = Math.max(0, b.left / bitmap.getWidth()), t = Math.max(0, b.top / bitmap.getHeight());
                float r = Math.min(1, b.right / bitmap.getWidth()), bottom = Math.min(1, b.bottom / bitmap.getHeight());
                if (!(l < r && t < bottom)) continue;
                String name = category.categoryName();
                if (name == null || name.trim().isEmpty()) continue;
                name = name.replaceAll("[\\p{Cntrl}]", "").trim();
                if (name.length() > 48) name = name.substring(0, 48);
                if (name.isEmpty()) continue;
                boxes.add(new VisionOverlay.Box(new RectF(l, t, r, bottom),
                    Labels.display(name, getResources().getConfiguration().getLocales().get(0))));
            }
        } finally { input.close(); }
        return boxes;
    }

    private void requestModel() {
        if (importing || choosingModel || questionBusy) return;
        stopMode(R.string.vision_idle);
        choosingModel = true;
        updateControls();
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
            .putExtra(Intent.EXTRA_LOCAL_ONLY, true);
        try { modelPicker.launch(pick); }
        catch (RuntimeException e) {
            choosingModel = false;
            setStatus(R.string.vision_model_error);
            updateControls();
        }
    }

    private void importDetector(Uri uri) {
        if (importing || destroyed) return;
        importing = true;
        importCancelled = false;
        stopMode(R.string.vision_importing);
        worker.execute(() -> {
            File temporary = null;
            boolean installed = false;
            ModelAccess.LOCK.lock();
            try {
                temporary = File.createTempFile("detector-", ".part", getFilesDir());
                try (InputStream input = getContentResolver().openInputStream(uri);
                     FileOutputStream output = new FileOutputStream(temporary)) {
                    if (input == null) throw new IllegalArgumentException("Model unavailable");
                    long count = 0;
                    byte[] buffer = new byte[65536];
                    for (int n; (n = input.read(buffer)) != -1;) {
                        if (destroyed || importCancelled || n == 0) throw new CancellationException("Import interrupted");
                        count += n;
                        if (count > MODEL_LIMIT) throw new IllegalArgumentException("Model exceeds size limit");
                        output.write(buffer, 0, n);
                    }
                    output.getFD().sync();
                }
                try (InputStream check = Files.newInputStream(temporary.toPath())) {
                    if (!ModelFormat.hasTfliteHeader(ModelFormat.readHeader(check))) throw new IllegalArgumentException("Not a TFLite model");
                }
                ObjectDetector check = loadDetector(temporary);
                check.close();
                if (destroyed || importCancelled) throw new CancellationException("Import interrupted");
                Files.move(temporary.toPath(), modelFile().toPath(),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                installed = true;
            } catch (Exception | LinkageError ignored) {
                installed = false;
            } finally {
                if (temporary != null) temporary.delete();
                ModelAccess.LOCK.unlock();
                final boolean ok = installed;
                final boolean stopped = importCancelled;
                ui.post(() -> {
                    if (destroyed) return;
                    importing = false;
                    setStatus(ok ? R.string.vision_model_ready :
                        stopped ? R.string.vision_import_cancelled : R.string.vision_model_error);
                    updateControls();
                });
            }
        });
    }

    private void requestQuestionModel() {
        if (importing || choosingModel || questionBusy) return;
        stopMode(R.string.vision_idle);
        choosingModel = true;
        updateControls();
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
            .putExtra(Intent.EXTRA_LOCAL_ONLY, true);
        try { askModelPicker.launch(pick); }
        catch (RuntimeException error) {
            choosingModel = false;
            setStatus(R.string.vision_ask_error);
            updateControls();
        }
    }

    private long knownSize(Uri uri) {
        try (var cursor = getContentResolver().query(uri, new String[]{OpenableColumns.SIZE}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst() && !cursor.isNull(0)) return cursor.getLong(0);
        } catch (RuntimeException ignored) { }
        return -1;
    }

    private void importQuestionModel(Uri uri) {
        if (importing || destroyed) return;
        importing = true;
        importCancelled = false;
        stopMode(R.string.vision_ask_importing);
        worker.execute(() -> {
            ModelAccess.LOCK.lock();
            File temporary = null;
            boolean installed = false;
            int failure = R.string.vision_ask_error;
            try {
                long free = getFilesDir().getUsableSpace();
                long limit = QuestionPolicy.importLimit(free);
                long known = knownSize(uri);
                if (limit < QuestionPolicy.MIN_MODEL || (known >= 0 && !QuestionPolicy.fileFits(known, free))) {
                    failure = R.string.vision_ask_storage;
                    return;
                }
                temporary = File.createTempFile("vision-", ".part.litertlm", getFilesDir());
                long count = 0;
                long lastProgress = 0;
                try (InputStream input = getContentResolver().openInputStream(uri);
                     FileOutputStream output = new FileOutputStream(temporary)) {
                    if (input == null) throw new IllegalArgumentException("Model unavailable");
                    byte[] buffer = new byte[256 * 1024];
                    for (int n; (n = input.read(buffer)) != -1;) {
                        if (destroyed || importCancelled || n == 0) throw new CancellationException();
                        if (n > limit - count) {
                            failure = R.string.vision_ask_storage;
                            throw new IllegalArgumentException("Model exceeds import limit");
                        }
                        count += n;
                        output.write(buffer, 0, n);
                        if (count - lastProgress >= 64L * 1024 * 1024) {
                            lastProgress = count;
                            long copied = count / (1024 * 1024);
                            ui.post(() -> {
                                if (!destroyed && importing && !importCancelled)
                                    showResult(getString(R.string.vision_import_progress, copied));
                            });
                        }
                        if (getFilesDir().getUsableSpace() < QuestionPolicy.DISK_RESERVE) {
                            failure = R.string.vision_ask_storage;
                            throw new IllegalStateException("Insufficient space");
                        }
                    }
                    output.getFD().sync();
                }
                if (count < QuestionPolicy.MIN_MODEL || (known >= 0 && count != known))
                    throw new IllegalArgumentException("Incomplete model");
                try (InputStream check = Files.newInputStream(temporary.toPath())) {
                    if (!QuestionPolicy.hasLiteRtHeader(ModelFormat.readHeader(check)))
                        throw new IllegalArgumentException("Not a LiteRT-LM container");
                }
                if (destroyed || importCancelled) throw new CancellationException();
                if (!LocalQuestion.supportsVision(temporary.getAbsolutePath()))
                    throw new IllegalArgumentException("The selected model lacks vision input");
                if (destroyed || importCancelled) throw new CancellationException();
                Files.move(temporary.toPath(), questionModelFile().toPath(),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                installed = true;
            } catch (CancellationException ignored) {
                failure = R.string.vision_import_cancelled;
            } catch (Exception | LinkageError ignored) {
                if (importCancelled) failure = R.string.vision_import_cancelled;
            } finally {
                if (temporary != null) temporary.delete();
                ModelAccess.LOCK.unlock();
                final int message = installed ? R.string.vision_ask_model_ready : failure;
                ui.post(() -> {
                    if (destroyed) return;
                    importing = false;
                    setStatus(message);
                    showResult(R.string.vision_no_results);
                    updateControls();
                });
            }
        });
    }
}
