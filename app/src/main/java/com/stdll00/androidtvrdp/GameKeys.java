package com.stdll00.androidtvrdp;

import android.os.Handler;
import android.view.KeyEvent;

import java.util.HashMap;
import java.util.Map;

final class GameKeys {
    interface Sink {
        void key(int virtualKey, boolean down);
        void menu();
    }

    private static final long HOLD_MS = 650;
    // FreeRDP's Android JNI bridge uses the WinPR extended-key flag for arrows.
    private static final int VK_EXTENDED = 0x0100;
    private final Handler handler;
    private final Sink sink;
    private final Map<Long, Integer> held = new HashMap<>();
    private long pending = Long.MIN_VALUE;
    private final Runnable showMenu = () -> {
        if (pending != Long.MIN_VALUE) {
            pending = Long.MIN_VALUE;
            sinkMenu();
        }
    };

    GameKeys(Handler handler, Sink sink) {
        this.handler = handler;
        this.sink = sink;
    }

    private void sinkMenu() {
        sink.menu();
    }

    boolean event(KeyEvent event, boolean holdSelect) {
        int code = event.getKeyCode();
        int vk = switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP -> VK_EXTENDED | 0x26;
            case KeyEvent.KEYCODE_DPAD_DOWN -> VK_EXTENDED | 0x28;
            case KeyEvent.KEYCODE_DPAD_LEFT -> VK_EXTENDED | 0x25;
            case KeyEvent.KEYCODE_DPAD_RIGHT -> VK_EXTENDED | 0x27;
            case KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> 0x0D;
            case KeyEvent.KEYCODE_BACK -> 0x1B;
            default -> 0;
        };
        if (vk == 0) {
            return false;
        }
        long physical = ((long) event.getDeviceId() << 32) | code;
        boolean gesture = holdSelect ? vk == 0x0D : vk == 0x1B;
        if (gesture) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0
                    && pending == Long.MIN_VALUE) {
                pending = physical;
                handler.postDelayed(showMenu, HOLD_MS);
            } else if (event.getAction() == KeyEvent.ACTION_UP && pending == physical) {
                pending = Long.MIN_VALUE;
                handler.removeCallbacks(showMenu);
                if (!event.isCanceled()) {
                    tap(vk);
                }
            }
        } else if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
            boolean first = !held.containsValue(vk);
            held.put(physical, vk);
            if (first) {
                sink.key(vk, true);
            }
        } else if (event.getAction() == KeyEvent.ACTION_UP) {
            Integer sent = held.remove(physical);
            if (sent != null && !held.containsValue(sent)) {
                sink.key(sent, false);
            }
        }
        return true;
    }

    void tap(int vk) {
        sink.key(vk, true);
        sink.key(vk, false);
    }

    void release() {
        handler.removeCallbacks(showMenu);
        pending = Long.MIN_VALUE;
        for (int vk : new java.util.HashSet<>(held.values())) {
            sink.key(vk, false);
        }
        held.clear();
    }
}
