// SPDX-License-Identifier: GPL-3.0-or-later
package dev.idroid.panel;

/** The phone's logical size and the pixels drawn per point, fixed for one boot. */
final class PhoneDisplay {
    static final String PREFS = "phone-display", WIDTH = "points", SCALE = "scale";
    static final String PIXEL_PERFECT = "pixel-perfect", IMMERSIVE = "immersive";
    static final String FIT_FOLDABLE = "fit-foldable", DISPLAY_FILL = "display-fill";
    /** The Duo's screen fit: fill edge-to-edge, fit with black bars, or fit with the live backdrop. */
    static final String DISPLAY_FIT = "display-fit";
    static final String FIT_FILL = "fill", FIT_BLANK = "blank", FIT_LIVE = "live";

    /** The Duo's screen fit from its Settings choice. Migrates the old Fill switch once: on
     *  -> fill, off -> live (the wallpaper-filled bars it showed). Unknown values fall back
     *  to live. The iPhone 14 keeps the boolean switch; it never reads this key. */
    static String displayFit(android.content.SharedPreferences prefs) {
        String fit = prefs.getString(DISPLAY_FIT, null);
        if (fit == null) {
            fit = prefs.getBoolean(DISPLAY_FILL, false) ? FIT_FILL : FIT_LIVE;
            prefs.edit().putString(DISPLAY_FIT, fit).apply();
            return fit;
        }
        return FIT_FILL.equals(fit) || FIT_BLANK.equals(fit) ? fit : FIT_LIVE;
    }
    static final float TALL_MAX = 5f / 2;
    // 11:10 accommodates Pixel Fold gen 1 inner (6:5 = 1.2) including a persistent gesture bar,
    // while keeping square/landscape panels rejected until the user opts in via Fit foldable screens.
    static final float SHORT_MIN = 11f / 10;
    // Physical portrait dimensions for Google Pixel Fold (gen 1) cover and inner displays.
    static final int PIXEL_FOLD_OUTER_WIDTH = 1080, PIXEL_FOLD_OUTER_HEIGHT = 2092;
    static final int PIXEL_FOLD_INNER_WIDTH = 1840, PIXEL_FOLD_INNER_HEIGHT = 2208;
    static final int AUTO = -1, IPHONE_14 = -2, PIXEL_FOLD_OUTER = -3, PIXEL_FOLD_INNER = -4;
    static final int DEFAULT_WIDTH = AUTO, DEFAULT_SCALE = AUTO;
    // 360 pt at 3x is 1080 pixels wide: on the many 1080 x 2340 (19.5:9) phones, such as the
    // Galaxy A56, the tall-screen height below makes it exactly the panel's resolution, so iOS
    // draws no more pixels than the screen has. 612 pt at 3x is 1836 px wide for the Pixel Fold
    // gen 1 inner display (1840 x 2208). kernel/identity.cpp accepts the same widths.
    static final int[] WIDTHS = {320, 346, 360, 390, 406, 460, 520, 612};
    private final int shortSide, longSide, usableHeight;
    private final boolean fillTall, fitFoldable;
    final int requestedWidth, points, quality, scale, width, height;

    PhoneDisplay(int requested, int quality) {
        this(requested, quality, false);
    }

    PhoneDisplay(int requested, int quality, boolean prefer2x) {
        this(requested, quality, prefer2x, 0, 0);
    }

    PhoneDisplay(int requested, int quality, boolean prefer2x, int shortSide, int longSide) {
        this(requested, quality, prefer2x, shortSide, longSide, 0);
    }

    PhoneDisplay(int requested, int quality, boolean prefer2x, int shortSide, int longSide, int navigation) {
        this(requested, quality, prefer2x, shortSide, longSide, navigation, false);
    }

    PhoneDisplay(int requested, int quality, boolean prefer2x, int shortSide, int longSide,
                 int navigation, boolean fillTall) {
        this(requested, quality, prefer2x, shortSide, longSide, navigation, fillTall, false);
    }

    PhoneDisplay(int requested, int quality, boolean saving, int shortSide, int longSide,
                 int navigation, boolean fillTall, boolean fitFoldable) {
        this.shortSide = shortSide;
        this.longSide = longSide;
        this.fillTall = fillTall;
        this.fitFoldable = fitFoldable;
        // Keep Auto's width tied to the physical panel. Only the aspect extension
        // uses the room left by MainActivity.aboveNavigationBar, down to the stock aspect
        // (or SHORT_MIN when fitFoldable is enabled). Immersive still subtracts that inset
        // when the panel is taller than 22.5:9, then the ceiling is applied to the usable ratio.
        usableHeight = navigationRoom(shortSide, longSide, navigation, fillTall, fitFoldable)
                ? longSide - navigation : longSide;
        this.quality = quality == AUTO || quality == 2 ? quality : 3;
        scale = this.quality == AUTO ? (saving ? 2 : 3) : this.quality;
        float ratio = shortSide > 0 ? (float) usableHeight / shortSide : 0;
        if (requested == IPHONE_14) {
            // Some apps estimate keyboard height from a table of known screen sizes.
            // A 390 pt width alone can still be taller than the iPhone 14 (#3834).
            requestedWidth = IPHONE_14;
            points = 390;
        } else if (requested == PIXEL_FOLD_OUTER) {
            requestedWidth = PIXEL_FOLD_OUTER;
            points = 360;
        } else if (requested == PIXEL_FOLD_INNER) {
            requestedWidth = PIXEL_FOLD_INNER;
            points = 612;
        } else if (requested == AUTO) {
            requestedWidth = AUTO;
            points = autoPoints(shortSide, longSide, scale, fillTall, fitFoldable);
        } else {
            int valid = 390;
            for (int w : WIDTHS) if (w == requested) valid = w;
            requestedWidth = valid;
            points = valid;
        }
        width = points * scale;
        // Round in points first so both backing scales have the same layout and even pixels.
        // Extend the iPhone layout on tall phones, up to 22.5:9 when Immersive is on.
        // When fitFoldable is on, also adapt shorter/wider screens down to 11:10 (e.g. Pixel Fold
        // outer 17.4:9 and inner 6:5).
        float minRatio = fitFoldable ? SHORT_MIN : 844f / 390;
        if (requested == PIXEL_FOLD_OUTER) {
            height = 2 * Math.round(points * ((float) PIXEL_FOLD_OUTER_HEIGHT / PIXEL_FOLD_OUTER_WIDTH) / 2) * scale;
        } else if (requested == PIXEL_FOLD_INNER) {
            height = 2 * Math.round(points * ((float) PIXEL_FOLD_INNER_HEIGHT / PIXEL_FOLD_INNER_WIDTH) / 2) * scale;
        } else if (requested == IPHONE_14) {
            // The iPhone 14 preset stays 390 × 844 pt even when Immersive or foldable fitting is on.
            height = 844 * scale;
        } else {
            if (fillTall && ratio > 21f / 9) ratio = Math.min(ratio, TALL_MAX);
            else if (fitFoldable && ratio > 0 && ratio < minRatio) ratio = minRatio;
            else if (ratio < minRatio || ratio > 21f / 9) ratio = 844f / 390;
            height = 2 * Math.round(points * ratio / 2) * scale;
        }
    }

    /** How an Auto width choice relates to the host panel's physical dimensions. */
    enum AutoFit { NATIVE, FITS, MIN_WIDTH, FALLBACK }

    /**
     * Picks the largest stock-or-smaller width (<= 390 pt) whose rendered pixels fit within the
     * host panel's short side so iOS does not supersample above the physical screen (e.g. 360 pt
     * -> 1080x2340@3 on 1080p phones instead of 1170x2538@3). When no supported width fits at the
     * selected scale (e.g. 720p at 3x), falls back to the smallest supported width (320 pt) while
     * preserving the caller's quality choice; {@link #autoFit()} identifies that fallback.
     * Falls back to 390 pt when panel dimensions are unknown or non-phone aspect (tablets / foldables).
     */
    static int autoPoints(int shortSide, int longSide, int scale) {
        return autoPoints(shortSide, longSide, scale, false);
    }

    static int autoPoints(int shortSide, int longSide, int scale, boolean fillTall) {
        return autoPoints(shortSide, longSide, scale, fillTall, false);
    }

    static int autoPoints(int shortSide, int longSide, int scale, boolean fillTall, boolean fitFoldable) {
        if (!phoneAspect(shortSide, longSide, fillTall, fitFoldable) || scale <= 0) return 390;
        float ratio = (float) longSide / shortSide;
        // On foldable inner / tablet-shaped screens (ratio < 1.6), allow wider point sizes up to
        // the panel width so the guest keeps enough vertical room for sheets and keyboards.
        int maxWidth = fitFoldable && ratio < 1.6f ? WIDTHS[WIDTHS.length - 1] : 390;
        int best = WIDTHS[0];
        for (int w : WIDTHS) {
            if (w <= maxWidth && w * scale <= shortSide) best = w;
        }
        return best;
    }

    private static boolean phoneAspect(int shortSide, int longSide, boolean fillTall, boolean fitFoldable) {
        if (shortSide <= 0 || longSide <= 0) return false;
        float ratio = (float) longSide / shortSide;
        float minRatio = fitFoldable ? SHORT_MIN : 844f / 390;
        return ratio >= minRatio && ratio <= (fillTall ? TALL_MAX : 21f / 9);
    }

    /** The gesture bar sits in a phone-shaped panel whose layout can use the space above it.
     * Immersive includes a panel above {@link #TALL_MAX}; the ceiling is applied after the inset. */
    private static boolean navigationRoom(int shortSide, int longSide, int navigation,
                                          boolean fillTall, boolean fitFoldable) {
        if (shortSide <= 0 || navigation <= 0 || navigation >= longSide) return false;
        float ratio = (float) longSide / shortSide;
        float minRatio = fitFoldable ? SHORT_MIN : 844f / 390;
        if (ratio < minRatio) return false;
        return fillTall || ratio <= 21f / 9;
    }

    /**
     * The camera hole in the middle of the panel's top edge as "centre,width,height" in the
     * guest's points, the centre from the top; or null: there is none, or a picture of this shape
     * does not reach the panel's top edge. The hole and the panel are in the same pixels, turned
     * by `turns` quarters (Display.getRotation); `navigation` of them at the panel's bottom edge
     * are Android's bar. A hole that reaches the edge is a drop, or reported up to it: the
     * camera is the round end of it. `window` says top..bottom is a rectangle the cutout's own
     * outline is, rather than the rectangle Android reports for it or any other shape: a window in
     * the edge, with its camera in the middle of its depth.
     */
    static String cameraHole(int width, int height, int scale, int navigation, int turns,
            int panelWidth, int panelHeight, float left, float top, float right, float bottom) {
        return cameraHole(width, height, scale, navigation, turns, panelWidth, panelHeight,
                left, top, right, bottom, false);
    }

    /** {@link #cameraHole(int, int, int, int, int, int, int, float, float, float, float)} of a
     * cutout whose own outline is a rectangle in the panel's top edge. */
    static String cameraHole(int width, int height, int scale, int navigation, int turns,
            int panelWidth, int panelHeight, float left, float top, float right, float bottom,
            boolean window) {
        if (turns > 0) {
            return cameraHole(width, height, scale, navigation, turns - 1, panelHeight, panelWidth,
                    panelHeight - bottom, left, panelHeight - top, right, window);
        }
        if (width <= 0 || height <= 0 || scale <= 0 || panelWidth <= 0 || panelHeight <= panelWidth) return null;
        // PanelView fits the picture into the area above the bar, in the middle of it.
        int area = panelHeight - navigation;
        if (area <= 0) return null;
        float ratio = Math.min((float) panelWidth / width, (float) area / height);
        float point = scale * ratio;
        // Heights are even in points: up to two of them stay black; a phone above a navigation bar
        // may leave at most the same seam on the sides. Pillarboxed tablets and foldables stay stock.
        if (area - height * ratio > 2 * point || panelWidth - width * ratio > 2 * point) return null;
        float across = right - left;
        if (across <= 0) return null;
        // The camera is a circle as wide as the hole. A hole that reaches the panel's top edge
        // otherwise ends at the camera's bottom, so the camera is the round end of it: that is what
        // the rectangle Android reports and a notch both say. A rectangle the cutout's own outline
        // is instead is a window in the edge, with its camera in the middle of its depth (#5583).
        float cameraTop = top > 0 ? top : (window ? (bottom - across) / 2 : bottom - across);
        float cameraBottom = top > 0 ? bottom : cameraTop + across;
        float centrePt = (cameraTop + cameraBottom) / 2 / point;
        float heightPt = (cameraBottom - cameraTop) / point;
        // Reject cutouts whose padded island (max(28 pt content min, holeHeight + 4 pt)) cannot fit
        // with a 2 pt top margin below the display edge, or whose height exceeds stock 36.67 pt (#5128).
        if (cameraTop <= 0 || cameraBottom <= cameraTop || across > panelWidth * 0.3f
                || heightPt > 36.67f || Math.max(28f, heightPt + 4f) > 2f * (centrePt - 2f)
                || bottom > panelHeight * 0.08f
                // The guest puts the island in the middle: it still covers a hole two points off.
                || Math.abs((left + right) / 2 - panelWidth / 2f) > 2 * point) return null;
        return String.format(java.util.Locale.ROOT, "%.2f,%.2f,%.2f",
                centrePt, across / point, heightPt);
    }

    String spec() { return mode() + "@" + scale; }

    /** Below the stock aspect the kernel cannot reduce the guest height any further.
     * Fill a remaining seam of at most one stock point per side above the navigation bar. */
    static boolean navigationSeam(int width, int height, float fittedWidth) {
        return width > 0 && height > width && height < width * (844f / 390)
                && fittedWidth < width && (width - fittedWidth) * 0.5f <= width / 390f;
    }

    /** View pixels to drawing pixels on one axis, including a surface still at its old size. */
    static float surfaceScale(int view, int surface) {
        return view > 0 && surface > 0 && view != surface ? (float) surface / view : 1f;
    }

    /** Snap an initial contact at the host rim to the corresponding edge of a 1:1 frame. */
    static float snapToHostRim(float y, int hostHeight, float top, float bottom, float band) {
        if (y >= hostHeight - band) return bottom;
        if (y <= band) return top;
        return y;
    }

    private static final class Args {
        boolean panel, display;
        String spec;
    }

    private static Args scan(java.util.List<String> args) {
        Args found = new Args();
        // Read options as kernel/main.cpp does: up to the guest executable, each with its
        // values. A value that looks like an option (--only --panel) is not one.
        for (int i = 0; i < args.size(); ) {
            String option = args.get(i++);
            if (option == null || !option.startsWith("-")) break;
            int width = BootStats.optionWidth(option);
            if (width == 1) continue;
            if (i + width - 1 > args.size()) {
                if ("--phone-display".equals(option)) throw new IllegalArgumentException("Invalid --phone-display");
                break;
            }
            if (width > 2) {
                i += width - 1;
                continue;
            }
            String value = args.get(i++);
            if ("--panel".equals(option)) found.panel = true;
            else if ("--phone-display".equals(option)) {
                found.display = true;
                found.spec = value;
            }
        }
        return found;
    }

    /** Whether args gives the screen's size as --panel, which leaves no PhoneDisplay to know it by. */
    static boolean panel(java.util.List<String> args) {
        return scan(args).panel;
    }

    /** Whether args carries a real --phone-display option before the guest executable. */
    static boolean overrides(java.util.List<String> args) {
        return scan(args).display;
    }

    PhoneDisplay effective(java.util.List<String> args) {
        Args found = scan(args);
        if (!found.display) return found.panel ? null : standard() ? null : this;
        for (int preset : new int[]{PIXEL_FOLD_OUTER, PIXEL_FOLD_INNER}) for (int s = 2; s <= 3; s++) {
            PhoneDisplay candidate = new PhoneDisplay(preset, s);
            if (candidate.spec().equals(found.spec)) return candidate;
        }
        int nav = longSide - usableHeight;
        for (int w : WIDTHS) for (int s = 2; s <= 3; s++) {
            PhoneDisplay candidate = new PhoneDisplay(w, s);
            if (candidate.spec().equals(found.spec)) return candidate;
            candidate = new PhoneDisplay(w, s, false, shortSide, longSide);
            if (candidate.spec().equals(found.spec)) return candidate;
            if (fillTall) {
                candidate = new PhoneDisplay(w, s, false, shortSide, longSide, 0, true);
                if (candidate.spec().equals(found.spec)) return candidate;
            }
            if (fitFoldable) {
                candidate = new PhoneDisplay(w, s, false, shortSide, longSide, 0, fillTall, true);
                if (candidate.spec().equals(found.spec)) return candidate;
                if (fillTall) {
                    candidate = new PhoneDisplay(w, s, false, shortSide, longSide, 0, false, true);
                    if (candidate.spec().equals(found.spec)) return candidate;
                }
            }
            if (usableHeight != longSide) {
                candidate = new PhoneDisplay(w, s, false, shortSide, longSide, nav);
                if (candidate.spec().equals(found.spec)) return candidate;
                if (fillTall) {
                    candidate = new PhoneDisplay(w, s, false, shortSide, longSide, nav, true);
                    if (candidate.spec().equals(found.spec)) return candidate;
                }
                if (fitFoldable) {
                    candidate = new PhoneDisplay(w, s, false, shortSide, longSide, nav, fillTall, true);
                    if (candidate.spec().equals(found.spec)) return candidate;
                    if (fillTall) {
                        candidate = new PhoneDisplay(w, s, false, shortSide, longSide, nav, false, true);
                        if (candidate.spec().equals(found.spec)) return candidate;
                    }
                }
            }
        }
        throw new IllegalArgumentException("Invalid --phone-display");
    }

    // MobileGestalt saves the scale from /chosen across boots, even when the panel
    // has changed. Drop just its generated cache before launchd starts any clients.
    static boolean refreshScale(java.io.File root, int previous, int scale) {
        if (previous == scale) return true;
        java.io.File cache = new java.io.File(root, "private/var/containers/Shared/SystemGroup/"
                + "systemgroup.com.apple.mobilegestaltcache/Library/Caches/com.apple.MobileGestalt.plist");
        return cache.delete() || !cache.exists();
    }

    boolean standard() { return width == 1170 && height == 2532; }

    /** Whether the iPhone's resolution matches the available portrait area. */
    boolean nativeFit() { return shortSide > 0 && width == shortSide && height == usableHeight; }

    /**
     * Classifies how an Auto width relates to the host panel: exact 1:1 native fit, fitting inside
     * the available portrait area, falling back to the smallest supported width (320 pt) because no
     * supported width fits a phone panel at the chosen scale, or falling back to stock 390 pt for
     * unknown or non-phone aspect panels. The generic fallback also covers a stock aspect
     * taller than the available area above the navigation bar.
     */
    AutoFit autoFit() {
        if (!phoneAspect(shortSide, longSide, fillTall, fitFoldable)) return AutoFit.FALLBACK;
        if (nativeFit()) return AutoFit.NATIVE;
        if (shortSide > 0 && usableHeight > 0 && width <= shortSide
                && (height <= usableHeight || (fitFoldable && height - usableHeight <= scale))) {
            return AutoFit.FITS;
        }
        // phoneAspect above already applied the Immersive ceiling, so the smallest width on a
        // narrow panel between 21:9 and 22.5:9 is still the smallest-width case.
        if (points == WIDTHS[0]) return AutoFit.MIN_WIDTH;
        return AutoFit.FALLBACK;
    }
    String mode() { return width + "x" + height; }
}
