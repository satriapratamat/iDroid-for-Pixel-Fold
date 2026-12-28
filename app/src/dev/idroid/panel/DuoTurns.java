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
 * On a Pixel Fold (gen 1) the Duo's own panels do not fit: its outer screen is 1080 x 2092
 * (1.94 tall) against the Duo outer panel's 1398 x 2034 (1.46), and its inner screen is
 * 1840 x 2208 (1.20, landscape-native, held like a book) against the Duo inner panel's
 * 2007 x 2853 (1.42). Fitting the Duo's panels there would leave black bars on every side
 * (a quarter of the folded screen, a fifth of the unfolded). So on that phone the Duo is
 * served the host's own geometry instead (pixelFoldPanel): the fork's Pixel Fold presets
 * (PhoneDisplay.PIXEL_FOLD_OUTER/INNER at 3x), which fill the panel. The firmware identity
 * stays the Duo's (iPhone19,4, arm64e_x1, its device tree's panels); only the sizes iOS is
 * told to draw at boot change, via --phone-display (outer) and --panel2 (inner).
 */
final class DuoTurns {
    /**
     * The panels' widths in inches (460 pixels an inch) and in points, the measures a screen's
     * shorter side is held against (unfoldedScreen).
     */
    private static final float OUTER_INCHES = 1398 / 460f, INNER_INCHES = 2007 / 460f;
    private static final int OUTER_POINTS = 466, INNER_POINTS = 669;

    /**
     * The panels a Duo draws on a Pixel Fold (gen 1), in pixels, stored portrait as the Duo's
     * own panels are (the inner one is shown a quarter turn from there): the fork's Pixel Fold
     * presets at 3x, outer 360 x 698 pt (1080 x 2094) and inner 612 x 734 pt (1836 x 2202).
     * The outer is 2 pixels taller than the host's 2092, and the inner, turned, is 2202 x 1836
     * against the host's 2208 x 1840: both within a percent, so PanelView fills the screen.
     */
    static final int[] PIXEL_FOLD_OUTER = {1080, 2094}, PIXEL_FOLD_INNER = {1836, 2202};

    private DuoTurns() {}

    /**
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
     * Whether the host is a Pixel Fold (gen 1): its model name, or, where a ROM reports
     * another, the physical size of either of its screens in either orientation (1080 x 2092
     * cover, 1840 x 2208 inner). No other shipping phone has the inner size; the cover size
     * is the Fold's too. Other foldables (a Pixel 10 Pro Fold's 2076 x 2152 / 1080 x 2364)
     * answer false and keep the Duo's own panels.
     */
    static boolean isPixelFold(String model, int width, int height) {
        if ("Pixel Fold".equals(model)) return true;
        int shortSide = Math.min(width, height), longSide = Math.max(width, height);
        return shortSide == 1080 && longSide == 2092 || shortSide == 1840 && longSide == 2208;
    }

    /**
     * The panel a Duo draws on a Pixel Fold (gen 1) for the screen in use: the host's own
     * geometry (PIXEL_FOLD_INNER unfolded, PIXEL_FOLD_OUTER folded), stored portrait as the
     * Duo's own panels are. On any other foldable this is not used: the Duo's own panels.
     */
    static int[] pixelFoldPanel(boolean unfolded) {
        return unfolded ? PIXEL_FOLD_INNER : PIXEL_FOLD_OUTER;
    }

    /**
     * Whether a panel fills its host screen with no letterboxing: their shapes agree within
     * a percent, the tolerance PanelView allows a Duo's picture (width / 80) before it
     * stretches it to the screen. The panel and the host are given as shown (turned alike):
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
