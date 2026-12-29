// SPDX-License-Identifier: GPL-3.0-or-later
package dev.idroid.panel;

/**
 * Which of an iPhone Duo's panels a foldable's screen shows, and which way its picture lies
 * there (DuoDisplay), apart from Android.
 *
 * Held upright and open like a book, a Duo is upright and its inner panel lies on its side, wide
 * (the device tree's display1 has display-rotation 270): iOS draws the inner panel's picture a
 * quarter turn from the device. An unfolded Android screen held the same way is at the rotation
 * its sizes say. Along the hinge it is as long as the folded screen is: where that is its height
 * (a Xiaomi MIX Fold 4's, 2224 x 2488 beside 1080 x 2520; a Pixel 10 Pro Fold's), it is held so
 * its own way up (rotation 0); where its width (a Xiaomi 18 Fold's, 1672 x 2364 beside
 * 1168 x 1712), a quarter turn from it (rotation 270, as that one turns to be held so).
 *
 * The Duo's panels are its own on every host (DuoDisplay): 1398 x 2034 outer, 2007 x 2853
 * inner, both at 460 ppi and @3x, or at 2x where the user chose that scale (DuoDisplay:
 * 932 x 1356 / 1338 x 1902, the same points). Serving a host's own geometry instead was
 * tried on the Pixel Fold (gen 1) and failed on hardware — SpringBoard laid the unfolded
 * screen out as a portrait grid rotated onto a landscape screen, widgets overlapping icons —
 * so the Duo's own panels are served in points. PanelView fits them into the host screens
 * by default (the letterbox bars are filled with blurred wallpaper, PanelView.drawFill);
 * with Fill screen on it fills instead, at a uniform scale with the picture cropped on its
 * left only, so the right-hand dock and vertical status bar stay whole. Stretching the
 * picture to fill was tried (v5) and reverted: it made circles and text about 16%
 * narrower, which read as the display shrinking.
 *
 * The inner-only Duo does not use pictureTurns/bookTurns below: with one panel there is
 * no second panel to turn against, so it uses innerOnlyPictureTurns/innerOnlyDeviceTurns.
 * pictureTurns and bookTurns are kept, tested, for a future two-panel Duo.
 */
final class DuoTurns {
    /**
     * The panels' widths in inches (460 pixels an inch) and in points, the measures a screen's
     * shorter side is held against (unfoldedScreen).
     */
    private static final float OUTER_INCHES = 1398 / 460f, INNER_INCHES = 2007 / 460f;
    private static final int OUTER_POINTS = 466, INNER_POINTS = 669;

    private DuoTurns() {}

    /**
     * The inner-only Duo's picture and device turns (DuoDisplay): the inner panel is now
     * the only display (display0), so there is no second panel mounted a quarter turn
     * from the device and no book to hold it against. The picture follows the screen's
     * own turns, as a phone's does, and iOS is told the same turns — picture, touch
     * and the device iOS is told can never disagree about which way is up.
     *
     * The old -1 in pictureTurns and +1 in deviceTurns compensated for display1's
     * display-rotation 270, which went with the dispsec node when the outer panel
     * was dropped: iOS no longer applies that rotation, so keeping the compensation
     * put the unfolded picture a quarter turn from the screen (sideways, touch
     * dead), and because pictureTurns and deviceTurns each re-read which screen
     * was in use, a fold/unfold cycle could leave them a half turn apart
     * (upside down, touch dead). The folded screen already used the screen's
     * own turns and was upright; the unfolded one now does the same. The panel
     * itself stays 2007 x 2853 portrait in the framebuffer: landscape comes
     * from the turns, as on a portrait phone, not from swapping the panel
     * spec (2853 x 2007 needs no configure_display exception, and none is made).
     */
    static int innerOnlyPictureTurns(int screenTurns) {
        return screenTurns & 3;
    }

    static int innerOnlyDeviceTurns(int pictureTurns) {
        return pictureTurns & 3;
    }    /**
     * Whether a screen is a foldable's unfolded one, to show the inner panel: its shorter side
     * (`shorterPixels`) nearer to the inner panel's width than to the outer's. In inches, at its
     * pixels an inch (`dpi`); where those are not known (0 or less), in points at the device's
     * own density (`stableDensity`, DENSITY_DEVICE_STABLE). Neither moves with Android's display
     * size, which lays the screen out at another density (a Xiaomi 18 Fold's unfolded screen,
     * 1672 pixels across, is 608 points at its own 440 dpi and 557 at 480).
     */
    static boolean unfoldedScreen(int shorterPixels, float dpi, int stableDensity) {
        if (dpi > 0f) return shorterPixels / dpi * 2 > OUTER_INCHES + INNER_INCHES;
        if (stableDensity <= 0) return false;
        return shorterPixels * 160f / stableDensity * 2 > OUTER_POINTS + INNER_POINTS;
    }

    /**
     * Whether a panel fills its host screen with no letterboxing: their shapes agree within
     * a percent, the tolerance PanelView allows a Duo's picture (width / 80) before it
     * stretches it to the screen with Display Fill; without that it letterboxes. The panel and the host are given as shown (turned alike):
     * the inner panel, shown a quarter turn, is passed turned (2202 x 1836 on a Pixel Fold).
     */
    static boolean panelFillsHost(int panelWidth, int panelHeight, int hostWidth, int hostHeight) {
        if (panelWidth <= 0 || panelHeight <= 0 || hostWidth <= 0 || hostHeight <= 0) return false;
        float panel = (float) panelWidth / panelHeight, host = (float) hostWidth / hostHeight;
        return Math.abs(panel - host) <= host / 100f;
    }

    /**
     * The unfolded screen's quarter turns held open like a book, as PanelView counts them (from
     * portrait: a screen whose own way up is landscape is a quarter turn at Surface.ROTATION_0),
     * from its sides its own way up and the folded screen's longer side (any one length unit).
     * Where the folded screen's is not known yet (0 or less), its shape says: a near square one
     * (long side under 1.25 of the short: a MIX Fold 4's, a Pixel 10 Pro Fold's) is held its own
     * way up, a longer one (a Xiaomi 18 Fold's, 1.41) a quarter turn from it.
     */
    static int bookTurns(float unfoldedWidth, float unfoldedHeight, float foldedLong) {
        if (!(unfoldedWidth > 0f) || !(unfoldedHeight > 0f)) return 3;
        int rotation;
        if (foldedLong > 0f)
            rotation = Math.abs(unfoldedHeight - foldedLong) <= Math.abs(unfoldedWidth - foldedLong) ? 0 : 3;
        else
            rotation = Math.max(unfoldedWidth, unfoldedHeight) < 1.25f * Math.min(unfoldedWidth, unfoldedHeight)
                    ? 0 : 3;
        return unfoldedWidth > unfoldedHeight ? (rotation + 1) & 3 : rotation;
    }

    /**
     * The quarter turns the panel's picture is shown at on the screen (as PanelView takes them),
     * for the screen's own (`screenTurns`): those, but for the inner panel on the unfolded screen
     * (`unfoldedScreen`), whose picture lies a quarter turn from the book-held device
     * (`bookTurns`). iOS is told the device's turns from these (PanelLink): the picture's, and a
     * quarter turn more for the inner panel's.
     */
    static int pictureTurns(int screenTurns, boolean unfoldedScreen, int bookTurns) {
        if (!unfoldedScreen) return screenTurns & 3;
        return (screenTurns - bookTurns - 1) & 3;
    }
}
