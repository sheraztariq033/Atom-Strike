package com.example.monetization

import android.content.Context

/**
 * Installs the build-variant-appropriate Firebase App Check provider factory.
 *
 * Debug builds supply an implementation backed by `DebugAppCheckProviderFactory`, while release
 * builds supply a production implementation backed by `PlayIntegrityAppCheckProviderFactory`.
 */
fun interface AppCheckProviderInstaller {
    fun install(context: Context)
}
