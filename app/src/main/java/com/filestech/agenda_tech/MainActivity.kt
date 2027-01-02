package com.filestech.agenda_tech

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Color
import android.os.Bundle
import android.os.PowerManager
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withResumed
import com.filestech.agenda_tech.data.local.db.AppDatabase
import com.filestech.agenda_tech.core.di.ApplicationScope
import com.filestech.agenda_tech.core.prefs.OneShotFlag
import com.filestech.agenda_tech.core.time.DeviceZone
import com.filestech.agenda_tech.domain.repository.LockRepository
import com.filestech.agenda_tech.domain.repository.SettingsRepository
import com.filestech.agenda_tech.domain.settings.AppSettings
import com.filestech.agenda_tech.domain.settings.ThemeMode
import com.filestech.agenda_tech.security.AppLockManager
import com.filestech.agenda_tech.security.BiometricGate
import com.filestech.agenda_tech.security.LockState
import com.filestech.agenda_tech.security.StrongBiometrics
import com.filestech.agenda_tech.security.keepSelectedTextInApp
import com.filestech.agenda_tech.system.alarm.ReminderScheduler
import com.filestech.agenda_tech.system.incoming.IncomingIntents
import com.filestech.agenda_tech.system.incoming.IncomingRequests
import com.filestech.agenda_tech.security.PickerRelockPolicy
import com.filestech.agenda_tech.ui.AppRoot
import com.filestech.agenda_tech.ui.LockedAppHost
import com.filestech.agenda_tech.ui.StartupFailureScreen
import com.filestech.agenda_tech.ui.lock.LockScreen
import com.filestech.agenda_tech.ui.util.AppNoticeDialog
import com.filestech.agenda_tech.ui.util.AppNotices
import com.filestech.agenda_tech.ui.util.ExternalActivityGuard
import com.filestech.agenda_tech.ui.util.LocalAppNotices
import com.filestech.agenda_tech.ui.util.LocalDeviceZone
import com.filestech.agenda_tech.ui.util.LocalExternalActivityGuard
import androidx.compose.runtime.CompositionLocalProvider
import com.filestech.agenda_tech.ui.theme.AgendaTechTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Provider

/**
 * Single Compose host ([FragmentActivity] so `androidx.biometric` can attach its fragment). Theme
 * and screenshot-blocking flag are driven by [SettingsRepository]; the optional app lock (PIN or
 * biometric) gates the whole UI via [AppLockManager] and re-locks when backgrounded.
 */
@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject lateinit var settingsRepository: SettingsRepository

    /** The phone's zone for every screen — see [LocalDeviceZone]. Light: a receiver, no database. */
    @Inject lateinit var deviceZone: DeviceZone
    @Inject lateinit var lockRepository: LockRepository
    @Inject lateinit var appLock: AppLockManager
    @Inject lateinit var biometricGate: BiometricGate

    /** What other apps ask to add, waiting for the app to be unlocked — see [receive]. */
    @Inject lateinit var incomingRequests: IncomingRequests

    /** Every message said once, whole even when it is long. */
    @Inject lateinit var notices: AppNotices

    /** Cf. [rearmRemindersOnce] — la passe doit survivre au cycle de vie de l'Activity. */
    @Inject @ApplicationScope lateinit var appScope: CoroutineScope

    /** Provider : le resoudre ouvrirait la base chiffree sur le thread principal. */
    @Inject lateinit var reminderScheduler: Provider<ReminderScheduler>

    // ROB-NEW-1 — the DB must be built before the reset flag is read, so a reset is reported on
    // THIS launch and not the next one. A Provider (not a direct field) keeps that ordering without
    // paying for it on the Main thread: building it opens the Keystore (IPC, slow on StrongBox),
    // reads the wrapped key off disk and decrypts it — all of which onCreate resolves on IO below.
    @Inject lateinit var appDatabaseProvider: Provider<AppDatabase>

    /** Guards against two overlapping biometric prompts — see [showBiometricPrompt]. Main thread only. */
    private var biometricPromptInFlight = false

    private companion object {
        /**
         * Portée PROCESSUS, pas Activity (audit AG-4) : une rotation hors de `configChanges`, ou
         * « ne pas conserver les activités », recrée l'Activity et relancerait la passe. Une seule
         * suffit — les alarmes ne s'évaporent pas pendant que l'application est ouverte.
         */
        val remindersRearmed = java.util.concurrent.atomic.AtomicBoolean(false)
    }

    /**
     * The latest value of [LockRepository.lockEnabled], readable **without suspending**.
     *
     * Audit F13 — [onStop] used to launch a coroutine to answer "is a lock configured?" before it
     * could re-lock. The system takes the Recents snapshot *around* `onStop`, not after whatever it
     * started has finished, so with "block screenshots" off and a PIN configured the window was still
     * `UNLOCKED` — and therefore still without `FLAG_SECURE` — at the moment the snapshot was taken.
     * The LOCK-2 guarantee stated in `SECURITY.md` ("the Recents snapshot can never leak") did not
     * hold in exactly the configuration it was written for.
     *
     * Mirroring the flow into a field is what makes the decision synchronous.
     *
     * ## Why `null` and not `false` (audit S3)
     *
     * The first version of this field defaulted to `false`, i.e. "no lock configured", before anything
     * had been read. That traded a timing defect for a **fail-open** one: an Activity recreated while
     * the process was already `UNLOCKED` — a configuration change outside the `configChanges` list, or
     * "don't keep activities" — could reach `onStop` in that window, and `onStop` would then do
     * nothing at all: no `FLAG_SECURE`, no re-lock. This repo has treated failing open as unacceptable
     * since F1; a default that means "no protection" is exactly that.
     *
     * Three states, and the two questions are answered differently on purpose:
     *  - raising `FLAG_SECURE` treats `null` like "locked" — it costs nothing, it is reversible on the
     *    next resume, and a Recents snapshot cannot be taken back;
     *  - re-locking requires a firm `true` — locking with no PIN configured would strand the user on a
     *    lock screen with nothing to type, which is the one outcome worse than a missed re-lock.
     *
     * `@Volatile` by prudence rather than by necessity: both writers and the reader are on the Main
     * thread today (`lifecycleScope` is `Dispatchers.Main.immediate`), but nothing in the type says so.
     */
    @Volatile
    private var lockConfigured: Boolean? = null

    /**
     * The latest value of the user's "block screenshots" preference, readable without suspending.
     *
     * Audit SEC-5 — [onPause] raises `FLAG_SECURE` unconditionally, and the comment there used to
     * claim the `LaunchedEffect` would clear it again on resume. It cannot: that effect is keyed on
     * `(flagSecure, lockState)`, and **neither changes** when the app comes back from an `onPause`
     * that was never followed by an `onStop` — a system permission dialog, a share sheet, multi-window.
     * So a user who had explicitly allowed screenshots lost them, silently, until something else
     * happened to move the lock state.
     *
     * Raising and clearing now happen at the same level of the lifecycle instead of one being
     * delegated to an effect that does not observe the resume.
     */
    @Volatile
    private var blockScreenshots = false

    /**
     * Spares the re-lock when the app leaves the foreground for a picker it opened itself — "no PIN
     * again while the user is inside the app". Told of [onPause] and [onResume], read at [onStart] and
     * [onStop]; every screen reports its launches through [externalActivityGuard]. Main thread only.
     */
    private val pickerRelock = PickerRelockPolicy()

    /** One instance for the activity's life: a new one per recomposition would invalidate every screen. */
    private val externalActivityGuard = ExternalActivityGuard { pickerRelock.onExternalActivityLaunched() }

    /**
     * Registered only while [pickerRelock] spares a stop: the screen turning off with a picker open
     * locks the app at once (Patrice, 2026-09-15). Without it, a phone put down on an open picker would
     * reopen unlocked for up to [PickerRelockPolicy.RETURN_GRACE_MS]. Delivered on the Main thread.
     */
    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (pickerRelock.onScreenOff() && lockConfigured == true) appLock.lock()
        }
    }
    private var screenOffReceiverRegistered = false

    /**
     * True when the database refused to open, so the UI shows an explanation instead of nothing.
     *
     * Compose state rather than a Toast (audit DR-1): the message has to stay on screen — it tells
     * the user their agenda is intact and what to do — and a Toast on a process that has nothing else
     * to display would flash once and leave a blank app.
     *
     * Also what lifts the splash in that case: the splash otherwise waits for the lock to be resolved,
     * and a failure leaves the lock as it is.
     */
    private var startupFailure by mutableStateOf(false)

    /**
     * Whether the theme on screen is the dark one; `null` until the first composition, when only the
     * phone's theme is known. Read by [drawSystemBars].
     */
    private var darkThemeShown: Boolean? = null

    /**
     * Draws behind the status and navigation bars, with icons that stand out on the theme the APP
     * shows. Left to its default, `enableEdgeToEdge` looks at the PHONE's theme: with the app dark and
     * the phone light, the clock and the notification icons came out dark on a dark screen.
     *
     * The answer is read from [darkThemeShown] each time, never captured. `enableEdgeToEdge` applies
     * the styles of its FIRST call again at every configuration change, and a later call does not
     * replace them: with the defaults in [onCreate], the phone turning dark or light while the app was
     * open undid the correction (measured on Android 14, androidx.activity 1.13.0).
     */
    private fun drawSystemBars() {
        val isDark = { resources: Resources -> darkThemeShown ?: resources.configuration.isNight() }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT, isDark),
            // The library's own default scrims, which it keeps private.
            navigationBarStyle = SystemBarStyle.auto(
                Color.argb(0xe6, 0xFF, 0xFF, 0xFF),
                Color.argb(0x80, 0x1b, 0x1b, 0x1b),
                isDark,
            ),
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // A startup failure lifts the splash by itself: the lock is not the way to do it (see the
        // failure branch below).
        installSplashScreen().setKeepOnScreenCondition {
            appLock.state.value == LockState.UNKNOWN && !startupFailure
        }
        // Taken, then put out of reach of everything else: what is left is a plain launch. The first view model
        // created on the activity — the lock screen's — copies every extra of its intent, and one of a class
        // this app does not have would crash it there; the navigation would take its data for the address of a
        // screen (security review, 2027-01-02).
        val received = intent
        setIntent(plainLaunch())
        super.onCreate(savedInstanceState)
        // Recreated, the activity is handed the intent it was first started with: already answered.
        if (savedInstanceState == null) receive(received)

        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        // Before the first field exists: the selection toolbar's "Translate" would hand the selected
        // text of an event to another app. See `keepSelectedTextInApp`.
        keepSelectedTextInApp()
        drawSystemBars()

        // The splash stays up while the lock state is UNKNOWN, so this whole chain runs before any UI
        // is shown — without blocking the Main thread on Keystore/disk.
        lifecycleScope.launch {
            // Audit DR-1 — the other half of D1.
            //
            // Removing `.fallbackToDestructiveMigrationOnDowngrade(false)` was right: it armed the
            // wipe it claimed to forbid. But it was also the only thing that ever *recovered* from an
            // unopenable database, and nothing replaced it. Room now throws, this coroutine had no
            // guard, and an uncaught throw out of `lifecycleScope.launch` kills the process — behind
            // a splash that never lifts, on every launch, for ever. `allowBackup=false`, no export
            // possible because the app never starts: the only way out was "clear data", i.e. exactly
            // the erasure D1 removed, inflicted by hand and with no explanation.
            //
            // The trade is deliberate and unchanged — the agenda is NOT touched. What changes is that
            // the user is told so, and told what their options are, instead of watching the app die.
            val opened = runCatching { withContext(Dispatchers.IO) { appDatabaseProvider.get() } }
            // This Activity finishing during the opening (Back on the splash) cancels the coroutine, and
            // then whatever came out of the opening is not this screen's to act on: no message for a
            // dead screen, no one-shot notice consumed for nobody. Asked of the coroutine, not of the
            // exception: a real failure that races the cancellation comes out as itself, not as a
            // CancellationException.
            ensureActive()
            if (opened.isFailure) {
                Timber.e(
                    "Database refused to open (%s) — data left untouched",
                    opened.exceptionOrNull()?.javaClass?.simpleName,
                )
                // Lifts the splash (see its condition) and shows the explanation. The lock is NOT
                // touched: AppLockManager outlives this Activity, and an UNLOCKED written here — after
                // this screen was stopped, for instance — would let the next Activity of the process
                // compose the agenda before anything locks it. Only a PIN or a fingerprint accepted,
                // or a lock that is not configured at all, unlocks the app.
                startupFailure = true
                return@launch
            }
            // SEC/ROB-1 — if an unrecoverable Keystore failure forced a DB reset, tell the user (once)
            // rather than losing their data silently. Read only after the DB was actually built.
            notices.showOnce(this@MainActivity, OneShotFlag.DATABASE_RESET, R.string.db_reset_notice)
            // Audit S15 — same rule, other file: a corrupted settings store is replaced with defaults,
            // and since it carries `lock_enabled` that silently switches the app lock off. The lock
            // cannot be restored (the PIN wrap died with the file, and locking someone out of their
            // own agenda with nothing to type would be worse), so the least we owe them is to say it.
            notices.showOnce(this@MainActivity, OneShotFlag.SETTINGS_RESET, R.string.settings_reset_notice)
            // Same rule, third file: a reboot pass that ran out of expansion allowance leaves some
            // recurring reminders unarmed until their event is saved again. Said out loud, for the
            // reason the two notices above exist — the app must not know something is wrong with the
            // user's reminders and keep it to itself.
            notices.showOnce(this@MainActivity, OneShotFlag.REMINDERS_INCOMPLETE, R.string.reminders_incomplete_notice)
            val enabled = lockRepository.isLockEnabled()
            // Settles [lockConfigured] on the very first pass, so the window where onStop knows
            // nothing is as short as the splash — see the field's KDoc.
            lockConfigured = enabled
            if (enabled) appLock.lock() else appLock.unlock()

            rearmRemindersOnce()
        }

        // Kept up to date for [onStop], which cannot wait for a suspend read. Collected on
        // lifecycleScope rather than repeatOnLifecycle on purpose: the value has to be current
        // *while the Activity is stopped*, which is the one moment repeatOnLifecycle would not cover.
        lifecycleScope.launch {
            lockRepository.lockEnabled.collect { lockConfigured = it }
        }

        // Audit SEC-5 — le pendant de [lockConfigured] pour le réglage « bloquer les captures ».
        // [onResume] doit pouvoir rabaisser le drapeau sans attendre une lecture suspendue, pour la
        // même raison qu'onStop doit pouvoir le lever.
        lifecycleScope.launch {
            settingsRepository.settings.collect { blockScreenshots = it.flagSecure }
        }

        setContent {
            val settings by settingsRepository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
            val lockState by appLock.state.collectAsStateWithLifecycle()
            val zone by deviceZone.zone.collectAsStateWithLifecycle()
            val useDarkTheme = when (settings.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            DisposableEffect(useDarkTheme) {
                darkThemeShown = useDarkTheme
                drawSystemBars()
                onDispose {}
            }

            // LOCK-2 — keep FLAG_SECURE forced whenever the lock is active or unresolved, regardless
            // of the user's "block screenshots" preference: the lock screen (and the Recents snapshot
            // taken as we background) must never leak the PIN field or calendar content.
            LaunchedEffect(settings.flagSecure, lockState) {
                val forceSecure = settings.flagSecure || lockState != LockState.UNLOCKED
                if (forceSecure) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }

            AgendaTechTheme(useDarkTheme = useDarkTheme) {
                // Every activity-for-result the screens open reports here first, so the picker it
                // opens does not lock the app behind the user (see PickerRelockPolicy).
                CompositionLocalProvider(
                    LocalExternalActivityGuard provides externalActivityGuard,
                    LocalDeviceZone provides zone,
                    LocalAppNotices provides notices,
                ) {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        when {
                            startupFailure -> StartupFailureScreen()
                            lockState == LockState.UNKNOWN -> Unit // splash keeps covering until resolved
                            else -> LockedAppHost(
                                locked = lockState == LockState.LOCKED,
                                lockScreen = { LockScreen(onRequestBiometric = ::showBiometricPrompt) },
                            ) { navController -> AppRoot(navController, incomingRequests) }
                        }
                    }
                    AppNoticeDialog(notices, locked = lockState != LockState.UNLOCKED)
                }
            }
        }
    }

    /**
     * Audit S5 — raises `FLAG_SECURE` one lifecycle step earlier than the re-lock.
     *
     * `onStop` was already synchronous (F13), but "synchronous" only orders our own two statements.
     * `Window.addFlags` reaches WindowManagerService through `requestLayout()`, i.e. on the **next**
     * traversal, while the task snapshot is taken by WMS around the same transition. That the flag
     * wins that race was never measured, and `SECURITY.md` was claiming the snapshot "can never leak".
     *
     * `onPause` precedes `onStop` by several frames in every path, which gives the traversal time to
     * land. It is cheap because [onResume] lowers it again when the preference allows — an earlier
     * version of this comment said the `LaunchedEffect` would, which was false: that effect is keyed
     * on `(flagSecure, lockState)` and a resume changes neither (audit SEC-5).
     *
     * **Locking** stays in `onStop` on purpose: the biometric prompt goes through `onPause`, so
     * re-locking here would fight the very unlock the user just started.
     */
    override fun onPause() {
        super.onPause()
        pickerRelock.onPaused()
        if (lockConfigured != false) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    /**
     * Undoes what [onPause] did, when — and only when — the user asked for it.
     *
     * Symmetry with [onPause] is the whole point (audit SEC-5): the flag is raised at a lifecycle
     * callback, so it has to be lowered at one too. Delegating the lowering to the `LaunchedEffect`
     * looked equivalent and was not, because that effect only runs when its keys change and a resume
     * changes neither.
     *
     * The two conditions are the same ones the effect applies, read synchronously: nothing is lowered
     * while the lock still guards the screen, or while its state is unresolved.
     */
    override fun onResume() {
        super.onResume()
        // A launch that only paused the activity (a translucent permission dialog, a picker that
        // failed to open) must not leave a pass for a later press on Home.
        pickerRelock.onResumed()
        if (!blockScreenshots && appLock.state.value == LockState.UNLOCKED) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    /**
     * Back from a picker the app opened: locks after all when the user took longer than
     * [PickerRelockPolicy.RETURN_GRACE_MS], so a phone left on an open picker does not reopen an
     * unlocked agenda. `locksOnReturn()` is evaluated first so the pending stop is always consumed.
     */
    override fun onStart() {
        super.onStart()
        unregisterScreenOffReceiver()
        if (pickerRelock.locksOnReturn() && lockConfigured == true) appLock.lock()
    }

    /**
     * Brought back by an intent — a reminder notification, the widget, the launcher icon — while a
     * picker the app opened was on top. `singleTask` destroys the picker and resumes this activity
     * without another `onStop`, so without this the only check left was the 3-minute bound (pre-tag
     * audit of v1.1.1). Entering the app from outside locks, as `SECURITY.md` states.
     */
    override fun onNewIntent(intent: Intent) {
        // Not the intent itself, for the reason told in [onCreate]: what listens here would read its extras.
        super.onNewIntent(plainLaunch())
        if (pickerRelock.onExternalIntent()) {
            unregisterScreenOffReceiver()
            if (lockConfigured == true) appLock.lock()
        }
        receive(intent)
    }

    private fun plainLaunch(): Intent = Intent.makeMainActivity(componentName)

    /**
     * Keeps what another app asks to add — a calendar file, or a new event — for the screens to open once
     * the lock lets them. Nothing is read from the file here, and nothing is ever written without the user.
     */
    private fun receive(intent: Intent?) {
        val zone = ZoneId.systemDefault()
        intent?.let { IncomingIntents.read(it, packageName, zone, LocalDate.now(zone)) }?.let(incomingRequests::offer)
    }

    override fun onStop() {
        super.onStop()
        // Audit F13 — re-lock when the app leaves the foreground, synchronously.
        //
        // FLAG_SECURE is raised again rather than left to the LaunchedEffect that normally owns it:
        // that effect reacts to the lock state, so it can only run *after* the state has changed,
        // which is one frame too late. [onPause] has already raised it; this is the belt to that
        // brace, and it costs one idempotent call.
        //
        // Nothing is cleared when no lock is configured: that is the user's "allow screenshots"
        // preference, and honouring it is the whole reason the flag is not simply pinned on.
        //
        // The two questions are answered differently, and the asymmetry is the point (audit S3):
        // "unknown" protects the snapshot, because that is free and reversible; only a firm "yes"
        // locks, because locking without a PIN to type is a dead end. See [lockConfigured].
        if (lockConfigured != false) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        // "No PIN again while the user is inside the app": a picker the app opened itself does not
        // lock it (PickerRelockPolicy). Consumed on every stop, before the lock decision, so a launch
        // made while no lock was configured cannot leave a pass for a later stop.
        var sparedForPicker = pickerRelock.sparesLockOnStop()
        if (sparedForPicker) {
            // Registered BEFORE the screen check (Gemini Pro review, 2026-09-15): the screen can turn
            // off while the picker is opening, i.e. before this onStop, and that broadcast would be
            // missed by a receiver registered afterwards. Both run on the Main thread, so nothing can
            // slip between the registration and the check: a screen already off is seen here, a later
            // one reaches the receiver.
            registerScreenOffReceiver()
            if (!getSystemService(PowerManager::class.java).isInteractive) {
                unregisterScreenOffReceiver()
                pickerRelock.onScreenOff()
                sparedForPicker = false
            }
        }
        if (lockConfigured == true && !sparedForPicker) appLock.lock()
    }

    override fun onDestroy() {
        unregisterScreenOffReceiver()
        super.onDestroy()
    }

    /** Idempotent. `ACTION_SCREEN_OFF` is a protected system broadcast: `RECEIVER_NOT_EXPORTED` still gets it. */
    private fun registerScreenOffReceiver() {
        if (screenOffReceiverRegistered) return
        ContextCompat.registerReceiver(
            this,
            screenOffReceiver,
            IntentFilter(Intent.ACTION_SCREEN_OFF),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        screenOffReceiverRegistered = true
    }

    private fun unregisterScreenOffReceiver() {
        if (!screenOffReceiverRegistered) return
        unregisterReceiver(screenOffReceiver)
        screenOffReceiverRegistered = false
    }

    /**
     * Ré-arme toutes les alarmes de rappel, une fois par processus (audit AG-4).
     *
     * ## Pourquoi c'était nécessaire
     *
     * `rescheduleAll()` n'était atteignable que depuis `BOOT_COMPLETED`, depuis le receiver d'alarme
     * exacte (API 31-32 seulement) et depuis une restauration. Or **« Forcer l'arrêt »** — quelques
     * tapes dans les réglages, ou une veille agressive constructeur — annule toutes les alarmes de
     * l'application et la met à l'état *stopped*. Rien ne les réarmait ensuite : ni au lancement
     * suivant, ni jamais, jusqu'au prochain redémarrage du téléphone. Les rappels disparaissaient en
     * silence, ce qui est la seule panne qu'un agenda ne peut pas se permettre.
     *
     * L'asymétrie était frappante : la sauvegarde automatique, elle, EST ré-armée au lancement
     * (`MainApplication.onCreate`), avec un commentaire expliquant que le réglage peut survivre à la
     * base de WorkManager. Le raisonnement vaut mot pour mot pour les alarmes, qui sont plus fragiles.
     *
     * ## Pourquoi ici, et pas dans `MainApplication`
     *
     * `Application.onCreate` s'exécute à **tout** démarrage de processus — y compris celui que le
     * système déclenche pour redessiner un widget, soit toutes les demi-heures. `rescheduleAll()`
     * relit tous les rappels et déplie leurs récurrences : ce n'est pas une passe à payer si souvent.
     * Une ouverture réelle de l'application est à la fois plus rare et exactement le moment où
     * l'utilisateur revient après le « forcer l'arrêt » qu'il vient de faire.
     *
     * Sur [ApplicationScope] et non `lifecycleScope` : la passe doit survivre à une rotation ou à un
     * départ immédiat de l'écran. Idempotente par construction — `setExactAndAllowWhileIdle` remplace
     * l'alarme de même `requestCode` — donc la relancer ne duplique rien.
     */
    private fun rearmRemindersOnce() {
        if (remindersRearmed.getAndSet(true)) return
        appScope.launch {
            runCatching { withContext(Dispatchers.IO) { reminderScheduler.get().rescheduleAll() } }
                .onFailure { Timber.w(it, "Reminder re-arm on launch failed") }
        }
    }

    private fun showBiometricPrompt() {
        // Audit F3 — Class 3 only; the rationale and the tier live in StrongBiometrics so the prompt
        // and the settings toggle can never disagree about what "biometric unlock" means.
        val allowed = StrongBiometrics.allowedAuthenticators
        if (!StrongBiometrics.isAvailable(this)) return

        // The lock screen asks automatically on display and again on every tap of its button, and the
        // preparation below is slow enough to sit between the two. Two overlapping calls would each
        // reach authenticate() and fight over the same prompt fragment, so only one runs at a time.
        if (biometricPromptInFlight) return
        biometricPromptInFlight = true

        lifecycleScope.launch {
            try {
                // Audit F3 — the unlock is gated on a Keystore operation the OS only permits after a
                // Class 3 authentication, not on the success callback alone. Preparing it generates
                // the key on first use: an IPC to keystore2, slow enough on StrongBox to matter, so it
                // stays off the Main thread like every other Keystore call in this app.
                val preparation = withContext(Dispatchers.IO) { biometricGate.prepare() }
                val cipher = when (preparation) {
                    is BiometricGate.Preparation.Ready -> preparation.cipher
                    BiometricGate.Preparation.Invalidated -> {
                        onBiometricKeyInvalidated()
                        return@launch
                    }
                    BiometricGate.Preparation.Unavailable -> {
                        // The button is drawn from canAuthenticate(), which says nothing about whether
                        // the Keystore can actually produce a cipher. Say so instead of doing nothing.
                        notices.show(this@MainActivity, R.string.lock_biometric_failed, whileLocked = true)
                        return@launch
                    }
                }

                val prompt = BiometricPrompt(
                    this@MainActivity,
                    ContextCompat.getMainExecutor(this@MainActivity),
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                            // Audit S6 — this callback is delivered on the Main executor, and
                            // `verify()` runs `cipher.doFinal` on an AndroidKeyStore key: another IPC
                            // to keystore2. The comment twenty lines above says every Keystore call in
                            // this app stays off the Main thread; this one did not, so the claim was
                            // false at the moment it mattered most — the tap that unlocks the app.
                            val cipherUsed = result.cryptoObject?.cipher
                            lifecycleScope.launch {
                                val ok = withContext(Dispatchers.IO) { biometricGate.verify(cipherUsed) }
                                if (ok) {
                                    appLock.unlock()
                                } else {
                                    // The prompt said yes but the crypto could not run: precisely the
                                    // case the CryptoObject exists to catch. Stay locked; PIN is on screen.
                                    notices.show(
                                        this@MainActivity,
                                        R.string.lock_biometric_failed,
                                        whileLocked = true,
                                    )
                                }
                            }
                        }
                    },
                )
                val info = BiometricPrompt.PromptInfo.Builder()
                    .setTitle(getString(R.string.lock_biometric_title))
                    .setNegativeButtonText(getString(R.string.lock_use_pin))
                    .setAllowedAuthenticators(allowed)
                    .build()
                // authenticate() commits a fragment transaction, which throws once the activity has
                // saved its state — reachable by simply leaving the app while the key is being
                // prepared, since lifecycleScope survives onStop. Waiting for RESUMED rather than
                // bailing out means the prompt is still there when the user comes back, and a
                // destroyed activity cancels this coroutine instead of crashing it.
                lifecycle.withResumed { prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher)) }
            } finally {
                biometricPromptInFlight = false
            }
        }
    }

    /**
     * Biometrics were re-enrolled, so the gate key is gone for good. Turn the preference off — it can
     * no longer be honoured — and say so, instead of leaving a button that fails every time.
     */
    private fun onBiometricKeyInvalidated() {
        lifecycleScope.launch {
            lockRepository.setBiometricEnabled(false)
            notices.show(this@MainActivity, R.string.lock_biometric_enrollment_changed, whileLocked = true)
        }
    }
}

private fun Configuration.isNight(): Boolean =
    uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
