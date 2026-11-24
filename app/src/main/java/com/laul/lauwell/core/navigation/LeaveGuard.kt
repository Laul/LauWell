package com.laul.lauwell.core.navigation

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Lets the screen shown hold a tab switch (the rail or the bottom bar) until you confirm, e.g. Add
 * records on the open Fold while a card holds a value. The screen [hold]s while it has something to
 * lose and [release]s once it hasn't; the nav host switches tabs through [leave].
 */
class LeaveGuard {
    private var hold: ((proceed: () -> Unit) -> Unit)? = null

    /** From now on a tab switch calls [ask] with the switch, to run once confirmed. */
    fun hold(ask: (proceed: () -> Unit) -> Unit) {
        hold = ask
    }

    /** Drops [ask], if it is still the one held. */
    fun release(ask: (proceed: () -> Unit) -> Unit) {
        if (hold === ask) hold = null
    }

    fun leave(proceed: () -> Unit) {
        hold?.invoke(proceed) ?: proceed()
    }
}

/** The nav host's [LeaveGuard]; a fresh one, holding nothing, outside it (previews). */
val LocalLeaveGuard = staticCompositionLocalOf { LeaveGuard() }
