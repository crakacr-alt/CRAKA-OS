package io.craka.os.vision;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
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
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public final class VisionActivity extends ComponentActivity {
    private enum Mode { OFF, SCAN, EDGE }
    private static final int DARK = 0xff0a1218;
    private static final int PANEL = 0xff142631;
    private static final int MINT = 0xff83f7b7;
    private static final int TEXT = 0xffe6f4f1;
    private static final int MUTED = 0xffabc8c0;
    private static final int LIMIT = 640;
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
    private ProcessCameraProvider provider;
    private Preview cameraPreview;
    private ObjectDetector detector;
    private Mode mode = Mode.OFF;
    private Mode awaitingPermission = Mode.OFF;
    private boolean foreground;
    private boolean importing;
    private volatile boolean destroyed;
    private int epoch;
    private long started;

    private final ActivityResultLauncher<String> cameraPermission =
        registerForActivityResult(new ActivityResultContracts.RequestPermission(), allowed -> {
            Mode requested = awaitingPermission;
            awaitingPermission = Mode.OFF;
            if (allowed && requested != Mode.OFF && foreground) startMode(requested);
            else if (allowed && requested != Mode.OFF) awaitingPermission = requested;
            else setStatus(R.string.vision_permission_denied);
        });

    private final ActivityResultLauncher<Intent> modelPicker =
        registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), answer -> {
            if (answer.getResultCode() == RESULT_OK && answer.getData() != null
                    && answer.getData().getData() != null) importDetector(answer.getData().getData());
            else setStatus(R.string.vision_idle);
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
        header.addView(close, new LinearLayout.LayoutParams(-2, dp(48)));
        root.addView(header, new LinearLayout.LayoutParams(-1, -2));
        status = label(R.string.vision_idle, 13, MINT);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        root.addView(status, new LinearLayout.LayoutParams(-1, -2));

        FrameLayout stage = new FrameLayout(this);
        stage.setBackgroundColor(Color.BLACK);
        preview = new PreviewView(this);
        preview.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);
        preview.setScaleType(PreviewView.ScaleType.FILL_CENTER);
        overlay = new VisionOverlay(this);
        stage.addView(preview, new FrameLayout.LayoutParams(-1, -1));
        stage.addView(overlay, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams stageParams = new LinearLayout.LayoutParams(-1, 0, 1);
        stageParams.setMargins(0, dp(8), 0, dp(8));
        root.addView(stage, stageParams);

        result = label(R.string.vision_no_results, 13, TEXT);
        result.setMaxLines(3);
        root.addView(result, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout row = new LinearLayout(this);
        scan = button(R.string.vision_scan, () -> startMode(Mode.SCAN));
        edge = button(R.string.vision_edges, () -> startMode(Mode.EDGE));
        stop = button(R.string.vision_stop, () -> stopMode(R.string.vision_idle));
        addButton(row, scan); addButton(row, edge); addButton(row, stop);
        root.addView(row, new LinearLayout.LayoutParams(-1, -2));
        model = button(R.string.vision_model, this::requestModel);
        root.addView(model, new LinearLayout.LayoutParams(-1, dp(48)));
        TextView notice = label(R.string.vision_privacy, 12, MUTED);
        root.addView(notice, new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);
        root.requestApplyInsets();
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
        b.setBackgroundColor(PANEL);
        b.setOnClickListener(v -> action.run());
        return b;
    }

    private void addButton(LinearLayout row, Button button) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(48), 1);
        params.setMargins(dp(2), dp(8), dp(2), dp(4));
        row.addView(button, params);
    }

    private void setStatus(int text) { if (!destroyed) status.setText(text); }

    private void updateControls() {
        scan.setEnabled(!importing && mode != Mode.SCAN);
        edge.setEnabled(!importing && mode != Mode.EDGE);
        stop.setEnabled(mode != Mode.OFF);
        model.setEnabled(!importing);
        scan.setAlpha(scan.isEnabled() ? 1f : .45f);
        edge.setAlpha(edge.isEnabled() ? 1f : .45f);
        stop.setAlpha(stop.isEnabled() ? 1f : .45f);
        model.setAlpha(model.isEnabled() ? 1f : .45f);
    }

    @Override protected void onResume() {
        super.onResume();
        foreground = true;
        if (awaitingPermission != Mode.OFF
                && ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            Mode requested = awaitingPermission;
            awaitingPermission = Mode.OFF;
            startMode(requested);
        }
    }

    @Override protected void onPause() {
        foreground = false;
        stopMode(R.string.vision_idle);
        super.onPause();
    }

    @Override protected void onDestroy() {
        destroyed = true;
        ui.removeCallbacksAndMessages(null);
        worker.shutdown();
        super.onDestroy();
    }

    private File modelFile() { return new File(getFilesDir(), "detector.tflite"); }

    private void startMode(Mode requested) {
        if (!foreground || importing || destroyed) return;
        if (requested == Mode.SCAN && !modelFile().isFile()) {
            setStatus(R.string.vision_model_needed);
            return;
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            awaitingPermission = requested;
            cameraPermission.launch(Manifest.permission.CAMERA);
            return;
        }
        stopMode(R.string.vision_starting);
        mode = requested;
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
        ui.removeCallbacks(sample);
        if (provider != null && cameraPreview != null) provider.unbind(cameraPreview);
        cameraPreview = null;
        overlay.clear();
        result.setText(R.string.vision_no_results);
        setStatus(message);
        updateControls();
        if (!worker.isShutdown()) worker.execute(this::closeDetector);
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
                if (frameBusy.compareAndSet(false, true)) captureFrame();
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
        if (frame == null) { frameBusy.set(false); return; }
        int token = epoch;
        Mode requested = mode;
        long captured = SystemClock.elapsedRealtime();
        int screenWidth = preview.getWidth(), screenHeight = preview.getHeight();
        worker.execute(() -> {
            Bitmap scaled = null;
            Bitmap edges = null;
            boolean success = false;
            try {
                float factor = Math.min(1f, (float) LIMIT / Math.max(frame.getWidth(), frame.getHeight()));
                int w = Math.max(1, Math.round(frame.getWidth() * factor));
                int h = Math.max(1, Math.round(frame.getHeight() * factor));
                scaled = Bitmap.createScaledBitmap(frame, w, h, true);
                List<VisionOverlay.Box> boxes = Collections.emptyList();
                if (requested == Mode.EDGE) {
                    int[] pixels = new int[w * h];
                    scaled.getPixels(pixels, 0, w, 0, 0, w, h);
                    edges = Bitmap.createBitmap(EdgeMap.detect(pixels, w, h), w, h, Bitmap.Config.ARGB_8888);
                } else {
                    if (detector == null) detector = loadDetector(modelFile());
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
                        result.setText(R.string.vision_wait_frame);
                        return;
                    }
                    setStatus(requested == Mode.EDGE ? R.string.vision_edge_live : R.string.vision_scan_live);
                    overlay.update(deliveredBoxes, deliveredEdges, captured + STALE_MS);
                    if (requested == Mode.EDGE) result.setText(R.string.vision_edge_limit);
                    else if (deliveredBoxes.isEmpty()) result.setText(R.string.vision_no_objects);
                    else {
                        StringBuilder text = new StringBuilder();
                        for (VisionOverlay.Box box : deliveredBoxes) {
                            if (text.length() > 0) text.append("  ·  ");
                            text.append(box.label);
                        }
                        result.setText(text.toString());
                    }
                    ui.postDelayed(() -> {
                        if (current(token, requested) && !overlay.fresh())
                            result.setText(R.string.vision_wait_frame);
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

    private ObjectDetector loadDetector(File file) throws Exception {
        try (ParcelFileDescriptor fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)) {
            BaseOptions modelOptions = BaseOptions.builder().setModelAssetFileDescriptor(fd.getFd()).build();
            ObjectDetector.ObjectDetectorOptions options = ObjectDetector.ObjectDetectorOptions.builder()
                .setBaseOptions(modelOptions).setRunningMode(RunningMode.IMAGE)
                .setMaxResults(6).setScoreThreshold(.55f).build();
            return ObjectDetector.createFromOptions(this, options);
        }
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
        if (importing) return;
        stopMode(R.string.vision_idle);
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
            .putExtra(Intent.EXTRA_LOCAL_ONLY, true);
        try { modelPicker.launch(pick); }
        catch (RuntimeException e) { setStatus(R.string.vision_model_error); }
    }

    private void importDetector(Uri uri) {
        if (importing || destroyed) return;
        importing = true;
        stopMode(R.string.vision_importing);
        worker.execute(() -> {
            File temporary = null;
            boolean installed = false;
            try {
                temporary = File.createTempFile("detector-", ".part", getFilesDir());
                try (InputStream input = getContentResolver().openInputStream(uri);
                     FileOutputStream output = new FileOutputStream(temporary)) {
                    if (input == null) throw new IllegalArgumentException("Model unavailable");
                    long count = 0;
                    byte[] buffer = new byte[65536];
                    for (int n; (n = input.read(buffer)) != -1;) {
                        if (destroyed || n == 0) throw new IllegalStateException("Import interrupted");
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
                if (destroyed) throw new IllegalStateException("Import interrupted");
                Files.move(temporary.toPath(), modelFile().toPath(),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                installed = true;
            } catch (Exception | LinkageError ignored) {
                installed = false;
            } finally {
                if (temporary != null) temporary.delete();
                final boolean ok = installed;
                ui.post(() -> {
                    if (destroyed) return;
                    importing = false;
                    setStatus(ok ? R.string.vision_model_ready : R.string.vision_model_error);
                    updateControls();
                });
            }
        });
    }
}
