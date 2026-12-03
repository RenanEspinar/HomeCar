package io.homeassistant.companion.android.homecar

import androidx.fragment.app.FragmentActivity

// The legacy projection adapter is intentionally not packaged in minimal builds.
object HomeCarIntegration {
    @Suppress("UNUSED_PARAMETER")
    suspend fun show(activity: FragmentActivity) = Unit
}
