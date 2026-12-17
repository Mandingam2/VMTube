package com.vmtube.app.core.util

enum class NetworkTransportKind {
    UNMETERED_WIFI,
    CELLULAR_MOBILE,
    OFFLINE
}

object NetworkDownloadPolicy {

    fun isDownloadAllowed(
        transport: NetworkTransportKind,
        allowMobileData: Boolean
    ): Boolean = when (transport) {
        NetworkTransportKind.UNMETERED_WIFI -> true
        NetworkTransportKind.CELLULAR_MOBILE -> allowMobileData
        NetworkTransportKind.OFFLINE -> false
    }

    fun shouldWaitForWifi(
        transport: NetworkTransportKind,
        allowMobileData: Boolean
    ): Boolean = transport == NetworkTransportKind.CELLULAR_MOBILE && !allowMobileData
}
