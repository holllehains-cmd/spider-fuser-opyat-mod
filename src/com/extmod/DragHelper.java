package com.extmod;

import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

/**
 * Attach to any view to make it freely draggable within its parent.
 * Usage: DragHelper.attach(view);
 */
public class DragHelper implements View.OnTouchListener {

    private float dX, dY;
    private boolean dragging = false;

    public static void attach(View v) {
        DragHelper h = new DragHelper();
        v.setOnTouchListener(h);
    }

    @Override
    public boolean onTouch(View v, MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                dX = v.getX() - e.getRawX();
                dY = v.getY() - e.getRawY();
                dragging = false;
                return true;

            case MotionEvent.ACTION_MOVE:
                float nx = e.getRawX() + dX;
                float ny = e.getRawY() + dY;

                // Clamp inside parent
                ViewGroup parent = (ViewGroup) v.getParent();
                if (parent != null) {
                    nx = Math.max(0, Math.min(nx, parent.getWidth()  - v.getWidth()));
                    ny = Math.max(0, Math.min(ny, parent.getHeight() - v.getHeight()));
                }

                v.setX(nx);
                v.setY(ny);
                dragging = true;
                return true;

            case MotionEvent.ACTION_UP:
                // If barely moved — treat as click, fire performClick
                if (!dragging) v.performClick();
                return true;
        }
        return false;
    }
}
