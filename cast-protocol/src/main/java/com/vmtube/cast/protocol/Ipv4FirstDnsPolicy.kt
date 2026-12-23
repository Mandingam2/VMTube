package com.vmtube.cast.protocol

import java.net.Inet4Address
import java.net.InetAddress

/**
 * Reorders DNS lookup results so IPv4 addresses are attempted before IPv6 while
 * preserving IPv6 fallback on IPv6-only networks (e.g., cellular).
 */
object Ipv4FirstDnsPolicy {
    fun prioritizeIpv4(addresses: List<InetAddress>): List<InetAddress> {
        if (addresses.size <= 1) return addresses
        val v4 = ArrayList<InetAddress>(addresses.size)
        val other = ArrayList<InetAddress>(addresses.size)
        for (addr in addresses) {
            if (addr is Inet4Address) v4.add(addr) else other.add(addr)
        }
        if (v4.isEmpty() || other.isEmpty()) return addresses
        v4.addAll(other)
        return v4
    }
}
