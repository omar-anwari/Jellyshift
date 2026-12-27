package com.omaranwari.jellyshift.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

class NetworkStatus(context: Context) {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)

    /** Also true for a VPN that's running over mobile data */
    val isCellular: Boolean
        get() = connectivity.getNetworkCapabilities(connectivity.activeNetwork)
            ?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
}
