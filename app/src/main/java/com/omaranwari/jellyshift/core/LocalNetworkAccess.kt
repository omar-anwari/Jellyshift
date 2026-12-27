package com.omaranwari.jellyshift.core

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.net.Inet6Address
import java.net.InetAddress
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Android 17 needs a permission to reach a server at home. Without it connections just time out, so we check first */
class LocalNetworkAccess(
    private val context: Context,
    private val scope: CoroutineScope,
    private val serverHost: () -> String?,
) {
    private val _missing = MutableStateFlow(false)

    /** True while the server they're signed in to is on the local network and we can't reach it */
    val missing: StateFlow<Boolean> = _missing.asStateFlow()
    private var check: Job? = null

    private val granted: Boolean
        get() = Build.VERSION.SDK_INT < Build.VERSION_CODES.CINNAMON_BUN ||
            context.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED

    suspend fun isMissingFor(host: String): Boolean = !granted && isLocal(host)

    /** Nothing tells us when a permission changes, so call this whenever a screen comes back */
    fun refresh() {
        check?.cancel()
        check = scope.launch { _missing.value = serverHost()?.let { isMissingFor(it) } ?: false }
    }

    companion object {
        /** Just the name, it only gets used on Android 17 and up */
        @SuppressLint("InlinedApi")
        const val PERMISSION = Manifest.permission.ACCESS_LOCAL_NETWORK

        suspend fun isLocal(host: String): Boolean {
            val name = host.lowercase()
            if (':' !in name && ('.' !in name || name.endsWith(".local"))) return true
            // A normal name can still point to an address at home
            val addresses = withContext(Dispatchers.IO) { catching { InetAddress.getAllByName(name).toList() }.getOrDefault(emptyList()) }
            return addresses.any { it.isSiteLocalAddress || it.isLinkLocalAddress || it.isUniqueLocal }
        }

        /** fc00::/7, Java only knows about the older kind */
        private val InetAddress.isUniqueLocal get() = this is Inet6Address && address[0].toInt() and 0xFE == 0xFC
    }
}
