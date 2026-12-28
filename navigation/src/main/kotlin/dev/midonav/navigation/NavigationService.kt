package dev.midonav.navigation

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import dev.midonav.core.locale.AppLanguage
import dev.midonav.storage.MidoNavDatabase
import dev.midonav.storage.TripRepository
import dev.midonav.voice.VoiceGuide
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.text.DecimalFormat

/**
 * Foreground navigation service: collects GPS fixes with the screen off,
 * feeds [NavigationController], speaks maneuver announcements at useful
 * distances, announces rerouting when the driver leaves the route, and
 * records the finished trip locally.
 */
class NavigationService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val locationProvider by lazy { GpsLocationProvider(this) }
    private val voice by lazy { VoiceGuide(this) }
    private val trips by lazy { TripRepository(MidoNavDatabase.get(this).trips()) }

    private var startedAt: Long = 0L
    private var lastSpokenInstructionNode: Long = Long.MIN_VALUE
    private var lastSpokenAtDistance: Double = Double.POSITIVE_INFINITY
    private var wasOffRoute = false
    private var finished = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        voice.volumePercent = NavigationController.voiceVolumePercent
        voice.init(NavigationController.voiceLanguage)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (NavigationController.activeRoute == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        startForegroundWith(NavigationController.currentState())
        if (startedAt == 0L) {
            startedAt = System.currentTimeMillis()
            scope.launch {
                locationProvider.flow().collect { fix ->
                    val state = NavigationController.onFix(fix) ?: return@collect
                    onNavState(state)
                }
            }
        }
        return START_STICKY
    }

    private fun onNavState(state: NavState) {
        startForegroundWith(state)

        if (NavigationController.voiceEnabled && voice.ready.value) {
            val language = NavigationController.voiceLanguage
            val instruction = state.nextInstruction
            val distance = state.nextInstructionDistanceMeters
            if (instruction != null && distance != null) {
                val newInstruction = instruction.nodeId != lastSpokenInstructionNode
                val crossedThreshold = distance <= 300.0 && lastSpokenAtDistance > 300.0 ||
                    distance <= 100.0 && lastSpokenAtDistance > 100.0
                if (newInstruction || crossedThreshold) {
                    voice.speakInstruction(instruction, language, distance)
                    lastSpokenInstructionNode = instruction.nodeId
                    lastSpokenAtDistance = distance
                }
            }
            if (state.offRoute && !wasOffRoute) {
                voice.speak(voice.localizeAlert(VoiceGuide.Alert.RECALCULATING, language), language)
            }
        }
        wasOffRoute = state.offRoute

        if (state.arrived && !finished) {
            finished = true
            if (NavigationController.voiceEnabled && voice.ready.value) {
                val language = NavigationController.voiceLanguage
                voice.speak(voice.localizeAlert(VoiceGuide.Alert.ARRIVED, language), language)
            }
            val distance = state.progressMeters
            val mode = NavigationController.mode
            val start = startedAt
            scope.launch(Dispatchers.IO) {
                runCatching { trips.record(start, System.currentTimeMillis(), distance, mode) }
            }
            NavigationController.end()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun startForegroundWith(state: NavState?) {
        val text = when {
            state == null -> getString(android.R.string.search_go)
            state.arrived -> "Arrived"
            else -> {
                val remainingKm = DecimalFormat("0.0").format(state.remainingMeters / 1000.0)
                val street = state.nextInstruction?.streetName
                if (street.isNullOrBlank()) "$remainingKm km" else "$remainingKm km · $street"
            }
        }
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentTitle("MidoNav")
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    this, 0,
                    packageManager.getLaunchIntentForPackage(packageName),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            .build()
        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
        )
    }

    private fun createChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Navigation", NotificationManager.IMPORTANCE_LOW),
            )
        }
    }

    override fun onDestroy() {
        scope.cancel()
        voice.shutdown()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "midonav_navigation"
        private const val NOTIFICATION_ID = 1001

        fun start(context: Context, language: AppLanguage) {
            NavigationController.voiceLanguage = language
            val intent = Intent(context, NavigationService::class.java)
            androidx.core.content.ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.startService(Intent(context, NavigationService::class.java).setAction(ACTION_STOP))
            context.stopService(Intent(context, NavigationService::class.java))
            NavigationController.end()
        }

        private const val ACTION_STOP = "dev.midonav.navigation.STOP"
    }
}
