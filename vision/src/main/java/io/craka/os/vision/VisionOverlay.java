package io.craka.os.vision;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;
import java.util.Collections;
import java.util.List;

final class VisionOverlay extends View {
    private static final int MINT = 0xff83f7b7;
    private static final int DARK = 0xe50a1218;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final float density;
    private List<Box> boxes = Collections.emptyList();
    private Bitmap edges;
    private long expires;
    private final Runnable expire = () -> {
        if (!fresh()) clear();
    };

    VisionOverlay(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setClickable(false);
    }

    static final class Box {
        final RectF normalized;
        final String label;
        Box(RectF normalized, String label) {
            this.normalized = normalized;
            this.label = label;
        }
    }

    boolean fresh() { return expires > SystemClock.elapsedRealtime(); }

    void update(List<Box> boxes, Bitmap edges, long expires) {
        removeCallbacks(expire);
        this.boxes = boxes;
        this.edges = edges;
        this.expires = expires;
        postDelayed(expire, Math.max(0, expires - SystemClock.elapsedRealtime()) + 20);
        invalidate();
    }

    void clear() {
        removeCallbacks(expire);
        boxes = Collections.emptyList();
        edges = null;
        expires = 0;
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth(), h = getHeight();
        if (!fresh()) return;
        paint.setStyle(Paint.Style.FILL);
        if (edges != null) canvas.drawBitmap(edges, null, new RectF(0, 0, w, h), paint);
        paint.setTypeface(Typeface.MONOSPACE);
        paint.setTextSize(13 * getResources().getDisplayMetrics().scaledDensity);
        paint.setStrokeWidth(1.7f * density);
        for (Box box : boxes) {
            RectF n = box.normalized;
            RectF r = new RectF(n.left * w, n.top * h, n.right * w, n.bottom * h);
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(MINT);
            canvas.drawRect(r, paint);
            paint.setStyle(Paint.Style.FILL);
            float barHeight = Math.max(24 * density, paint.getTextSize() * 1.4f);
            float left = Math.max(0, Math.min(r.left, w - 24 * density));
            float top = Math.max(0, r.top - barHeight);
            float right = Math.min(w, left + paint.measureText(box.label) + 10 * density);
            paint.setColor(DARK);
            canvas.drawRect(left, top, right, top + barHeight, paint);
            canvas.save();
            canvas.clipRect(left, top, right, top + barHeight);
            paint.setColor(MINT);
            canvas.drawText(box.label, left + 5 * density, top + barHeight - 5 * density, paint);
            canvas.restore();
        }
    }

    @Override protected void onDetachedFromWindow() {
        clear();
        super.onDetachedFromWindow();
    }
}
