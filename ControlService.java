package com.me.jarvis;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.os.Bundle;
import android.util.DisplayMetrics;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.List;

public class ControlService extends AccessibilityService {
    static volatile ControlService instance;
    private static final String[] MONEY = {"mpesa", "safaricom", "bank", "wallet", "com.android.stk"};

    @Override protected void onServiceConnected() { instance = this; }
    @Override public void onDestroy() { instance = null; super.onDestroy(); }
    @Override public void onAccessibilityEvent(AccessibilityEvent event) {}
    @Override public void onInterrupt() {}

    /** True when a money app is in front, or when we cannot tell. */
    private boolean unsafeScreen() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null || root.getPackageName() == null) return true;
        String pkg = root.getPackageName().toString().toLowerCase();
        for (String m : MONEY) if (pkg.contains(m)) return true;
        return false;
    }

    String run(Command c) {
        switch (c.action) {
            case "home": performGlobalAction(GLOBAL_ACTION_HOME); return "Home";
            case "back": performGlobalAction(GLOBAL_ACTION_BACK); return "Back";
            case "recents": performGlobalAction(GLOBAL_ACTION_RECENTS); return "Recent apps";
            case "notifications": performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS); return "Notifications";
            case "lock": performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN); return "Locked";
            default: break;
        }
        if (unsafeScreen()) return "Blocked on this screen";
        if (c.action.equals("down")) return swipe(0.75f, 0.25f);
        if (c.action.equals("up")) return swipe(0.25f, 0.75f);
        if (c.action.equals("tap")) return tap(c.arg);
        if (c.action.equals("type")) return type(c.arg);
        return "I don't know that command";
    }

    private String swipe(float from, float to) {
        DisplayMetrics d = getResources().getDisplayMetrics();
        Path p = new Path();
        p.moveTo(d.widthPixels / 2f, d.heightPixels * from);
        p.lineTo(d.widthPixels / 2f, d.heightPixels * to);
        dispatchGesture(new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(p, 0, 300)).build(), null, null);
        return "Scrolled";
    }

    private String tap(String label) {
        List<AccessibilityNodeInfo> found = getRootInActiveWindow().findAccessibilityNodeInfosByText(label);
        for (AccessibilityNodeInfo node : found) {
            for (AccessibilityNodeInfo n = node; n != null; n = n.getParent()) {
                if (n.isClickable() && n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return "Tapped " + label;
            }
        }
        return "Can't see " + label;
    }

    private String type(String text) {
        AccessibilityNodeInfo box = getRootInActiveWindow().findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (box == null || box.isPassword()) return "Tap a normal text box first";
        Bundle b = new Bundle();
        b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        box.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b);
        return "Typed";
    }
}
