// SPDX-License-Identifier: GPL-3.0-or-later
#import <Foundation/Foundation.h>
#import <objc/message.h>
#import <objc/runtime.h>
#include <dlfcn.h>
#include <stdlib.h>
#include <string.h>

// SpringBoard keeps a layout of the Home Screen, the dock and the App Library for each iPhone's
// screen (24B156) and gives a screen of any other size a smaller iPhone's: 360x800 points gets
// that of 320x693, with 56 point icons and margins that line up with nothing. The iPhones'
// numbers grow evenly with the width, so on such a screen compute each number from those of
// two iPhones, at the screen's own width, and let the rows share the height that is there.
struct Size { double width, height; };
struct Edges { double top, left, bottom, right; };
struct Image { struct Size size; double scale, radius; };

#define SEND(type, ...) ((type(*)(id, SEL, ##__VA_ARGS__))objc_msgSend)
static SEL sel(const char *name) { return sel_registerName(name); }
static id get(id object, const char *name) { return SEND(id)(object, sel(name)); }

// The types of the iPhone 14 zoomed (320x693), the 14 (390x844) and the 14 Plus (428x926).
static const struct { unsigned long type; double width; } phones[] = {{16, 320}, {17, 390}, {19, 428}};
static struct Size screen;  // in points, upright
static double pixels;       // of one point
static int below = -1;      // the phone to start from; -1: a screen SpringBoard knows
static BOOL known;          // the values above are set
static BOOL split;          // IDROID_DUO_SPLIT=1: the Duo split layout, below
static id (*originalInit)(id, SEL, unsigned long, unsigned long);
static id (*originalLayout)(id, SEL, id);

// The numbers of a configuration, by the names of their getter and setter.
struct Field { const char *get, *set; unsigned count; };
static const struct Field listFields[] = {
  {"portraitLayoutInsets", "setPortraitLayoutInsets:", 4},
  {"portraitAdditionalWidgetLayoutInsets", "setPortraitAdditionalWidgetLayoutInsets:", 4},
  {"widgetContentMargins", "setWidgetContentMargins:", 4},
};
static const struct Field rootFields[] = {
  {"dockViewHeight", "setDockViewHeight:", 1},
  {"dockBackgroundViewCornerRadius", "setDockBackgroundViewCornerRadius:", 1},
  {"dockBackgroundViewInsets", "setDockBackgroundViewInsets:", 4},
  {"dockListViewInsets", "setDockListViewInsets:", 4},
  {"pageControlVerticalOffset", "setPageControlVerticalOffset:", 1},
};
static const struct Field libraryFields[] = {
  {"portraitCategoryPodIconSpacing", "setPortraitCategoryPodIconSpacing:", 2},
  {"expandedCategoryPodIconSpacing", "setExpandedCategoryPodIconSpacing:", 2},
};
static const char *const gridSizes[] = {
  "SBHIconGridSizeClassDefault", "SBHIconGridSizeClassSmall", "SBHIconGridSizeClassMedium",
  "SBHIconGridSizeClassLarge", "SBHIconGridSizeClassExtraLargePortrait",
};
#define COUNT(a) (int)(sizeof(a) / sizeof(*(a)))

static double mix(double a, double b, double t) {
  return __builtin_round((a + (b - a) * t) * pixels) / pixels;
}

static void blend(id a, id b, const struct Field *field, int count, double t) {
  for (; count--; ++field) {
    SEL getter = sel(field->get), setter = sel(field->set);
    if (field->count == 1) {
      SEND(void, double)(a, setter, mix(SEND(double)(a, getter), SEND(double)(b, getter), t));
    } else if (field->count == 2) {
      struct Size x = SEND(struct Size)(a, getter), y = SEND(struct Size)(b, getter);
      SEND(void, struct Size)(a, setter, (struct Size){mix(x.width, y.width, t), mix(x.height, y.height, t)});
    } else {
      struct Edges x = SEND(struct Edges)(a, getter), y = SEND(struct Edges)(b, getter);
      SEND(void, struct Edges)(a, setter, (struct Edges){mix(x.top, y.top, t), mix(x.left, y.left, t),
                                                         mix(x.bottom, y.bottom, t), mix(x.right, y.right, t)});
    }
  }
}

static id configuration(unsigned long type, unsigned long options, id location) {
  id provider = originalInit(get((id)NSClassFromString(@"SBHDefaultIconListLayoutProvider"), "alloc"),
                             sel("initWithScreenType:layoutOptions:"), type, options);
  id layout = originalLayout(provider, sel("makeLayoutForIconLocation:"), location);
  id made = SEND(BOOL, SEL)(layout, sel("respondsToSelector:"), sel("layoutConfiguration"))
      ? get(get(get(layout, "layoutConfiguration"), "copy"), "autorelease") : nil;
  get(provider, "release");
  return made;
}
static struct Size listSize(id config) {
  return SEND(struct Size)(config, sel("portraitListSizeForIconSpacingCalculation"));
}

static id blended(unsigned long options, id location) {
  id a = configuration(phones[below].type, options, location), b = configuration(phones[below + 1].type, options, location);
  if (!a || !b) return nil;
  double t = (screen.width - phones[below].width) / (phones[below + 1].width - phones[below].width);
  blend(a, b, listFields, COUNT(listFields), t);
  blend(get(a, "rootFolderVisualConfiguration"), get(b, "rootFolderVisualConfiguration"), rootFields, COUNT(rootFields), t);
  blend(get(a, "appLibraryVisualConfiguration"), get(b, "appLibraryVisualConfiguration"), libraryFields, COUNT(libraryFields), t);
  SEND(void, double)(get(a, "sidebarVisualConfiguration"), sel("setContentWidth:"), screen.width);
  // The whole screen in most places, a folder's in the App Library, nothing in others.
  struct Size x = listSize(a), y = listSize(b);
  x = x.width == phones[below].width ? screen : (struct Size){mix(x.width, y.width, t), mix(x.height, y.height, t)};
  SEND(void, struct Size)(a, sel("setPortraitListSizeForIconSpacingCalculation:"), x);
  double icon = 0;
  for (int i = 0; i < COUNT(gridSizes); ++i) {
    id *name = dlsym(RTLD_DEFAULT, gridSizes[i]);
    if (!name) continue;
    struct Image x = SEND(struct Image, id)(a, sel("iconImageInfoForGridSizeClass:"), *name);
    struct Image y = SEND(struct Image, id)(b, sel("iconImageInfoForGridSizeClass:"), *name);
    if (!(x.size.width > 0) || !(y.size.width > 0)) continue;
    x.size = (struct Size){mix(x.size.width, y.size.width, t), mix(x.size.height, y.size.height, t)};
    x.radius += (y.radius - x.radius) * t;
    if (i == 0) {
      // The cache keeps icons for 57 to 60 points, 61 to 64 and so on, and never finds one of
      // 60.67: every start would draw the whole Home Screen's anew.
      x.size = (struct Size){__builtin_round(x.size.width), __builtin_round(x.size.height)};
      icon = x.size.height;
    }
    SEND(void, struct Image, id)(a, sel("setIconImageInfo:forGridSizeClass:"), x, *name);
  }
  struct Edges in = SEND(struct Edges)(a, sel("portraitLayoutInsets"));
  // The App Library is as wide as its icons, spaces and margins. Each of them was rounded, and a
  // page a point wider than the screen scrolls sideways, and drags the Home Screen's pages along.
  id library = get(a, "appLibraryVisualConfiguration");
  unsigned long columns = SEND(unsigned long)(a, sel("numberOfPortraitColumns"));
  double most = columns > 1 ? (screen.width - in.left - in.right - columns * icon) / (columns - 1) : 0;
  for (int i = 0; most > 0 && i < COUNT(libraryFields); ++i) {
    struct Size space = SEND(struct Size)(library, sel(libraryFields[i].get));
    if (space.width <= most) continue;
    space.width = __builtin_floor(most * pixels) / pixels;
    SEND(void, struct Size)(library, sel(libraryFields[i].set), space);
  }
  // A short screen has fewer rows rather than icons over each other's names.
  unsigned long rows = SEND(unsigned long)(a, sel("numberOfPortraitRows"));
  if (rows == 6) {
    while (rows > 4 && (screen.height - in.top - in.bottom) / rows < icon + 18) --rows;
    SEND(void, unsigned long)(a, sel("setNumberOfPortraitRows:"), rows);
  }
  return a;
}

// The Duo split layout (IDROID_DUO_SPLIT=1, Fill screen on, unfolded inner panel only).
//
// The inner panel as SpringBoard sees it is 669 x 951 points, stored portrait and shown
// a quarter turn on the host (device-tree display-rotation 270), so the configuration's
// portrait axes map onto the host's landscape ones swapped: portrait rows run across the
// host's width, portrait columns run down its height. The host's left edge — the edge
// Fill crops, 148 points on a Pixel Fold — is the portrait top edge, and the host's
// right edge, with the dock, the vertical status column and Search, is the portrait
// bottom edge, which Fill never crops. So, in the configuration's own axes:
//
//   * the list starts 148 points down from the portrait top, i.e. at the visible edge
//     under Fill, and its height for spacing is 148 points shorter (803, not 951);
//   * widgets, which are the first items in the list, flow in the portrait-top part
//     of the list — the host's left half, 148 to about 475 points across;
//   * app icons flow after them, in the portrait-bottom part — the host's right half;
//   * the grid is 4 portrait columns by 4 portrait rows: 4 icons down the host's
//     height, 4 across its width, and the dock as its own column on the host's right
//     makes 5 across in all (4 for the app grid, 1 for the dock), as asked;
//   * icons and widgets are scaled to 0.72 of the stock Duo size (Satria's
//     25-30% downscale: a 60 pt icon becomes 43 pt), so 4 columns fit the
//     right half comfortably without colliding. The stock size is read from
//     the configuration itself, never assumed: each grid size class's icon
//     image info is multiplied by 0.72 and rounded to whole points, as
//     blended() rounds the default class, so the icon cache still finds
//     them. Widget frames are built from those grid size classes — a widget
//     is a number of icon cells, so its frame shrinks with them (there is
//     no separate widget-size selector in this configuration; the widget
//     content margins below are scaled by the same factor so the content
//     inside stays inside the smaller frame); the content inside a widget
//     is drawn by its extension at the new frame size.
//   * the widget zone stays inside the left half: with 4 rows over the
//     803 pt visible height the row pitch is about 201 pt, so a 2-row
//     widget spans about 402 pt of the 951 pt width — 42%, under the 45%
//     cap (428 pt) — starting at the visible edge (portrait top + 148),
//     i.e. the host's left edge. A 4-row (large) widget is wider than the
//     cap by construction; that is a user-arrangement limit, not a wall
//     this configuration can build, because the layout cannot move
//     individual widgets.
//   * the dock pill is narrowed by the same factor: its height, corner
//     radius and background/list insets are all scaled 0.72, and its icons
//     are the grid's default class, so they are 43 pt too — 4-5 compact
//     icons fit inside the pill's border, which stays on the host's right
//     edge (portrait bottom), untouched in position.
//
// What this cannot do, by design: it moves no individual icon or widget. SpringBoard
// reflows the icons in their existing order into the new 4 x 4 grid, so widgets that
// are already at the top of page 1 land in the left half, and any widget placed
// further down the list stays where its order puts it until the user drags it to the
// top (long-press, drag). The App Library, folders and the folded outer panel keep
// the stock Duo layout: the split is applied to the root location on the inner panel
// only. The dock, the vertical status column and Search are not moved — their place
// comes from Apple's own provider and root-folder configuration, and there is no
// selector in this firmware to move them; they stay whole at the host's right edge,
// which is the point of cropping the left only.
static const double kSplitCrop = 148;     // points Fill crops from the inner picture's left
static const double kSplitIconScale = 0.72;  // icons, widgets and dock, of the stock Duo size
static const unsigned long kSplitColumns = 4, kSplitRows = 4;

// Every edge of an inset/margin scaled by the same factor, so padding stays
// proportional to the smaller icons instead of eating the saved space.
static struct Edges scaledEdges(struct Edges e, double f) {
  return (struct Edges){e.top * f, e.left * f, e.bottom * f, e.right * f};
}

// Why the inner panel is identified from the layout's own configuration, not
// from [UIScreen mainScreen]: the kernel answers IsMainDisplay only for disp0
// (kernel/iokit.cpp, selector 18: oscal[0] = display == 0), and disp0 is the
// Duo's outer panel (466 x 678 pt). So mainScreen's bounds are the outer
// panel's on every boot, folded or unfolded, and a gate on mainScreen being
// 669 x 951 can never be true — that is why 0.13.4 never split on hardware,
// even with Fill on and a restart: layoutHere() was called for the inner
// panel, but innerScreen() still read the outer panel. The provider this
// layout belongs to is per-display (its screenType is that display's), and
// the configuration built from it carries that display's own list size, so
// the inner panel is the one whose list size is 669 x 951. StatusBar.m's
// duoProvider does the same thing, per screen, for the same reason.
static BOOL isInnerConfig(id config) {
  struct Size list = listSize(config);
  double lo = list.width < list.height ? list.width : list.height;
  double hi = list.width < list.height ? list.height : list.width;
  return lo == 669 && hi == 951;
}

static BOOL isRoot(id location) {
  static id *root = NULL;
  if (!root) root = dlsym(RTLD_DEFAULT, "SBIconLocationRoot");
  if (root && location == *root) return YES;
  // The location is an NSString constant. If dlsym did not find the symbol
  // (it is not exported from SpringBoardHome on this firmware), the value
  // still names the root location, so match the string as well. Either check
  // passing is enough; neither changes what a non-root location is.
  if (location && SEND(BOOL, id)(location, sel("isKindOfClass:"), (id)NSClassFromString(@"NSString"))) {
    if (SEND(BOOL, id)(location, sel("isEqualToString:"), (id)@"SBIconLocationRoot")) return YES;
    if (SEND(BOOL, id)(location, sel("isEqualToString:"), (id)@"root")) return YES;
  }
  return NO;
}

// Mutates an already-built configuration into the split one, or Nil where
// it is not the inner panel's. The caller builds the configuration from the
// layout provider's own screenType, so the check is per display.
static id splitConfiguration(id config) {
  if (!config || !isInnerConfig(config)) return nil;
  // Scale the icons and widgets down: every grid size class, stock size times 0.72.
  for (int i = 0; i < COUNT(gridSizes); ++i) {
    id *name = dlsym(RTLD_DEFAULT, gridSizes[i]);
    if (!name) continue;
    struct Image x = SEND(struct Image, id)(config, sel("iconImageInfoForGridSizeClass:"), *name);
    if (!(x.size.width > 0) || !(x.size.height > 0)) continue;
    x.size = (struct Size){__builtin_round(x.size.width * kSplitIconScale),
                           __builtin_round(x.size.height * kSplitIconScale)};
    x.radius *= kSplitIconScale;
    SEND(void, struct Image, id)(config, sel("setIconImageInfo:forGridSizeClass:"), x, *name);
  }
  // Widget frames are a number of icon cells, so they follow the icon scale
  // above; scale the widget margins and additional insets by the same factor
  // so widget content stays inside its smaller frame and inside the left
  // half, starting at the visible edge (the layout inset below).
  SEND(void, struct Edges)(config, sel("setWidgetContentMargins:"),
      scaledEdges(SEND(struct Edges)(config, sel("widgetContentMargins")), kSplitIconScale));
  SEND(void, struct Edges)(config, sel("setPortraitAdditionalWidgetLayoutInsets:"),
      scaledEdges(SEND(struct Edges)(config, sel("portraitAdditionalWidgetLayoutInsets")), kSplitIconScale));
  // Narrow the dock pill by the same factor, without moving it: it stays on
  // the portrait bottom edge (the host's right edge). Its icons are the
  // grid's default class, scaled above, so 4-5 compact icons fit inside the
  // smaller pill. These setters are the ones installHomeLayout() already
  // verifies on SBHRootFolderVisualConfiguration, as blended() uses them.
  id root = get(config, "rootFolderVisualConfiguration");
  if (root) {
    SEND(void, double)(root, sel("setDockViewHeight:"),
        SEND(double)(root, sel("dockViewHeight")) * kSplitIconScale);
    SEND(void, double)(root, sel("setDockBackgroundViewCornerRadius:"),
        SEND(double)(root, sel("dockBackgroundViewCornerRadius")) * kSplitIconScale);
    SEND(void, struct Edges)(root, sel("setDockBackgroundViewInsets:"),
        scaledEdges(SEND(struct Edges)(root, sel("dockBackgroundViewInsets")), kSplitIconScale));
    SEND(void, struct Edges)(root, sel("setDockListViewInsets:"),
        scaledEdges(SEND(struct Edges)(root, sel("dockListViewInsets")), kSplitIconScale));
  }
  SEND(void, unsigned long)(config, sel("setNumberOfPortraitColumns:"), kSplitColumns);
  SEND(void, unsigned long)(config, sel("setNumberOfPortraitRows:"), kSplitRows);
  // The list starts at the visible edge under Fill, not under the cropped 148 points.
  // The widget insets are additional to these, so they are left as they are: widgets
  // start at the same visible edge as the icons.
  struct Edges in = SEND(struct Edges)(config, sel("portraitLayoutInsets"));
  in.top += kSplitCrop;
  SEND(void, struct Edges)(config, sel("setPortraitLayoutInsets:"), in);
  struct Size list = listSize(config);
  if (list.height > kSplitCrop) {
    list.height -= kSplitCrop;
    SEND(void, struct Size)(config, sel("setPortraitListSizeForIconSpacingCalculation:"), list);
  }
  return config;
}

static id layoutHere(id self, SEL cmd, id location) {
  id layout = originalLayout(self, cmd, location);
  if (split && layout && isRoot(location)) {
    id config = splitConfiguration(configuration(SEND(unsigned long)(self, sel("screenType")),
                                                 SEND(unsigned long)(self, sel("layoutOptions")), location));
    if (config) {
      id made = SEND(id, id)(get((id)object_getClass(layout), "alloc"), sel("initWithLayoutConfiguration:"), config);
      return get(made, "autorelease");
    }
    // A split configuration that could not be built, or a panel that is not
    // the inner one, leaves the stock Duo layout.
  }
  if (below < 0 || !layout || SEND(unsigned long)(self, sel("screenType")) != phones[below].type) return layout;
  id config = blended(SEND(unsigned long)(self, sel("layoutOptions")), location);
  if (!config) return layout;
  id made = SEND(id, id)(get((id)object_getClass(layout), "alloc"), sel("initWithLayoutConfiguration:"), config);
  return get(made, "autorelease");
}

static id initHere(id self, SEL cmd, unsigned long type, unsigned long options) {
  if (!known) {
    known = YES;
    id main = get((id)NSClassFromString(@"UIScreen"), "mainScreen");
    struct Edges b = SEND(struct Edges)(main, sel("bounds"));  // x, y, width, height
    double width = b.bottom < b.right ? b.bottom : b.right, height = b.bottom < b.right ? b.right : b.bottom;
    id *root = dlsym(RTLD_DEFAULT, "SBIconLocationRoot");
    struct Size own = root ? listSize(configuration(type, options, *root)) : (struct Size){width, height};
    if (width >= 300 && height >= width * 1.7 && own.width > 0 && (own.width != width || own.height != height)) {
      screen = (struct Size){width, height};
      pixels = SEND(double)(main, sel("scale"));
      below = width < phones[1].width ? 0 : 1;
    }
  }
  return originalInit(self, cmd, below >= 0 ? phones[below].type : type, options);
}

// Every setter that blended() uses is there.
static BOOL settable(const char *name, const struct Field *field, int count) {
  Class c = NSClassFromString(SEND(id, const char *)((id)NSClassFromString(@"NSString"), sel("stringWithUTF8String:"), name));
  while (c && count && class_getInstanceMethod(c, sel(field->get)) && class_getInstanceMethod(c, sel(field->set))) ++field, --count;
  return c && !count;
}

__attribute__((constructor)) static void installHomeLayout(void) {
  @autoreleasepool {
    // The split layout is delivered by the app at boot (Kernel, IDROID_DUO_SPLIT):
    // a Duo with Fill screen on. The dylib reads its environment at SpringBoard
    // start, so turning Fill on or off takes full effect at the next iOS boot, not
    // live; the picture itself still fills or fits live, as PanelView does today.
    const char *env = getenv("IDROID_DUO_SPLIT");
    split = env && !strcmp(env, "1");
    Class provider = NSClassFromString(@"SBHDefaultIconListLayoutProvider");
    Method init = class_getInstanceMethod(provider, sel("initWithScreenType:layoutOptions:"));
    Method make = class_getInstanceMethod(provider, sel("makeLayoutForIconLocation:"));
    static const struct Field others[] = {
      {"iconImageInfoForGridSizeClass:", "setIconImageInfo:forGridSizeClass:", 0},
      {"portraitListSizeForIconSpacingCalculation", "setPortraitListSizeForIconSpacingCalculation:", 0},
      {"numberOfPortraitRows", "setNumberOfPortraitRows:", 0},
      {"numberOfPortraitColumns", "setNumberOfPortraitColumns:", 0},
    };
    static const struct Field side = {"contentWidth", "setContentWidth:", 0};
    if (!init || strcmp(method_getTypeEncoding(init), "@32@0:8Q16Q24") ||
        !make || strcmp(method_getTypeEncoding(make), "@24@0:8@16") ||
        !settable("SBIconListGridLayoutConfiguration", listFields, COUNT(listFields)) ||
        !settable("SBIconListGridLayoutConfiguration", others, COUNT(others)) ||
        !settable("SBHRootFolderVisualConfiguration", rootFields, COUNT(rootFields)) ||
        !settable("SBHAppLibraryVisualConfiguration", libraryFields, COUNT(libraryFields)) ||
        !settable("SBHSidebarVisualConfiguration", &side, 1)) return;
    originalLayout = (void *)method_setImplementation(make, (IMP)layoutHere);
    originalInit = (void *)method_setImplementation(init, (IMP)initHere);
  }
}
