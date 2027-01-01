// SPDX-License-Identifier: GPL-3.0-or-later
package dev.idroid.panel;

import android.content.Context;
import android.hardware.display.DisplayManager;
import android.util.DisplayMetrics;
import android.view.Display;

/**
 * The iPhone Duo's two panels (the device tree's display0 and display1): the outer one,
 * 1398 x 2034, and the inner one it unfolds to, 2007 x 2853, both at 460 pixels an inch and @3x.
 * iOS has both from boot on (fwprep's identity) and moves to the one the hinge says
 * (MainActivity tells it the foldable's hinge and screen in use, DuoHinge), as the Duo does.
 * Each keeps the Duo's own size in points: SpringBoard knows the Duo's screens by their sizes
 * in points (SpringBoardHome's screen type, from the main screen's), and lays out its Home
 * Screen, Dock and status bar for them; a panel of the Android screen's shape is another
 * screen to it, laid out for no device at all. The Android screens' shapes are within a percent of the panels'.
 *
 * That was tried on a Pixel Fold (gen 1) and failed on hardware: its screens are nowhere near
 * the Duo's (its outer 1.94 tall against the Duo outer's 1.46, its inner 1.20 against the
 * Duo inner's 1.42), so serving the host's own geometry (360 x 698 / 612 x 734 pt) made
 * SpringBoard lay the unfolded screen out as a portrait iPhone grid rotated onto a landscape
 * screen: widgets overlapped icons, the right edge was cut off, Settings blanked on the
 * right, and the fold transition never settled into a Duo layout.
 *
 * The Duo is served its own panels in points everywhere, but at a backing scale the user
 * chooses, like the iPhone 14's Rendering quality (PhoneDisplay): 2x by default, so it is
 * lighter — the inner panel draws 1338 x 1902 (2.54M px) instead of 2007 x 2853 (5.73M px),
 * the outer 932 x 1356 (1.26M px) instead of 1398 x 2034 — and 3x where the user asks for
 * it in Settings. The points never change with the scale, so SpringBoard's layout, dock
 * and status bar stay the Duo's own at either scale; only the pixels per point change.
 * Kernel passes the scaled panels at boot (--phone-display for the outer, --panel2 for the
 * inner); identity::configure_display accepts the Duo's outer point width (466) at either
 * scale, and the inner (669 pt, 951 pt tall, odd) goes as --panel2, which takes pixels only.
 * PanelView fits the picture by default (wallpaper-filled bars, no letterbox black), and
 * with Fill screen on fills it edge to edge with no crop: the whole stock Duo layout stays
 * visible — widgets on the left, app icons on the right, dock and status bar whole — at the
 * price of a stretch to the screen's shape, about 18% wider on the inner screen.
 */
final class DuoDisplay {
    /** The Duo's panels in points, and their pixels at 3x (the identity's sizes). */
    static final int[] OUTER_POINTS = {466, 678}, INNER_POINTS = {669, 951};
    static final int[] OUTER = {1398, 2034}, INNER = {2007, 2853};
    /** Optional Pixel Fold gen 1 5:6 inner panel (669 x 803 pt): 2007x2409 at 3x, 1338x1606 at 2x. */
    static final int[] INNER_FOLD_56_AT3X = {2007, 2409};
    /** The render scale, in the same prefs as the Duo's screen notes: 2 by default, 3 where chosen. */
    static final String SCALE = "scale";
    static final String INNER_FOLD_56 = "inner_fold_56";
    static final int DEFAULT_SCALE = 2;
    private DuoDisplay() {}

    /** The Duo's render scale: 2 by default, 3 where the user chose it in Settings. */
    static int scale(Context c) {
        int s = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(SCALE, DEFAULT_SCALE);
        return s == 3 ? 3 : 2;
    }

    /** Whether the experimental Pixel Fold 5:6 inner panel ratio is enabled. */
    static boolean fold56(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(INNER_FOLD_56, false);
    }

    /** A panel's pixels at a scale, from its pixels at 3x. */
    static int[] atScale(int[] at3x, int scale) {
        return new int[] {at3x[0] * scale / 3, at3x[1] * scale / 3};
    }

    /** The outer panel at the chosen scale: the Duo's own, on every host. */
    static int[] outerPanel(Context c) {
        return atScale(OUTER, scale(c));
    }

    /** The inner panel at the chosen scale: the Duo's own, or 5:6 when enabled. */
    static int[] innerPanel(Context c) {
        return atScale(fold56(c) ? INNER_FOLD_56_AT3X : INNER, scale(c));
    }

    /** The outer panel as ikernel's --phone-display spec ("932x1356@2" by default). */
    static String outerSpec(Context c) {
        int[] p = outerPanel(c);
        return p[0] + "x" + p[1] + "@" + scale(c);
    }

    /** The inner panel as ikernel's --panel2 spec ("1338x1902" by default). */
    static String innerSpec(Context c) {
        int[] p = innerPanel(c);
        return p[0] + "x" + p[1];
    }

    /**
     * Whether ikernel.args already sets the outer panel, which then wins over the scale:
     * --phone-display sets it as the identity's display, --panel as the kernel's own
     * panel size. Either says nothing about the inner panel, so it does not stop the
     * app passing --panel2 for that one.
     */
    static boolean overridesOuter(java.util.List<String> args) {
        for (String a : args)
            if ("--phone-display".equals(a) || "--panel".equals(a)) return true;
        return false;
    }

    /** Whether ikernel.args already sets the inner panel (--panel2), which then wins over the scale. */
    static boolean overridesInner(java.util.List<String> args) {
        for (String a : args)
            if ("--panel2".equals(a)) return true;
        return false;
    }

    /** Whether the screen in use is the unfolded one (DuoTurns.unfoldedScreen). */
    static boolean onUnfoldedScreen(Context c) {
        DisplayManager dm = c.getSystemService(DisplayManager.class);
        Display shown = dm != null ? dm.getDisplay(Display.DEFAULT_DISPLAY) : null;
        DisplayMetrics m = new DisplayMetrics();
        if (shown != null) shown.getRealMetrics(m);
        else m = c.getResources().getDisplayMetrics();
        Display.Mode mode = shown != null ? shown.getMode() : null;
        int shorter = mode != null && mode.getPhysicalWidth() > 0 && mode.getPhysicalHeight() > 0
                ? Math.min(mode.getPhysicalWidth(), mode.getPhysicalHeight()) : Math.min(m.widthPixels, m.heightPixels);
        int density = DisplayMetrics.DENSITY_DEVICE_STABLE > 0 ? DisplayMetrics.DENSITY_DEVICE_STABLE : m.densityDpi;
        return DuoTurns.unfoldedScreen(shorter, (m.xdpi + m.ydpi) / 2f, density);
    }

    /** The panel iOS shows now: the inner one on the unfolded screen, the outer one on the folded. */
    static int[] shown(Context c) {
        return onUnfoldedScreen(c) ? innerPanel(c) : outerPanel(c);
    }

    /**
     * The quarter turns the picture is shown at for the Android screen's own (DuoTurns), as
     * PanelView takes them. Notes the size of the screen in use, its own way up, as it goes: the
     * unfolded one's turns held like a book are found from both (the folded one's not seen yet,
     * from the unfolded one's shape).
     */
    static int pictureTurns(Context c, int screenTurns) {
        boolean unfolded = onUnfoldedScreen(c);
        float[] in = naturalInches(c);
        android.content.SharedPreferences prefs = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (in != null) {  // written where it changed only: this runs at every layout
            if (unfolded && (prefs.getFloat(UNFOLDED_WIDTH, 0f) != in[0]
                    || prefs.getFloat(UNFOLDED_HEIGHT, 0f) != in[1]))
                prefs.edit().putFloat(UNFOLDED_WIDTH, in[0]).putFloat(UNFOLDED_HEIGHT, in[1]).apply();
            else if (!unfolded && prefs.getFloat(FOLDED_LONG, 0f) != Math.max(in[0], in[1]))
                prefs.edit().putFloat(FOLDED_LONG, Math.max(in[0], in[1])).apply();
        }
        int book = DuoTurns.bookTurns(prefs.getFloat(UNFOLDED_WIDTH, 0f), prefs.getFloat(UNFOLDED_HEIGHT, 0f),
                prefs.getFloat(FOLDED_LONG, 0f));
        return DuoTurns.pictureTurns(screenTurns, unfolded, book);
    }

    /** Where the screens' sizes are noted (pictureTurns), and the render scale lives (Kernel). */
    static final String PREFS = "duo-display", UNFOLDED_WIDTH = "unfolded-width",
            UNFOLDED_HEIGHT = "unfolded-height", FOLDED_LONG = "folded-long";

    /** The screen in use's sides its own way up, in inches; null where not known. */
    private static float[] naturalInches(Context c) {
        DisplayManager dm = c.getSystemService(DisplayManager.class);
        Display d = dm != null ? dm.getDisplay(Display.DEFAULT_DISPLAY) : null;
        Display.Mode mode = d != null ? d.getMode() : null;
        if (mode == null || mode.getPhysicalWidth() <= 0 || mode.getPhysicalHeight() <= 0) return null;
        DisplayMetrics m = new DisplayMetrics();
        d.getRealMetrics(m);
        float dpi = (m.xdpi + m.ydpi) / 2f;
        if (!(dpi > 0f)) dpi = m.densityDpi;
        if (!(dpi > 0f)) return null;
        return new float[] {mode.getPhysicalWidth() / dpi, mode.getPhysicalHeight() / dpi};
    }

    /**
     * The device's quarter turns (as MotionSensors takes them) for the picture's (pictureTurns):
     * a quarter turn more with the inner panel shown, which is mounted so from the device.
     */
    static int deviceTurns(Context c, int pictureTurns) {
        return onUnfoldedScreen(c) ? (pictureTurns + 1) & 3 : pictureTurns;
    }
}
