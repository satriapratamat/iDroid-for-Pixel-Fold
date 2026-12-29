// SPDX-License-Identifier: GPL-3.0-or-later
package dev.idroid.panel;

public final class DuoTurnsTest {
    public static void main(String[] args) {
        // Unfolded and folded screens: shorter side in pixels, pixels an inch (the panel's own,
        // as Android reports xdpi), the device's own density.
        if (!DuoTurns.unfoldedScreen(1672, 381.9f, 440)) throw new AssertionError("Xiaomi 18 Fold, unfolded");
        if (DuoTurns.unfoldedScreen(1168, 385.3f, 440)) throw new AssertionError("Xiaomi 18 Fold, folded");
        if (!DuoTurns.unfoldedScreen(2224, 418f, 480)) throw new AssertionError("MIX Fold 4, unfolded");
        if (DuoTurns.unfoldedScreen(1080, 418f, 480)) throw new AssertionError("MIX Fold 4, folded");
        if (!DuoTurns.unfoldedScreen(2076, 373f, 420)) throw new AssertionError("Pixel 10 Pro Fold, unfolded");
        if (DuoTurns.unfoldedScreen(1080, 422f, 420)) throw new AssertionError("Pixel 10 Pro Fold, folded");
        // Pixel Fold (gen 1): inner 1840 x 2208 at ~380 ppi, outer 1080 x 2092 at ~408 ppi.
        if (!DuoTurns.unfoldedScreen(1840, 380f, 420)) throw new AssertionError("Pixel Fold, unfolded");
        if (DuoTurns.unfoldedScreen(1080, 408f, 420)) throw new AssertionError("Pixel Fold, folded");
        if (!DuoTurns.unfoldedScreen(1840, 0f, 420)) throw new AssertionError("Pixel Fold, unfolded, no dpi");
        if (DuoTurns.unfoldedScreen(1080, 0f, 420)) throw new AssertionError("Pixel Fold, folded, no dpi");
        // Without pixels an inch, the device's own density. The density Android's display size
        // sets is no input: at a logical 480 dpi the Xiaomi 18 Fold's unfolded screen would be
        // 557 points, under the 567.5 between the panels, and taken for the folded one.
        if (!DuoTurns.unfoldedScreen(1672, 0f, 440)) throw new AssertionError("Xiaomi 18 Fold, unfolded, no dpi");
        if (DuoTurns.unfoldedScreen(1168, 0f, 440)) throw new AssertionError("Xiaomi 18 Fold, folded, no dpi");
        if (DuoTurns.unfoldedScreen(1672, 0f, 0)) throw new AssertionError("nothing known");

        // The unfolded screen's sides its own way up and the folded screen's longer side, in
        // inches (pixels over pixels an inch).
        int xiaomi18 = DuoTurns.bookTurns(1672 / 440f, 2364 / 440f, 1712 / 440f);  // Xiaomi 18 Fold
        int mixFold4 = DuoTurns.bookTurns(2224 / 418f, 2488 / 418f, 2520 / 418f);  // Xiaomi MIX Fold 4
        int pixel10 = DuoTurns.bookTurns(2076 / 390f, 2152 / 390f, 2364 / 390f);   // Pixel 10 Pro Fold
        // The 2023 Pixel Fold: its unfolded screen's own way up is landscape (PanelView counts
        // that as a quarter turn), and it is held so.
        int pixelFold = DuoTurns.bookTurns(2208 / 380f, 1840 / 380f, 2092 / 408f);
        if (xiaomi18 != 3) throw new AssertionError("Xiaomi 18 Fold: " + xiaomi18);
        if (mixFold4 != 0) throw new AssertionError("MIX Fold 4: " + mixFold4);
        if (pixel10 != 0) throw new AssertionError("Pixel 10 Pro Fold: " + pixel10);
        if (pixelFold != 1) throw new AssertionError("Pixel Fold: " + pixelFold);

        // The folded screen not seen yet: the unfolded one's shape says the same.
        if (DuoTurns.bookTurns(1672, 2364, 0) != xiaomi18) throw new AssertionError("Xiaomi 18, unseen");
        if (DuoTurns.bookTurns(2224, 2488, 0) != mixFold4) throw new AssertionError("MIX Fold 4, unseen");
        if (DuoTurns.bookTurns(2076, 2152, 0) != pixel10) throw new AssertionError("Pixel 10 Pro, unseen");
        if (DuoTurns.bookTurns(2208, 1840, 0) != pixelFold) throw new AssertionError("Pixel Fold, unseen");

        for (int q = 0; q < 4; q++) {
            // The outer panel on the folded screen: the screen's own turns.
            if (DuoTurns.pictureTurns(q, false, 0) != q) throw new AssertionError("folded " + q);
            // The Xiaomi 18 Fold's, unfolded: the screen's own, as before.
            if (DuoTurns.pictureTurns(q, true, xiaomi18) != q) throw new AssertionError("Xiaomi 18 " + q);
        }
        // Held like a book, iOS is told an upright device: the picture's turns and one more for
        // the inner panel (PanelLink, DuoDisplay.deviceTurns).
        for (int book : new int[]{xiaomi18, mixFold4, pixel10, pixelFold})
            if (((DuoTurns.pictureTurns(book, true, book) + 1) & 3) != 0)
                throw new AssertionError("book " + book);
        // The Pixel Fold held like a book (bookTurns 1): the picture is a quarter turn from
        // the screen's own, and the device iOS is told is upright.
        if (DuoTurns.pictureTurns(1, true, pixelFold) != 3) throw new AssertionError("Pixel Fold book");
        if (((DuoTurns.pictureTurns(1, true, pixelFold) + 1) & 3) != 0)
            throw new AssertionError("Pixel Fold book device");

        // The Duo's own panels, on every host including a Pixel Fold (gen 1): outer
        // 1398 x 2034 (466 x 678 pt), inner 2853 x 2007 landscape (951 x 669 pt). The host-geometry
        // panels (1080 x 2094 / 1836 x 2202) are gone: on hardware they made SpringBoard
        // lay the unfolded screen out as a portrait grid rotated onto a landscape screen,
        // widgets overlapping icons. On a Pixel Fold the Duo's own panels letterbox, and
        // that is accepted: outer 1398 x 2034 against 1080 x 2092 is a third wider,
        // inner 2853 x 2007 against 2208 x 1840 a fifth wider, so they leave
        // bars PanelView fills with blurred wallpaper (drawFill), not black. On a
        // foldable the Duo's panels were made for they still fill: a Xiaomi 18 Fold's
        // inner, 2364 x 1672 against 2364 x 1672, and its outer.
        if (DuoTurns.panelFillsHost(1398, 2034, 1080, 2092)) throw new AssertionError("Duo outer fills Pixel Fold");
        if (DuoTurns.panelFillsHost(2853, 2007, 2208, 1840)) throw new AssertionError("Duo inner fills Pixel Fold");
        if (!DuoTurns.panelFillsHost(1398, 2034, 1168, 1712)) throw new AssertionError("Duo outer fills Xiaomi 18");
        if (!DuoTurns.panelFillsHost(2853, 2007, 2364, 1672)) throw new AssertionError("Duo inner fills Xiaomi 18");
        // At 2x the panels are the same points at fewer pixels (DuoDisplay: outer
        // 932 x 1356, inner 1902 x 1338 landscape), so the aspect —
        // and the letterbox — is unchanged: they still do not fill a Pixel Fold.
        if (DuoTurns.panelFillsHost(932, 1356, 1080, 2092)) throw new AssertionError("Duo outer 2x fills Pixel Fold");
        if (DuoTurns.panelFillsHost(1902, 1338, 2208, 1840)) throw new AssertionError("Duo inner 2x fills Pixel Fold");
        if (!DuoTurns.panelFillsHost(932, 1356, 1168, 1712)) throw new AssertionError("Duo outer 2x fills Xiaomi 18");
        if (!DuoTurns.panelFillsHost(1902, 1338, 2364, 1672)) throw new AssertionError("Duo inner 2x fills Xiaomi 18");
        // The MIX Fold 4 held like a book, its own way up: the picture a quarter turn.
        if (DuoTurns.pictureTurns(0, true, mixFold4) != 3) throw new AssertionError("MIX Fold 4 book");
        // Turned a quarter from that (rotation 1): the device on its side, the picture upright.
        if (DuoTurns.pictureTurns(1, true, mixFold4) != 0) throw new AssertionError("MIX Fold 4 turned");

        // The inner-only Duo (one panel, display0), declared landscape (2853 x 2007,
        // 951 x 669 pt): a landscape panel is one quarter turn from a portrait
        // panel's turns, so the picture is the screen's turns less one and iOS is
        // told the same turns — picture, touch and the device iOS is told can
        // never disagree about which way is up. The portrait panel's turn fix
        // (picture following the screen's own turns) did not agree with the
        // screen on hardware: unfolded wide it stayed sideways, touch dead.
        for (int q = 0; q < 4; q++) {
            if (DuoTurns.innerOnlyPictureTurns(q) != ((q - 1) & 3))
                throw new AssertionError("inner-only picture " + q);
            if (DuoTurns.innerOnlyDeviceTurns(DuoTurns.innerOnlyPictureTurns(q))
                    != DuoTurns.innerOnlyPictureTurns(q))
                throw new AssertionError("inner-only picture/device disagree " + q);
            // The folded turn is one quarter turn from the portrait panel's
            // folded turn: the landscape picture is sideways on the tall cover
            // screen, upright when the folded phone is turned to landscape.
            if (DuoTurns.innerOnlyPictureTurns(q) != ((DuoTurns.pictureTurns(q, false, 0) - 1) & 3))
                throw new AssertionError("inner-only folded turn " + q);
        }
        // Pixel Fold (gen 1), unfolded and held wide (screenTurns 1): the picture
        // is landscape and upright, no rotation — a quarter turn from the old
        // two-panel picture (3) and the same device iOS was told (0). Held tall
        // (screenTurns 2 where the inner display's own way up is landscape, 0
        // where it is portrait), the picture is a quarter turn either way, as
        // a phone's is when it is turned on its side.
        int oldWidePicture = DuoTurns.pictureTurns(1, true, pixelFold);  // 3
        int oldWideDevice = (oldWidePicture + 1) & 3;                    // 0
        if (DuoTurns.innerOnlyPictureTurns(1) != 0
                || DuoTurns.innerOnlyPictureTurns(1) != ((oldWidePicture + 1) & 3)
                || DuoTurns.innerOnlyDeviceTurns(DuoTurns.innerOnlyPictureTurns(1)) != oldWideDevice)
            throw new AssertionError("inner-only wide is not the old turns corrected");
        if (DuoTurns.innerOnlyPictureTurns(2) != 1 || DuoTurns.innerOnlyPictureTurns(0) != 3)
            throw new AssertionError("Pixel Fold inner-only tall");
    }
}
