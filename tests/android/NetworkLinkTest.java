// SPDX-License-Identifier: GPL-3.0-or-later

package dev.idroid.panel;

public final class NetworkLinkTest {
    public static void main(String[] args) {
        // The blocked bit is bit 7 of a network-v4 record's flags, shared with
        // the kernel's NetworkRoute (kernel/network_route.h).
        if (NetworkLink.FLAG_BLOCKED != 0x80)
            throw new AssertionError("blocked bit is not 0x80: " + NetworkLink.FLAG_BLOCKED);
        // Cellular, switch on: today's behaviour, the record is unchanged.
        if (NetworkLink.gateFlags(0x076d, true) != 0x076d)
            throw new AssertionError("allowed cellular record changed");
        // Cellular, switch off: the record carries the blocked bit, and
        // nothing else about it changes (default bit, transport, cost).
        if (NetworkLink.gateFlags(0x076d, false) != (0x076d | 0x80))
            throw new AssertionError("blocked cellular record wrong: "
                    + Integer.toHexString(NetworkLink.gateFlags(0x076d, false)));
        if (NetworkLink.gateFlags(0x072d, false) != (0x072d | 0x80))
            throw new AssertionError("blocked unmetered cellular record wrong");
        // Wi-Fi and Ethernet are never blocked, switch off or on.
        if (NetworkLink.gateFlags(0x0727, false) != 0x0727)
            throw new AssertionError("Wi-Fi record blocked");
        if (NetworkLink.gateFlags(0x0727, true) != 0x0727)
            throw new AssertionError("allowed Wi-Fi record changed");
        if (NetworkLink.gateFlags(0x0735, false) != 0x0735)
            throw new AssertionError("Ethernet record blocked");
        // A full-tunnel VPN record carries no transport bits, so the gate
        // cannot see the cellular underneath it and leaves it alone.
        if (NetworkLink.gateFlags(0x0825, false) != 0x0825)
            throw new AssertionError("VPN record blocked");
        // A record without a default route is still blocked when cellular.
        if (NetworkLink.gateFlags(0x076c, false) != (0x076c | 0x80))
            throw new AssertionError("blocked non-default cellular record wrong");
        // The bit is idempotent: gating an already-blocked record changes nothing.
        if (NetworkLink.gateFlags(0x076d | 0x80, false) != (0x076d | 0x80))
            throw new AssertionError("double gate changed the record");
        System.out.println("NetworkLinkTest passed");
    }
}
