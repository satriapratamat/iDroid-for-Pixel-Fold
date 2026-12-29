// SPDX-License-Identifier: GPL-3.0-or-later
package dev.idroid.panel;

import android.content.Context;
import android.hardware.display.DisplayManager;
import android.util.DisplayMetrics;
import android.view.Display;

/**
 * The iPhone Duo's inner panel only (2007 x 2853, 669 x 951 pt, 460 ppi, @3x):
 * iOS is told of one display, the inner one, and the outer panel is dropped
 * entirely. Its layout never fit the Pixel Fold this is built for (the Fold's
 * punch hole is top-centre, the Duo's is in the right corner, and its outer
 * screen is taller), while the inner panel really matches the Duo's inner
 * screen — so the outer layout and the fold transition are gone by
 * construction, and with one fixed-size display the Duo gets the iPhone 14's
 * zero-copy --display path (Gpu), instead of every frame being copied
 * pixel-by-pixel over the panel link. Folded, the same inner layout is shown
 * fitted on the cover screen; Fill screen is unusable folded (it would crop
 * far more than the outer panel's 116 pt).
 *
 * The inner panel is served at 3x by default. 2x is not offered any more: on
 * Satria's phone at 2x the icons collide, while at 3x they fit — hardware
 * evidence, not theory — so the scale is fixed at 3x in this build, with
 * zero-copy doing the performance work instead of downscaling. A stored 2x
 * choice from an earlier build is clamped back to 3x (scale()). The points
 * never change with the scale, so SpringBoard's layout, dock and status bar
 * stay the Duo's own; only the pixels per point change. Kernel passes the
 * inner panel at boot as --phone-display (identity::configure_display accepts
 * the inner panel's odd 951 pt height as its one exception); the MobileGestalt
 * marker is dropped and rebuilt when the scale changes, as the phone's is.
 * PanelView fits the picture by default (wallpaper-filled bars, no letterbox
 * black), and with Fill screen on fills it at a uniform scale (no stretch,
 * no letterbox): the picture is cropped on its left, never on its right, so
 * the right-hand dock and the vertical status bar stay whole — on a Pixel
 * Fold that crops 148 pt from the inner picture's left.
 */
final class DuoDisplay {
    /** The Duo's panels in points, and their pixels at 3x (the identity's sizes). */
    static final int[] OUTER_POINTS = {466, 678}, INNER_POINTS = {669, 951};
    static final int[] OUTER = {1398, 2034}, INNER = {2007, 2853};
    /** The render scale, in the same prefs as the Duo's screen notes: 3, fixed in this build. */
    static final String SCALE = "scale";
    static final int DEFAULT_SCALE = 3;
    private DuoDisplay() {}

    /** The Duo's render scale: 3, fixed. A stored 2 from an earlier build is
     * ignored — at 2x the icons collide on the Fold (hardware evidence,
     * 2026-12-29), while at 3x they fit. */
    static int scale(Context c) {
        return DEFAULT_SCALE;
    }

    /** A panel's pixels at a scale, from its pixels at 3x. */
    static int[] atScale(int[] at3x, int scale) {
        return new int[] {at3x[0] * scale / 3, at3x[1] * scale / 3};
    }

    /** The inner panel at the chosen scale: the Duo's own, on every host. */
    static int[] innerPanel(Context c) {
        return atScale(INNER, scale(c));
    }

    /** The inner panel as ikernel's --phone-display spec ("2007x2853@3" by default). */
    static String innerSpec(Context c) {
        int[] p = innerPanel(c);
        return p[0] + "x" + p[1] + "@" + scale(c);
    }

    /** Whether ikernel.args already overrides the Duo's panels, which then win over the scale. */
    static boolean overrides(java.util.List<String> args) {
        for (String a : args)
            if ("--phone-display".equals(a) || "--panel2".equals(a) || "--panel".equals(a)) return true;
        return false;
    }

    /** Whether the Android screen in use is the unfolded one (DuoTurns.unfoldedScreen).
     * This is a host-screen detector now, for the picture's turns only — it no longer
     * chooses a panel, since the inner panel is shown on both screens. */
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

    /** The panel iOS shows now: the inner one, folded or unfolded. There is no
     * outer panel any more — the same inner layout is shown fitted on the
     * cover screen when the phone is folded. */
    static int[] shown(Context c) {
        return innerPanel(c);
    }

    /**
     * The quarter turns the inner panel's picture is shown at for the Android screen's own
     * (DuoTurns.innerOnlyPictureTurns), as PanelView takes them: the screen's own turns,
     * folded or unfolded. The old bookTurns inference is gone — it read which screen was
     * in use from prefs written at layout time, and could disagree with the screen in
     * use by the time the picture was told, which is what turned the unfolded picture
     * sideways and then upside down. The screen notes (unfolded-width, folded-long)
     * go with it; the scale prefs stay (Kernel reads the boot scale from them).
     */
    static int pictureTurns(Context c, int screenTurns) {
        return DuoTurns.innerOnlyPictureTurns(screenTurns);
    }

    /** Where the screen notes were (pictureTurns), and the render scale lives (Kernel). */
    static final String PREFS = "duo-display";

    /**
     * The device's quarter turns (as MotionSensors takes them) for the picture's (pictureTurns):
     * the same turns — the inner panel is the only display now, so there is no second
     * panel mounted a quarter turn from the device to add one for. The context is kept
     * for the callers (PanelLink re-tells the turns from the picture's, DuoDisplay).
     */
    static int deviceTurns(Context c, int pictureTurns) {
        return DuoTurns.innerOnlyDeviceTurns(pictureTurns);
    }
}
