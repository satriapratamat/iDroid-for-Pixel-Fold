// SPDX-License-Identifier: GPL-3.0-or-later

package main

import (
	"fmt"
	"os"
	"path/filepath"
	"strings"

	"github.com/blacktop/go-plist"
)

// The device ikernel answers as (kernel/identity.h), where the root's firmware is not the
// phone's: the device tree's model, board and target type, the system version of the root,
// and the panel. A phone's root has no such file, and ikernel answers as it always has.
const identityFile = "identity"

const phoneModel = "iPhone14,7"

// The built-in panels, in pixels and pixels an inch, by model (Apple's published sizes).
var panels = map[string][3]int{
	"HomeAccessory17,1": {1088, 1088, 220},
	"AppleTV14,1":       {3840, 2160, 160},
	"Watch7,1":          {352, 430, 326}, "Watch7,3": {352, 430, 326}, // Series 9, 41 mm
	"Watch7,2": {396, 484, 326}, "Watch7,4": {396, 484, 326}, // Series 9, 45 mm
	"Watch7,5":       {410, 502, 338},   // Ultra 2
	"MacBookAir10,1": {2560, 1600, 227}, // MacBook Air 13" M1
	// iPad mini (6th generation)
	"iPad14,1": {1488, 2266, 326}, "iPad14,2": {1488, 2266, 326},
	// iPhone Duo, inner panel only, declared landscape: the Duo's inner panel is the only
	// display iOS is told of (2853 x 2007, 951 x 669 pt). It was stored portrait
	// (2007 x 2853) and shown a quarter turn, which the turn-based fix could not make
	// agree with the screen on hardware (sideways, then upside down, touch dead), so
	// the panel itself is now declared landscape and the picture needs no rotation
	// when the phone is held wide. The outer panel's layout never fit the Pixel Fold
	// it is built for (its punch hole is top-centre, the Duo's is in the right corner,
	// and its outer screen is taller), while the inner panel really matches the Duo's
	// inner screen — so the outer panel is dropped entirely, and with one fixed-size
	// display the Duo gets the iPhone 14's zero-copy --display path. There is no
	// panels2 entry for it any more: the second panel (display1 / dispsec) is gone,
	// not 0x0 (registry.go).
	"iPhone19,4": {2853, 2007, 460},
}

// The second built-in panel of a device that has one, at the first one's density.
// An iPhone Duo used to have one (its inner panel, display1, on dispsec); the
// inner-only Duo has none, so this map no longer lists iPhone19,4.
var panels2 = map[string][2]int{}

// What the kernel is booted with (kern.bootargs) where the system needs some: an iPhone Duo's
// SpringBoard moved to the inner panel as the phone opened only with display-support=3
// (SpringBoardFoundation's SBFBootArgs displaySupportEquals3; Core Animation's
// CADeviceGetDisplaySupport takes 3 for none). The inner-only Duo's main panel already is
// the inner one, so no move is needed; the arg is kept as it was, not re-decided here.
var bootArgs = map[string]string{"iPhone19,4": "display-support=3"}

// The CPU subtype of the firmwares built for another than arm64e (2): an iPhone Duo's is
// arm64e_x1 (12), as its binaries' headers and its shared cache say.
var cpuSubtypes = map[string]int{"iPhone19,4": 12}

// The kernel's version string of the firmwares whose kernel is not the phone's T8110 one
// (kernel/identity.h has that as its default), from the kernelcache of the same IPSW.
var kernVersions = map[string]string{
	"iPhone19,4": "Darwin Kernel Version 27.2.0: Tue Oct 13 23:50:12 PDT 2026; root:xnu-13432.52.2~7/RELEASE_ARM64_T8160",
}

// writeIdentity writes or removes the identity beside the registry in dir, which is
// System/Library/Caches/idroid of a root (or of a directory with nothing else in it).
func writeIdentity(dir string, dt *dtNode) error {
	path := filepath.Join(dir, identityFile)
	m, _ := dt.prop("model")
	model := cstr(m)
	if model == "" || model == phoneModel {
		if err := os.Remove(path); err != nil && !os.IsNotExist(err) {
			return err
		}
		return nil
	}
	c, _ := dt.prop("compatible")
	t, _ := dt.prop("target-type")
	lines := []string{"machine=" + model, "board=" + cstr(c), "target_type=" + cstr(t)}
	if strings.HasPrefix(model, "Watch") {
		lines = append(lines, "hostname=Apple-Watch")
	} else if model == "HomeAccessory17,1" {
		lines = append(lines, "hostname=HomeView")
	} else if strings.HasPrefix(model, "AppleTV") {
		lines = append(lines, "hostname=Apple-TV")
	} else if strings.HasPrefix(model, "Mac") {
		lines = append(lines, "hostname=Mac")
	}
	if strings.HasPrefix(model, "iPad") {
		lines = append(lines, "hostname=iPad")
	}
	var sv struct {
		ProductVersion      string
		ProductBuildVersion string
	}
	root := filepath.Join(dir, "../../../..")
	if b, err := os.ReadFile(filepath.Join(root, "System/Library/CoreServices/SystemVersion.plist")); err == nil {
		if _, err := plist.Unmarshal(b, &sv); err == nil {
			lines = append(lines, "os_version="+sv.ProductVersion, "os_build="+sv.ProductBuildVersion)
		}
	}
	if p, ok := panels[model]; ok {
		lines = append(lines, fmt.Sprintf("panel_width=%d", p[0]), fmt.Sprintf("panel_height=%d", p[1]),
			fmt.Sprintf("panel_ppi=%d", p[2]))
	}
	if p, ok := panels2[model]; ok {
		lines = append(lines, fmt.Sprintf("panel2_width=%d", p[0]), fmt.Sprintf("panel2_height=%d", p[1]))
	}
	if v, ok := kernVersions[model]; ok {
		lines = append(lines, "kern_version="+v)
	}
	if v, ok := cpuSubtypes[model]; ok {
		lines = append(lines, fmt.Sprintf("cpu_subtype=%d", v))
	}
	if v, ok := bootArgs[model]; ok {
		lines = append(lines, "boot_args="+v)
	}
	return writeFileAtomic(path, []byte(strings.Join(lines, "\n")+"\n"))
}
