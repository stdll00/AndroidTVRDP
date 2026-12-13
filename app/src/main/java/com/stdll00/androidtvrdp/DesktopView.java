package com.stdll00.androidtvrdp;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.View;

import com.freerdp.freerdpcore.services.LibFreeRDP;

final class DesktopView extends View {
    private final Object frames = new Object();
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Rect destination = new Rect();
    private Bitmap bitmap;
    private boolean dirty;
    private long lastFrame;
    private int presented;

    DesktopView(Context context) {
        super(context);
        setFocusable(true);
        setFocusableInTouchMode(true);
        setBackgroundColor(Color.BLACK);
    }

    void resize(int width, int height) {
        if (width <= 0 || height <= 0 || width > 4096 || height > 2160) {
            return;
        }
        synchronized (frames) {
            if (bitmap == null || bitmap.getWidth() != width || bitmap.getHeight() != height) {
                bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                bitmap.setHasAlpha(false);
                dirty = false;
            }
        }
        postInvalidateOnAnimation();
    }

    void update(long handle, int x, int y, int width, int height) {
        synchronized (frames) {
            if (bitmap == null || width <= 0 || height <= 0 || x < 0 || y < 0
                    || width > bitmap.getWidth() - x || height > bitmap.getHeight() - y) {
                return;
            }
            if (LibFreeRDP.copyDamage(handle, bitmap, x, y, width, height)) {
                dirty = true;
            }
        }
        postInvalidateOnAnimation();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        synchronized (frames) {
            if (bitmap == null) {
                return;
            }
            float scale = Math.min((float) getWidth() / bitmap.getWidth(),
                    (float) getHeight() / bitmap.getHeight());
            int w = Math.round(scale * bitmap.getWidth());
            int h = Math.round(scale * bitmap.getHeight());
            int left = (getWidth() - w) / 2;
            int top = (getHeight() - h) / 2;
            destination.set(left, top, left + w, top + h);
            canvas.drawBitmap(bitmap, null, destination, paint);
            if (dirty) {
                lastFrame = System.nanoTime();
                presented++;
                dirty = false;
            }
        }
    }

    String summary() {
        synchronized (frames) {
            if (bitmap == null) {
                return "Waiting for the desktop";
            }
            long idleMs = lastFrame == 0 ? 0 : (System.nanoTime() - lastFrame) / 1_000_000L;
            return bitmap.getWidth() + " × " + bitmap.getHeight()
                    + " · " + presented + " drawn updates · " + idleMs + " ms since last update";
        }
    }
}
