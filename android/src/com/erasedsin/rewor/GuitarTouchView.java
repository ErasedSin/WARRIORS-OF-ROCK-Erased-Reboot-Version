package com.erasedsin.rewor;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;

import org.libsdl.app.SDLActivity;

/**
 * Guitar on the touch screen, drawn over the game. Every button holds a key of
 * the keyboard guitar (the keybind_* cvars that LauncherActivity writes to
 * re_wor.toml), so the game sees the same guitar it gets from a PC keyboard.
 * Frets at the bottom left, the strum bar at the right (top half up, bottom
 * half down), star power and whammy above it, back and start in the corners.
 * A finger can slide from fret to fret. Each new finger on the strum bar is a
 * new strum: when its key is already held by another finger it takes the other
 * direction, which the game also counts as a strum.
 */
public class GuitarTouchView extends View {

    private static final int[] FRET_KEYS = {
        KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_J,
        KeyEvent.KEYCODE_K, KeyEvent.KEYCODE_L
    };
    private static final int[] FRET_COLORS = {
        0xFF1FB33A, 0xFFD9262A, 0xFFF2CF1F, 0xFF2269D9, 0xFFF0801A
    };
    private static final int KEY_STRUM_UP = KeyEvent.KEYCODE_DPAD_UP;
    private static final int KEY_STRUM_DOWN = KeyEvent.KEYCODE_DPAD_DOWN;
    private static final int KEY_STAR = KeyEvent.KEYCODE_SPACE;
    private static final int KEY_WHAMMY = KeyEvent.KEYCODE_SEMICOLON;
    private static final int KEY_START = KeyEvent.KEYCODE_ENTER;
    private static final int KEY_BACK = KeyEvent.KEYCODE_ESCAPE;

    private static final int MAX_POINTERS = 10;
    private static final int NONE = -1;

    private static final int B_FRET0 = 0;
    private static final int B_STRUM = 5;
    private static final int B_STAR = 6;
    private static final int B_WHAMMY = 7;
    private static final int B_START = 8;
    private static final int B_BACK = 9;
    private static final int B_HIDE = 10;
    private static final int BUTTONS = 11;

    private final RectF[] rects = new RectF[BUTTONS];
    private final int[] pointerButton = new int[MAX_POINTERS];
    private final int[] pointerStrumKey = new int[MAX_POINTERS];
    private final boolean[] held = new boolean[256];
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean hidden = false;

    public GuitarTouchView(Context context) {
        super(context);
        for (int i = 0; i < BUTTONS; i++) {
            rects[i] = new RectF();
        }
        for (int i = 0; i < MAX_POINTERS; i++) {
            pointerButton[i] = NONE;
            pointerStrumKey[i] = NONE;
        }
        stroke.setStyle(Paint.Style.STROKE);
        text.setColor(Color.WHITE);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTypeface(Typeface.DEFAULT_BOLD);
        setHapticFeedbackEnabled(true);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        float gap = w * 0.008f;
        float left = w * 0.03f;
        float right = w * 0.60f;
        float fretW = (right - left) / 5f;
        for (int i = 0; i < 5; i++) {
            float x = left + i * fretW;
            rects[B_FRET0 + i].set(x + gap, h * 0.60f, x + fretW - gap, h * 0.97f);
        }
        rects[B_STRUM].set(w * 0.68f, h * 0.44f, w * 0.97f, h * 0.97f);
        rects[B_STAR].set(w * 0.68f, h * 0.24f, w * 0.82f, h * 0.40f);
        rects[B_WHAMMY].set(w * 0.83f, h * 0.24f, w * 0.97f, h * 0.40f);
        rects[B_BACK].set(w * 0.03f, h * 0.04f, w * 0.15f, h * 0.15f);
        rects[B_START].set(w * 0.85f, h * 0.04f, w * 0.97f, h * 0.15f);
        rects[B_HIDE].set(w * 0.45f, h * 0.04f, w * 0.55f, h * 0.13f);
        text.setTextSize(h * 0.045f);
        stroke.setStrokeWidth(Math.max(2f, h * 0.004f));
    }

    private int buttonAt(float x, float y) {
        if (hidden) {
            return rects[B_HIDE].contains(x, y) ? B_HIDE : NONE;
        }
        for (int i = 0; i < BUTTONS; i++) {
            if (rects[i].contains(x, y)) {
                return i;
            }
        }
        return NONE;
    }

    private static int keyOf(int button) {
        if (button >= B_FRET0 && button < B_FRET0 + 5) {
            return FRET_KEYS[button - B_FRET0];
        }
        switch (button) {
            case B_STAR: return KEY_STAR;
            case B_WHAMMY: return KEY_WHAMMY;
            case B_START: return KEY_START;
            case B_BACK: return KEY_BACK;
            default: return NONE;
        }
    }

    private boolean heldByOther(int key, int exceptPointer) {
        for (int p = 0; p < MAX_POINTERS; p++) {
            if (p == exceptPointer) {
                continue;
            }
            if (pointerStrumKey[p] == key) {
                return true;
            }
            if (pointerButton[p] != NONE && pointerButton[p] != B_STRUM
                    && keyOf(pointerButton[p]) == key) {
                return true;
            }
        }
        return false;
    }

    private void press(int key) {
        if (key != NONE && !held[key]) {
            held[key] = true;
            SDLActivity.onNativeKeyDown(key);
        }
    }

    private void release(int key, int pointer) {
        if (key != NONE && held[key] && !heldByOther(key, pointer)) {
            held[key] = false;
            SDLActivity.onNativeKeyUp(key);
        }
    }

    private void fingerDown(int pointer, float x, float y) {
        int button = buttonAt(x, y);
        pointerButton[pointer] = button;
        if (button == NONE) {
            return;
        }
        if (button == B_HIDE) {
            hidden = !hidden;
            if (hidden) {
                releaseAll();
            }
            invalidate();
            return;
        }
        if (button == B_STRUM) {
            int key = y < rects[B_STRUM].centerY() ? KEY_STRUM_UP : KEY_STRUM_DOWN;
            if (held[key]) {
                key = key == KEY_STRUM_UP ? KEY_STRUM_DOWN : KEY_STRUM_UP;
            }
            if (held[key]) {
                return;
            }
            pointerStrumKey[pointer] = key;
            press(key);
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        } else {
            press(keyOf(button));
        }
        invalidate();
    }

    private void fingerUp(int pointer) {
        int button = pointerButton[pointer];
        int strumKey = pointerStrumKey[pointer];
        pointerButton[pointer] = NONE;
        pointerStrumKey[pointer] = NONE;
        if (strumKey != NONE) {
            release(strumKey, pointer);
        } else if (button != NONE && button != B_HIDE) {
            release(keyOf(button), pointer);
        }
        invalidate();
    }

    private void fingerMove(int pointer, float x, float y) {
        int button = pointerButton[pointer];
        // Only the frets follow a sliding finger (hammer-ons, chords).
        if (button == NONE || button > B_FRET0 + 4) {
            return;
        }
        int now = buttonAt(x, y);
        if (now == button || now == NONE || now > B_FRET0 + 4) {
            return;
        }
        pointerButton[pointer] = now;
        release(keyOf(button), pointer);
        press(keyOf(now));
        invalidate();
    }

    private void releaseAll() {
        for (int p = 0; p < MAX_POINTERS; p++) {
            pointerButton[p] = NONE;
            pointerStrumKey[p] = NONE;
        }
        for (int k = 0; k < held.length; k++) {
            if (held[k]) {
                held[k] = false;
                SDLActivity.onNativeKeyUp(k);
            }
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        int index = event.getActionIndex();
        switch (action) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN: {
                int id = event.getPointerId(index);
                if (id < MAX_POINTERS) {
                    fingerDown(id, event.getX(index), event.getY(index));
                }
                break;
            }
            case MotionEvent.ACTION_MOVE:
                for (int i = 0; i < event.getPointerCount(); i++) {
                    int id = event.getPointerId(i);
                    if (id < MAX_POINTERS) {
                        fingerMove(id, event.getX(i), event.getY(i));
                    }
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP: {
                int id = event.getPointerId(index);
                if (id < MAX_POINTERS) {
                    fingerUp(id);
                }
                break;
            }
            case MotionEvent.ACTION_CANCEL:
                releaseAll();
                invalidate();
                break;
            default:
                break;
        }
        return true;
    }

    /** Lets go of every key, for example when the game goes to the background. */
    public void reset() {
        releaseAll();
        invalidate();
    }

    private boolean isDown(int button) {
        for (int p = 0; p < MAX_POINTERS; p++) {
            if (pointerButton[p] == button) {
                return true;
            }
        }
        return false;
    }

    private void drawButton(Canvas canvas, int button, int color, String label) {
        RectF r = rects[button];
        float radius = r.height() * 0.18f;
        boolean down = isDown(button);
        fill.setColor(color);
        fill.setAlpha(down ? 170 : 45);
        canvas.drawRoundRect(r, radius, radius, fill);
        stroke.setColor(color);
        stroke.setAlpha(down ? 255 : 130);
        canvas.drawRoundRect(r, radius, radius, stroke);
        if (label != null) {
            text.setAlpha(down ? 255 : 190);
            canvas.drawText(label, r.centerX(), r.centerY() - (text.ascent() + text.descent()) / 2f, text);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        drawButton(canvas, B_HIDE, 0xFF808080, hidden ? "◉" : "○");
        if (hidden) {
            return;
        }
        for (int i = 0; i < 5; i++) {
            drawButton(canvas, B_FRET0 + i, FRET_COLORS[i], null);
        }
        drawButton(canvas, B_STRUM, 0xFF9A9A9A, null);
        RectF s = rects[B_STRUM];
        stroke.setColor(Color.WHITE);
        stroke.setAlpha(110);
        canvas.drawLine(s.left + s.width() * 0.1f, s.centerY(), s.right - s.width() * 0.1f, s.centerY(), stroke);
        text.setAlpha(200);
        canvas.drawText("▲", s.centerX(), s.top + s.height() * 0.30f, text);
        canvas.drawText("▼", s.centerX(), s.top + s.height() * 0.80f, text);
        drawButton(canvas, B_STAR, 0xFF39C6E6, "STAR");
        drawButton(canvas, B_WHAMMY, 0xFFB45AE6, "WHAMMY");
        drawButton(canvas, B_BACK, 0xFFB0B0B0, "◀");
        drawButton(canvas, B_START, 0xFFB0B0B0, "START");
    }
}
