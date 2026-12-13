package com.stdll00.androidtvrdp;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.util.Log;
import android.view.View;

import com.freerdp.freerdpcore.services.LibFreeRDP;

final class DesktopView extends View {
    private final Object frames = new Object();
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Rect destination = new Rect();
    private final boolean benchmarkFrames;
    private Bitmap bitmap;
    private boolean dirty;
    private long lastFrame;
    private int presented;
    private int benchmarkColor = -1;
    private long benchmarkPress;

    DesktopView(Context context, boolean benchmarkFrames) {
        super(context);
        this.benchmarkFrames = benchmarkFrames;
        setFocusable(true);
        setFocusableInTouchMode(true);
        setBackgroundColor(Color.BLACK);
    }

    void benchmarkRightPress() {
        if (benchmarkFrames && benchmarkColor >= 0) {
            benchmarkPress = System.nanoTime();
        }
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
                if (benchmarkFrames) {
                    recordBenchmarkFrame(lastFrame);
                }
                presented++;
                dirty = false;
            }
        }
    }

    private void recordBenchmarkFrame(long drawnAt) {
        int pixel = bitmap.getPixel(bitmap.getWidth() / 2, bitmap.getHeight() / 2);
        int red = Color.red(pixel);
        int green = Color.green(pixel);
        int blue = Color.blue(pixel);
        int color = -1;
        if (red >= 128 && red - Math.max(green, blue) >= 80) {
            color = 0;
        } else if (green >= 128 && green - Math.max(red, blue) >= 80) {
            color = 1;
        } else if (blue >= 128 && blue - Math.max(red, green) >= 80) {
            color = 2;
        }
        if (color < 0) {
            return;
        }
        if (benchmarkPress != 0 && color == (benchmarkColor + 1) % 3) {
            Log.i("RdpFrameTiming", "draw_ns=" + (drawnAt - benchmarkPress));
            benchmarkPress = 0;
        }
        benchmarkColor = color;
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
