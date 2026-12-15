package com.stdll00.androidtvrdp;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.util.Log;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.widget.FrameLayout;

import com.freerdp.freerdpcore.services.LibFreeRDP;

final class DesktopView extends View {
    private final Object frames = new Object();
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Rect destination = new Rect();
    private final boolean benchmarkFrames;
    private final boolean uhd;
    private final LatencyLog log;
    private long firstDamage;
    private SurfaceHolder output;
    private Bitmap bitmap;
    private boolean dirty;
    private long lastFrame;
    private int presented;
    private int benchmarkColor = -1;
    private long benchmarkPress;
    private long benchmarkDamage;
    private long benchmarkCopied;

    DesktopView(Context context, boolean benchmarkFrames, boolean uhd, LatencyLog log) {
        super(context);
        this.benchmarkFrames = benchmarkFrames;
        this.uhd = uhd;
        this.log = log;
        setFocusable(true);
        setFocusableInTouchMode(true);
    }

    void attachTo(FrameLayout session) {
        if (uhd) {
            // A TV can composite its app UI at 1080p even in a 2160p display mode.
            SurfaceView surface = new SurfaceView(getContext());
            SurfaceHolder holder = surface.getHolder();
            holder.setFixedSize(Resolution.UHD.width, Resolution.UHD.height);
            holder.addCallback(new SurfaceHolder.Callback() {
                @Override public void surfaceCreated(SurfaceHolder holder) {
                    output = holder;
                }

                @Override public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
                    invalidate();
                }

                @Override public void surfaceDestroyed(SurfaceHolder holder) {
                    output = null;
                }
            });
            session.addView(surface, new FrameLayout.LayoutParams(-1, -1));
        } else {
            setBackgroundColor(Color.BLACK);
        }
        session.addView(this, new FrameLayout.LayoutParams(-1, -1));
    }

    void benchmarkRightPress() {
        if (!benchmarkFrames) {
            return;
        }
        long pressed = System.nanoTime();
        synchronized (frames) {
            if (benchmarkColor >= 0) {
                benchmarkPress = pressed;
                benchmarkDamage = 0;
            }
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
        long received = benchmarkFrames || log != null ? System.nanoTime() : 0;
        synchronized (frames) {
            if (bitmap == null || width <= 0 || height <= 0 || x < 0 || y < 0
                    || width > bitmap.getWidth() - x || height > bitmap.getHeight() - y) {
                return;
            }
            if (LibFreeRDP.copyDamage(handle, bitmap, x, y, width, height)) {
                if (!dirty) {
                    firstDamage = received;
                }
                dirty = true;
                if (benchmarkFrames && benchmarkPress != 0 && received >= benchmarkPress
                        && benchmarkDamage == 0) {
                    long copied = System.nanoTime();
                    if (centerColor() == (benchmarkColor + 1) % 3) {
                        benchmarkDamage = received;
                        benchmarkCopied = copied;
                    }
                }
            }
        }
        postInvalidateOnAnimation();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (!uhd) {
            drawDesktop(canvas);
            return;
        }
        // Surface has hardware canvas support since API 23. SurfaceHolder only
        // exposes it from API 26. Drawing and surface callbacks share the UI thread.
        Surface surface = output == null ? null : output.getSurface();
        if (surface == null || !surface.isValid()) {
            return;
        }
        Canvas frame = surface.lockHardwareCanvas();
        if (frame != null) {
            try {
                frame.drawColor(Color.BLACK);
                drawDesktop(frame);
            } finally {
                surface.unlockCanvasAndPost(frame);
            }
        }
    }

    private void drawDesktop(Canvas canvas) {
        synchronized (frames) {
            if (bitmap == null) {
                return;
            }
            float scale = Math.min((float) canvas.getWidth() / bitmap.getWidth(),
                    (float) canvas.getHeight() / bitmap.getHeight());
            int w = Math.round(scale * bitmap.getWidth());
            int h = Math.round(scale * bitmap.getHeight());
            int left = (canvas.getWidth() - w) / 2;
            int top = (canvas.getHeight() - h) / 2;
            destination.set(left, top, left + w, top + h);
            canvas.drawBitmap(bitmap, null, destination, paint);
            if (dirty) {
                lastFrame = System.nanoTime();
                if (benchmarkFrames) {
                    recordBenchmarkFrame(lastFrame);
                }
                if (log != null) {
                    log.drawn(lastFrame - firstDamage, bitmap.getWidth(), bitmap.getHeight());
                }
                presented++;
                dirty = false;
            }
        }
    }

    private int centerColor() {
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
        return color;
    }

    private void recordBenchmarkFrame(long drawnAt) {
        int color = centerColor();
        if (color < 0) {
            return;
        }
        if (benchmarkPress != 0 && benchmarkDamage != 0 && color == (benchmarkColor + 1) % 3) {
            Log.i("RdpFrameTiming", "draw_ns=" + (drawnAt - benchmarkPress)
                    + " damage_ns=" + (benchmarkDamage - benchmarkPress)
                    + " copy_ns=" + (benchmarkCopied - benchmarkDamage)
                    + " render_ns=" + (drawnAt - benchmarkCopied));
            benchmarkPress = 0;
        }
        benchmarkColor = color;
    }

    // The counter is written and sampled on the UI thread.
    int drawnUpdates() {
        return presented;
    }

    String summary() {
        synchronized (frames) {
            if (bitmap == null) {
                return getResources().getString(R.string.waiting);
            }
            long idleMs = lastFrame == 0 ? 0 : (System.nanoTime() - lastFrame) / 1_000_000L;
            return getResources().getString(R.string.frame_stats, bitmap.getWidth(), bitmap.getHeight(),
                    presented, idleMs);
        }
    }
}
