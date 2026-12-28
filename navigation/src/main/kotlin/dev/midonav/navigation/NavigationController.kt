package dev.midonav.navigation

import dev.midonav.core.locale.AppLanguage
import dev.midonav.routing.RouteResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Process-wide holder for the active navigation session. The UI sets it when
 * the user starts navigation; [NavigationService] consumes it, and the UI
 * observes [state] for the navigation HUD. Kept deliberately tiny: all
 * progress math lives in [NavigationEngine].
 */
object NavigationController {

    private val _state = MutableStateFlow<NavState?>(null)
    val state: StateFlow<NavState?> = _state

    @Volatile
    var activeRoute: RouteResult? = null
        private set

    @Volatile
    var mode: String = "car"
        private set

    @Volatile
    var voiceLanguage: AppLanguage = AppLanguage.EN

    @Volatile
    var voiceEnabled: Boolean = true

    @Volatile
    var voiceVolumePercent: Int = 80

    private var engine: NavigationEngine? = null

    val isActive: Boolean get() = engine != null

    fun begin(route: RouteResult, mode: String) {
        activeRoute = route
        this.mode = mode
        engine = NavigationEngine(route)
        _state.value = null
    }

    fun end() {
        engine = null
        activeRoute = null
        _state.value = null
    }

    fun onFix(fix: LocationFix): NavState? {
        val currentEngine = engine ?: return null
        val newState = currentEngine.onFix(fix)
        _state.value = newState
        return newState
    }

    fun currentState(): NavState? = engine?.lastState()
}
