package com.example

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.foundation.background
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.ai.ContractAiAnalyzer
import com.example.data.AppSettings
import com.example.data.AppSettingsRepository
import com.example.data.ContractRepository
import com.example.data.EncryptedPdfSyncManager
import com.example.data.ExpiryReminderRepository
import com.example.data.local.OfflineCacheRepository
import com.example.notifications.ReminderHelper
import com.example.security.BiometricAuthHelper
import com.example.security.BiometricCapabilityStatus
import com.example.security.configureAppCheck
import com.egycloud.secureid.EgyCloudSecureId
import com.egycloud.secureid.model.PasskeyMode
import com.egycloud.secureid.model.QrChallengePurpose
import com.egycloud.secureid.model.QrConsumeValidationResult
import com.egycloud.secureid.session.ServerStrongAuthGrant
import com.egycloud.secureid.session.StrongAuthGrantBinding
import com.example.ui.ContractDetailViewModel
import com.example.ui.ContractsViewModel
import com.example.ui.SecurityCenterViewModel
import com.example.ui.SharedSpaceViewModel
import com.example.ui.auth.GoogleAuthHelper
import com.example.ui.components.AgreementAuthenticityCheckerDialog
import com.example.ui.components.BiometricVaultLockScreen
import com.example.ui.components.DynamicQrChallengeDialog
import com.example.ui.components.QrActionConfirmationDialog
import com.example.ui.components.SecureQrScannerDialog
import com.example.ui.components.StrongAuthVerificationDialog
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ContractDetailScreen
import com.example.ui.screens.ContractsHomeScreen
import com.example.ui.screens.IdentityVerificationScreen
import com.example.ui.screens.SecurityCenterScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SharedSpaceScreen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.example.ui.theme.EtafaqnaTheme
import com.example.util.DeepLinkSanitizer
import com.example.util.NetworkMonitor
import com.example.util.SanitizedDeepLink
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable
object ContractsHomeRoute

@Serializable
data class ContractDetailRoute(val contractId: String)

@Serializable
data class SharedSpaceRoute(val spaceId: String)

@Serializable
object IdentityVerificationRoute

@Serializable
object SettingsRoute

@Serializable
object SecurityCenterRoute

private data class PendingStrongAuthRequest(
    val title: String,
    val subtitle: String,
    val allowRecoveryCode: Boolean = true,
    val binding: StrongAuthGrantBinding? = null,
    val onGranted: (ServerStrongAuthGrant) -> Unit
)

class MainActivity : FragmentActivity() {

    private var pendingInviteCodeState by mutableStateOf<String?>(null)
    private var pendingDeepLinkState by mutableStateOf<SanitizedDeepLink?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        handleDeepLinkIntent(intent)

        val app = application as EtafaqnaApp
        val repository = app.contractRepository
        val settingsRepository = app.appSettingsRepository
        val offlineCacheRepository = app.offlineCacheRepository
        val contractAiAnalyzer = app.contractAiAnalyzer
        val networkMonitor = app.networkMonitor
        val secureIdSdk = app.secureIdSdk
        val encryptedPdfSyncManager = app.encryptedPdfSyncManager
        val expiryReminderRepository = app.expiryReminderRepository

        setContent {
            val settings by settingsRepository.settings.collectAsStateWithLifecycle()
            EtafaqnaTheme(
                palette = settings.themePalette,
                animatedBackgroundEnabled = settings.animatedBackgroundEnabled,
                animationsEnabled = settings.animationsEnabled
            ) {
                var showThemes by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
                var welcome by remember { mutableStateOf(savedInstanceState == null && settings.animationsEnabled) }
                LaunchedEffect(Unit) {
                    kotlinx.coroutines.delay(850)
                    welcome = false
                }
                AppContent(
                    onThemes = { showThemes = true },
                    repository = repository,
                    settingsRepository = settingsRepository,
                    offlineCacheRepository = offlineCacheRepository,
                    contractAiAnalyzer = contractAiAnalyzer,
                    networkMonitor = networkMonitor,
                    secureIdSdk = secureIdSdk,
                    encryptedPdfSyncManager = encryptedPdfSyncManager,
                    expiryReminderRepository = expiryReminderRepository,
                    settings = settings,
                    pendingInviteCode = pendingInviteCodeState,
                    pendingDeepLink = pendingDeepLinkState,
                    onConsumePendingInvite = { pendingInviteCodeState = null },
                    onConsumePendingDeepLink = { pendingDeepLinkState = null }
                )
                if (showThemes) {
                    com.example.ui.screens.ThemePicker(settings.themePalette, settingsRepository::setThemePalette) {
                        showThemes = false
                    }
                }
                AnimatedVisibility(visible = welcome, exit = fadeOut(tween(190))) {
                    Box(Modifier.fillMaxSize().background(com.example.ui.theme.LocalAppPalette.current.background)
                        .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } }
                        .padding(24.dp), contentAlignment = Alignment.Center) {
                        com.example.ui.components.WelcomePanel()
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDeepLinkIntent(intent)
    }

    private fun handleDeepLinkIntent(intent: Intent?) {
        val sanitized = DeepLinkSanitizer.parseUri(intent?.data) ?: return
        pendingDeepLinkState = sanitized
        if (sanitized is SanitizedDeepLink.JoinInvite) {
            pendingInviteCodeState = sanitized.inviteCode
        }
    }
}

@Composable
private fun AppContent(
    onThemes: () -> Unit,
    repository: ContractRepository,
    settingsRepository: AppSettingsRepository,
    offlineCacheRepository: OfflineCacheRepository,
    contractAiAnalyzer: ContractAiAnalyzer,
    networkMonitor: NetworkMonitor,
    secureIdSdk: EgyCloudSecureId,
    encryptedPdfSyncManager: EncryptedPdfSyncManager,
    expiryReminderRepository: ExpiryReminderRepository,
    settings: AppSettings,
    pendingInviteCode: String?,
    pendingDeepLink: SanitizedDeepLink?,
    onConsumePendingInvite: () -> Unit,
    onConsumePendingDeepLink: () -> Unit
) {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(
            onThemes = onThemes,
            pendingInviteCode = pendingInviteCode,
            onAuthSuccess = { currentUser = Firebase.auth.currentUser }
        )
    } else {
        val uid = user.uid
        key(uid) {
            AuthenticatedNavHost(
                onThemes = onThemes,
                currentUserId = uid,
                repository = repository,
                settingsRepository = settingsRepository,
                offlineCacheRepository = offlineCacheRepository,
                contractAiAnalyzer = contractAiAnalyzer,
                networkMonitor = networkMonitor,
                secureIdSdk = secureIdSdk,
                encryptedPdfSyncManager = encryptedPdfSyncManager,
                expiryReminderRepository = expiryReminderRepository,
                settings = settings,
                pendingDeepLink = pendingDeepLink,
                onConsumePendingInvite = onConsumePendingInvite,
                onConsumePendingDeepLink = onConsumePendingDeepLink
            )
        }
    }
}

@Composable
private fun AuthenticatedNavHost(
    onThemes: () -> Unit,
    currentUserId: String,
    repository: ContractRepository,
    settingsRepository: AppSettingsRepository,
    offlineCacheRepository: OfflineCacheRepository,
    contractAiAnalyzer: ContractAiAnalyzer,
    networkMonitor: NetworkMonitor,
    secureIdSdk: EgyCloudSecureId,
    encryptedPdfSyncManager: EncryptedPdfSyncManager,
    expiryReminderRepository: ExpiryReminderRepository,
    settings: AppSettings,
    pendingDeepLink: SanitizedDeepLink?,
    onConsumePendingInvite: () -> Unit,
    onConsumePendingDeepLink: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val navController = rememberNavController()
    val fragmentActivity = remember(context) { BiometricAuthHelper.findFragmentActivity(context) }
    val isOnline by networkMonitor.isOnline.collectAsStateWithLifecycle(initialValue = networkMonitor.isCurrentlyOnline())
    val encryptedPdfSyncStatus by encryptedPdfSyncManager.status.collectAsStateWithLifecycle()

    LaunchedEffect(settings.autoSyncEncryptedPdfToStorage, isOnline, currentUserId) {
        if (settings.autoSyncEncryptedPdfToStorage && isOnline) {
            encryptedPdfSyncManager.syncPendingNow()
        }
    }

    val contractsViewModel: ContractsViewModel = viewModel(
        key = "contracts_$currentUserId",
        factory = ContractsViewModel.Factory(
            currentUserId = currentUserId,
            repository = repository,
            networkMonitor = networkMonitor,
            expiryReminderRepository = expiryReminderRepository
        )
    )
    val homeUiState by contractsViewModel.uiState.collectAsStateWithLifecycle()

    val securityCenterViewModel: SecurityCenterViewModel = viewModel(
        key = "security_$currentUserId",
        factory = SecurityCenterViewModel.Factory(
            currentUserId = currentUserId,
            secureIdSdk = secureIdSdk,
            repository = repository,
            appContext = context.applicationContext
        )
    )
    val securityUiState by securityCenterViewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(securityUiState.currentSessionRevokedRemotely) {
        if (securityUiState.currentSessionRevokedRemotely) {
            Toast.makeText(
                context,
                "تم إنهاء هذه الجلسة عن بُعد من مركز الأمان.",
                Toast.LENGTH_LONG
            ).show()
            GoogleAuthHelper.signOut(credentialManager = credentialManager, scope = scope)
        }
    }

    var biometricCapability by remember {
        mutableStateOf(BiometricAuthHelper.checkCapability(context))
    }
    val biometricGateActive = settings.biometricVaultEnabled &&
        biometricCapability.status == BiometricCapabilityStatus.READY
    val privateDocsProtected = biometricGateActive && settings.biometricProtectPrivateDocs
    val sharedSpacesProtected = biometricGateActive && settings.biometricProtectSharedSpaces

    var isVaultUnlocked by remember(currentUserId) {
        mutableStateOf(!biometricGateActive)
    }
    var privateDocsSessionUnlocked by remember(currentUserId) {
        mutableStateOf(false)
    }
    var unlockedSpaceIds by remember(currentUserId) {
        mutableStateOf(setOf<String>())
    }
    var lastPrivateDocsVerifiedAtMs by remember(currentUserId) {
        mutableLongStateOf(0L)
    }
    var isBiometricPromptActive by remember { mutableStateOf(false) }
    var biometricError by remember { mutableStateOf<String?>(null) }
    var biometricPromptKey by remember { mutableIntStateOf(0) }
    var backgroundedAtMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(biometricGateActive) {
        if (!biometricGateActive) {
            isVaultUnlocked = true
        }
    }

    DisposableEffect(lifecycleOwner, settings.biometricVaultEnabled, settings.biometricLockOnBackground) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    if (!isBiometricPromptActive) {
                        backgroundedAtMs = System.currentTimeMillis()
                    }
                }
                Lifecycle.Event.ON_START -> {
                    val updatedCap = BiometricAuthHelper.checkCapability(context)
                    biometricCapability = updatedCap
                    val gateNow = settings.biometricVaultEnabled &&
                        updatedCap.status == BiometricCapabilityStatus.READY
                    if (gateNow &&
                        settings.biometricLockOnBackground &&
                        !isBiometricPromptActive &&
                        backgroundedAtMs > 0L &&
                        System.currentTimeMillis() - backgroundedAtMs >= 10_000L
                    ) {
                        isVaultUnlocked = false
                        privateDocsSessionUnlocked = false
                        unlockedSpaceIds = emptySet()
                        lastPrivateDocsVerifiedAtMs = 0L
                        biometricError = null
                        biometricPromptKey++
                    }
                    backgroundedAtMs = 0L
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val requestVaultUnlock: () -> Unit = {
        val activity = fragmentActivity
        if (activity == null || biometricCapability.status != BiometricCapabilityStatus.READY) {
            isVaultUnlocked = true
        } else {
            biometricError = null
            BiometricAuthHelper.authenticate(
                activity = activity,
                title = "فتح أرشيف اتفقنا",
                subtitle = "تحقق بالبصمة أو الوجه للوصول إلى عقودك ومستنداتك",
                onPromptVisibilityChanged = { visible -> isBiometricPromptActive = visible },
                onSuccess = {
                    biometricError = null
                    lastPrivateDocsVerifiedAtMs = System.currentTimeMillis()
                    privateDocsSessionUnlocked = true
                    isVaultUnlocked = true
                    securityCenterViewModel.markFreshAuthCompleted()
                },
                onCancelled = {
                    biometricError = "تم إلغاء التحقق البيومتري. اضغط على زر الفتح للمحاولة مرة أخرى."
                },
                onError = { err ->
                    biometricError = err
                }
            )
        }
    }

    val lockVaultNow: () -> Unit = {
        val updatedCap = BiometricAuthHelper.checkCapability(context)
        biometricCapability = updatedCap
        if (settings.biometricVaultEnabled && updatedCap.status == BiometricCapabilityStatus.READY) {
            isVaultUnlocked = false
            privateDocsSessionUnlocked = false
            unlockedSpaceIds = emptySet()
            lastPrivateDocsVerifiedAtMs = 0L
            biometricError = null
            biometricPromptKey++
        }
    }

    val openProtectedSharedSpace: (String) -> Unit = { spaceId ->
        val updatedCap = BiometricAuthHelper.checkCapability(context)
        biometricCapability = updatedCap
        val spaceProtectedNow = settings.biometricVaultEnabled &&
            settings.biometricProtectSharedSpaces &&
            updatedCap.status == BiometricCapabilityStatus.READY
        val activity = fragmentActivity
        if (!spaceProtectedNow || spaceId in unlockedSpaceIds || activity == null) {
            navController.navigate(SharedSpaceRoute(spaceId))
        } else {
            BiometricAuthHelper.authenticate(
                activity = activity,
                title = "فتح المساحة المشتركة المحمية",
                subtitle = "تحقق بالبصمة أو الوجه لفتح مجلد العقود والمستندات",
                onPromptVisibilityChanged = { visible -> isBiometricPromptActive = visible },
                onSuccess = {
                    unlockedSpaceIds = unlockedSpaceIds + spaceId
                    navController.navigate(SharedSpaceRoute(spaceId))
                },
                onCancelled = {
                    Toast.makeText(context, "تم إلغاء التحقق البيومتري.", Toast.LENGTH_SHORT).show()
                },
                onError = { err ->
                    Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
                }
            )
        }
    }

    val verifySensitiveAccess: (String, String, () -> Unit) -> Unit = { title, subtitle, onGranted ->
        val updatedCap = BiometricAuthHelper.checkCapability(context)
        biometricCapability = updatedCap
        val shouldCheck = settings.biometricVaultEnabled &&
            settings.biometricProtectPrivateDocs &&
            updatedCap.status == BiometricCapabilityStatus.READY
        val withinGraceWindow = BiometricAuthHelper.isWithinSessionGraceWindow(
            sessionUnlocked = privateDocsSessionUnlocked,
            lastVerifiedAtMs = lastPrivateDocsVerifiedAtMs
        )
        val activity = fragmentActivity
        if (!shouldCheck || withinGraceWindow || activity == null) {
            onGranted()
        } else {
            BiometricAuthHelper.authenticate(
                activity = activity,
                title = title,
                subtitle = subtitle,
                onPromptVisibilityChanged = { visible -> isBiometricPromptActive = visible },
                onSuccess = {
                    lastPrivateDocsVerifiedAtMs = System.currentTimeMillis()
                    privateDocsSessionUnlocked = true
                    securityCenterViewModel.markFreshAuthCompleted()
                    onGranted()
                },
                onCancelled = {
                    Toast.makeText(context, "تم إلغاء التحقق البيومتري.", Toast.LENGTH_SHORT).show()
                },
                onError = { err ->
                    Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
                }
            )
        }
    }

    val openProtectedContractDetail: (String) -> Unit = { contractId ->
        verifySensitiveAccess(
            "فتح العقد والاتفاقية المحمية",
            "تحقق بالبصمة أو الوجه للوصول إلى بنود العقد والمستندات"
        ) {
            navController.navigate(ContractDetailRoute(contractId))
        }
    }

    var remindersEnabled by remember {
        mutableStateOf(ReminderHelper.hasNotificationPermission(context))
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        remindersEnabled = granted
        if (granted) {
            contractsViewModel.showMessage(context.getString(R.string.toast_reminders_enabled))
            contractsViewModel.checkDueReminders(
                context = context,
                leadDays = settings.paymentReminderLeadDays,
                autoRemindersEnabled = settings.autoPaymentRemindersEnabled
            )
            contractsViewModel.checkBilateralPaymentReminders(context)
            contractsViewModel.checkIncomingInviteNotifications(context)
            contractsViewModel.checkContractExpiryReminders(context)
        } else {
            contractsViewModel.showMessage(context.getString(R.string.toast_reminders_denied))
        }
    }

    val requestRemindersAction: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ReminderHelper.hasNotificationPermission(context)) {
                remindersEnabled = true
                contractsViewModel.showMessage(context.getString(R.string.toast_reminders_enabled))
                contractsViewModel.checkDueReminders(
                    context = context,
                    leadDays = settings.paymentReminderLeadDays,
                    autoRemindersEnabled = settings.autoPaymentRemindersEnabled
                )
                contractsViewModel.checkBilateralPaymentReminders(context)
                contractsViewModel.checkIncomingInviteNotifications(context)
                contractsViewModel.checkContractExpiryReminders(context)
            } else {
                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else {
            remindersEnabled = ReminderHelper.hasNotificationPermission(context)
            if (remindersEnabled) {
                contractsViewModel.showMessage(context.getString(R.string.toast_reminders_enabled))
                contractsViewModel.checkDueReminders(
                    context = context,
                    leadDays = settings.paymentReminderLeadDays,
                    autoRemindersEnabled = settings.autoPaymentRemindersEnabled
                )
                contractsViewModel.checkBilateralPaymentReminders(context)
                contractsViewModel.checkIncomingInviteNotifications(context)
                contractsViewModel.checkContractExpiryReminders(context)
            } else {
                contractsViewModel.showMessage(context.getString(R.string.toast_reminders_denied))
            }
        }
    }

    LaunchedEffect(
        homeUiState.allContracts,
        homeUiState.pendingPaymentMemos,
        homeUiState.spaces,
        settings.paymentReminderLeadDays,
        settings.autoPaymentRemindersEnabled
    ) {
        contractsViewModel.checkDueReminders(
            context = context,
            leadDays = settings.paymentReminderLeadDays,
            autoRemindersEnabled = settings.autoPaymentRemindersEnabled
        )
    }

    LaunchedEffect(homeUiState.upcomingExpiryReminders) {
        if (ReminderHelper.hasNotificationPermission(context)) {
            contractsViewModel.checkContractExpiryReminders(context)
        }
    }

    LaunchedEffect(homeUiState.bilateralPaymentReminders) {
        if (ReminderHelper.hasNotificationPermission(context)) {
            contractsViewModel.checkBilateralPaymentReminders(context)
        }
    }

    LaunchedEffect(homeUiState.incomingInvites) {
        if (ReminderHelper.hasNotificationPermission(context)) {
            contractsViewModel.checkIncomingInviteNotifications(context)
        }
    }

    var confirmingDeepLink by remember { mutableStateOf<SanitizedDeepLink?>(null) }
    var pendingStrongAuthRequest by remember { mutableStateOf<PendingStrongAuthRequest?>(null) }
    var strongAuthBusy by remember { mutableStateOf(false) }
    var strongAuthError by remember { mutableStateOf<String?>(null) }

    val requestStrongAuth: (
        String,
        String,
        Boolean,
        StrongAuthGrantBinding?,
        (ServerStrongAuthGrant) -> Unit
    ) -> Unit = { title, subtitle, allowRecoveryCode, binding, onGranted ->
        val existingGrant = if (binding != null) {
            secureIdSdk.sessionSecurityManager.consumeMatchingServerStrongAuthGrant(
                expectedAction = binding.action,
                expectedTargetId = binding.targetId,
                expectedContractVersion = binding.contractVersion,
                expectedSnapshotHash = binding.snapshotHash,
                expectedChallengeHash = binding.challengeHash,
                allowRecoveryCode = allowRecoveryCode
            )
        } else {
            null
        }
        if (existingGrant != null && securityUiState.isRpConfigured) {
            onGranted(existingGrant)
        } else {
            strongAuthError = null
            pendingStrongAuthRequest = PendingStrongAuthRequest(
                title = title,
                subtitle = subtitle,
                allowRecoveryCode = allowRecoveryCode,
                binding = binding,
                onGranted = onGranted
            )
        }
    }

    LaunchedEffect(pendingDeepLink, isVaultUnlocked, biometricGateActive) {
        val link = pendingDeepLink
        if (link != null && (!biometricGateActive || isVaultUnlocked)) {
            onConsumePendingDeepLink()
            if (link is SanitizedDeepLink.JoinInvite) {
                onConsumePendingInvite()
            }
            if (link is SanitizedDeepLink.VerifyAuthenticity && link.isVerifiedAppLink) {
                securityCenterViewModel.openAuthenticityChecker(link.refCode, link.presentedHash)
            } else {
                confirmingDeepLink = link
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        NavHost(
            navController = navController,
            startDestination = ContractsHomeRoute,
            enterTransition = {
                if (!settings.animationsEnabled) {
                    EnterTransition.None
                } else {
                    slideIntoContainer(
                        towards = AnimatedContentTransitionScope.SlideDirection.Start,
                        animationSpec = tween(320, easing = FastOutSlowInEasing)
                    ) + fadeIn(tween(260))
                }
            },
            exitTransition = {
                if (!settings.animationsEnabled) {
                    ExitTransition.None
                } else {
                    slideOutOfContainer(
                        towards = AnimatedContentTransitionScope.SlideDirection.Start,
                        animationSpec = tween(280, easing = FastOutSlowInEasing),
                        targetOffset = { it / 4 }
                    ) + fadeOut(tween(220))
                }
            },
            popEnterTransition = {
                if (!settings.animationsEnabled) {
                    EnterTransition.None
                } else {
                    slideIntoContainer(
                        towards = AnimatedContentTransitionScope.SlideDirection.End,
                        animationSpec = tween(300, easing = FastOutSlowInEasing),
                        initialOffset = { it / 4 }
                    ) + fadeIn(tween(240))
                }
            },
            popExitTransition = {
                if (!settings.animationsEnabled) {
                    ExitTransition.None
                } else {
                    slideOutOfContainer(
                        towards = AnimatedContentTransitionScope.SlideDirection.End,
                        animationSpec = tween(280, easing = FastOutSlowInEasing)
                    ) + fadeOut(tween(220))
                }
            }
        ) {
            composable<ContractsHomeRoute> {
                ContractsHomeScreen(
                    onThemes = onThemes,
                    currentUserId = currentUserId,
                    uiState = homeUiState,
                    viewModel = contractsViewModel,
                    remindersEnabled = remindersEnabled,
                    defaultRequireFreshApproval = settings.defaultRequireFreshApproval,
                    showBiometricLockAction = biometricGateActive,
                    isSharedSpacesProtected = sharedSpacesProtected,
                    onLockVault = lockVaultNow,
                    onRequestReminders = requestRemindersAction,
                    onOpenContractDetail = openProtectedContractDetail,
                    onOpenSharedSpace = openProtectedSharedSpace,
                    onOpenSecurityCenter = { navController.navigate(SecurityCenterRoute) },
                    onOpenQrScanner = securityCenterViewModel::openQrScanner,
                    onOpenAuthenticityChecker = { securityCenterViewModel.openAuthenticityChecker() },
                    onOpenIdentityVerification = {
                        verifySensitiveAccess(
                            "توثيق الهوية والبيانات الحساسة",
                            "تحقق بالبصمة أو الوجه لفتح خزنة الهوية"
                        ) {
                            navController.navigate(IdentityVerificationRoute)
                        }
                    },
                    onOpenSettings = {
                        navController.navigate(SettingsRoute)
                    },
                    onSignOut = {
                        GoogleAuthHelper.signOut(credentialManager = credentialManager, scope = scope)
                    }
                )
            }

            composable<ContractDetailRoute> { backStackEntry ->
                val route = backStackEntry.toRoute<ContractDetailRoute>()
                val detailViewModel: ContractDetailViewModel = viewModel(
                    key = "detail_${currentUserId}_${route.contractId}",
                    factory = ContractDetailViewModel.Factory(
                        contractId = route.contractId,
                        currentUserId = currentUserId,
                        repository = repository,
                        offlineCache = offlineCacheRepository,
                        aiAnalyzer = contractAiAnalyzer,
                        networkMonitor = networkMonitor,
                        encryptedPdfSyncManager = encryptedPdfSyncManager,
                        expiryReminderRepository = expiryReminderRepository
                    )
                )
                val detailUiState by detailViewModel.uiState.collectAsStateWithLifecycle()

                ContractDetailScreen(
                    currentUserId = currentUserId,
                    uiState = detailUiState,
                    viewModel = detailViewModel,
                    isPrivateDocsProtected = privateDocsProtected,
                    isPrivateDocsUnlocked = !privateDocsProtected || privateDocsSessionUnlocked,
                    isSharedSpacesProtected = sharedSpacesProtected,
                    onVerifySensitiveAccess = verifySensitiveAccess,
                    onRequestStrongAuth = requestStrongAuth,
                    onCreateAgreementQr = { purpose, contract ->
                        if (purpose == QrChallengePurpose.AGREEMENT_AUTHENTICITY) {
                            securityCenterViewModel.createContractAuthenticityProofAndQr(contract)
                        } else {
                            securityCenterViewModel.createQrChallenge(
                                purpose = purpose,
                                targetContractId = contract.id,
                                targetInviteCode = if (
                                    purpose == QrChallengePurpose.AGREEMENT_INVITATION ||
                                    purpose == QrChallengePurpose.AGREEMENT_PARTICIPATION
                                ) {
                                    contract.inviteCode
                                } else {
                                    null
                                },
                                agreementSnapshotHash = contract.snapshotHash,
                                agreementVersion = contract.effectiveVersion,
                                authenticityRefCode = contract.authenticityRefCode
                            )
                        }
                    },
                    onVerifyAuthenticity = { ref ->
                        securityCenterViewModel.openAuthenticityChecker(ref)
                    },
                    onOpenIdentityVerification = {
                        verifySensitiveAccess(
                            "توثيق الهوية والبيانات الحساسة",
                            "تحقق بالبصمة أو الوجه لفتح خزنة الهوية"
                        ) {
                            navController.navigate(IdentityVerificationRoute)
                        }
                    },
                    onOpenSharedSpace = openProtectedSharedSpace,
                    onOpenContract = openProtectedContractDetail,
                    onBack = { navController.popBackStack() }
                )
            }

            composable<SharedSpaceRoute> { backStackEntry ->
                val route = backStackEntry.toRoute<SharedSpaceRoute>()
                val spaceViewModel: SharedSpaceViewModel = viewModel(
                    key = "space_${currentUserId}_${route.spaceId}",
                    factory = SharedSpaceViewModel.Factory(
                        spaceId = route.spaceId,
                        currentUserId = currentUserId,
                        repository = repository,
                        offlineCache = offlineCacheRepository,
                        aiAnalyzer = contractAiAnalyzer,
                        networkMonitor = networkMonitor,
                        encryptedPdfSyncManager = encryptedPdfSyncManager,
                        expiryReminderRepository = expiryReminderRepository
                    )
                )
                val spaceUiState by spaceViewModel.uiState.collectAsStateWithLifecycle()

                SharedSpaceScreen(
                    spaceId = route.spaceId,
                    currentUserId = currentUserId,
                    homeUiState = homeUiState,
                    spaceUiState = spaceUiState,
                    contractsViewModel = contractsViewModel,
                    spaceViewModel = spaceViewModel,
                    defaultRequireFreshApproval = settings.defaultRequireFreshApproval,
                    isPrivateDocsProtected = privateDocsProtected,
                    isPrivateDocsUnlocked = !privateDocsProtected || privateDocsSessionUnlocked,
                    onVerifySensitiveAccess = verifySensitiveAccess,
                    onOpenContractDetail = openProtectedContractDetail,
                    onBack = { navController.popBackStack() }
                )
            }

            composable<IdentityVerificationRoute> {
                IdentityVerificationScreen(
                    currentUserId = currentUserId,
                    userProfile = homeUiState.userProfile,
                    repository = repository,
                    identityVerificationManager = secureIdSdk.identityVerificationManager,
                    onOpenSecurityCenter = { navController.navigate(SecurityCenterRoute) },
                    onBack = { navController.popBackStack() }
                )
            }

            composable<SecurityCenterRoute> {
                SecurityCenterScreen(
                    state = securityUiState,
                    viewModel = securityCenterViewModel,
                    onBack = { navController.popBackStack() },
                    onOpenIdentityCheck = {
                        verifySensitiveAccess(
                            "توثيق الهوية والبيانات الحساسة",
                            "تحقق بالبصمة أو الوجه لفتح خزنة الهوية"
                        ) {
                            navController.navigate(IdentityVerificationRoute)
                        }
                    },
                    onRequestStrongAuth = requestStrongAuth
                )
            }

            composable<SettingsRoute>(
                enterTransition = {
                    if (!settings.animationsEnabled) {
                        EnterTransition.None
                    } else {
                        slideIntoContainer(
                            towards = AnimatedContentTransitionScope.SlideDirection.Up,
                            animationSpec = tween(360, easing = FastOutSlowInEasing)
                        ) + scaleIn(
                            initialScale = 0.94f,
                            animationSpec = tween(360, easing = FastOutSlowInEasing)
                        ) + fadeIn(tween(280))
                    }
                },
                exitTransition = {
                    if (!settings.animationsEnabled) {
                        ExitTransition.None
                    } else {
                        fadeOut(tween(220)) + scaleOut(targetScale = 0.97f, animationSpec = tween(220))
                    }
                },
                popEnterTransition = {
                    if (!settings.animationsEnabled) {
                        EnterTransition.None
                    } else {
                        fadeIn(tween(260)) + scaleIn(initialScale = 0.97f, animationSpec = tween(260))
                    }
                },
                popExitTransition = {
                    if (!settings.animationsEnabled) {
                        ExitTransition.None
                    } else {
                        slideOutOfContainer(
                            towards = AnimatedContentTransitionScope.SlideDirection.Down,
                            animationSpec = tween(320, easing = FastOutSlowInEasing)
                        ) + scaleOut(
                            targetScale = 0.95f,
                            animationSpec = tween(320, easing = FastOutSlowInEasing)
                        ) + fadeOut(tween(240))
                    }
                }
            ) {
                SettingsScreen(
                    settings = settings,
                    userProfile = homeUiState.userProfile,
                    remindersEnabled = remindersEnabled,
                    biometricCapability = biometricCapability,
                    encryptedPdfSyncStatus = encryptedPdfSyncStatus,
                    onSelectTheme = settingsRepository::setThemePalette,
                    onToggleAnimatedBackground = settingsRepository::setAnimatedBackgroundEnabled,
                    onToggleAnimations = settingsRepository::setAnimationsEnabled,
                    onToggleDefaultFreshApproval = settingsRepository::setDefaultRequireFreshApproval,
                    onToggleAutoPaymentReminders = settingsRepository::setAutoPaymentRemindersEnabled,
                    onSelectPaymentReminderLeadDays = settingsRepository::setPaymentReminderLeadDays,
                    onToggleBiometricVault = { enabled ->
                        if (enabled) {
                            settingsRepository.setBiometricVaultEnabled(true)
                            isVaultUnlocked = true
                        } else {
                            val activity = fragmentActivity
                            if (activity != null && biometricCapability.status == BiometricCapabilityStatus.READY) {
                                BiometricAuthHelper.authenticate(
                                    activity = activity,
                                    title = "إيقاف القفل البيومتري",
                                    subtitle = "تأكيد الهوية بالبصمة أو الوجه قبل تعطيل حماية الأرشيف",
                                    onPromptVisibilityChanged = { visible -> isBiometricPromptActive = visible },
                                    onSuccess = {
                                        securityCenterViewModel.markFreshAuthCompleted()
                                        settingsRepository.setBiometricVaultEnabled(false)
                                        isVaultUnlocked = true
                                    },
                                    onCancelled = {
                                        Toast.makeText(context, "تم إلغاء التحقق البيومتري.", Toast.LENGTH_SHORT).show()
                                    },
                                    onError = { err ->
                                        Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
                                    }
                                )
                            } else {
                                settingsRepository.setBiometricVaultEnabled(false)
                                isVaultUnlocked = true
                            }
                        }
                    },
                    onToggleBiometricLockOnBackground = settingsRepository::setBiometricLockOnBackground,
                    onToggleBiometricProtectPrivateDocs = settingsRepository::setBiometricProtectPrivateDocs,
                    onToggleBiometricProtectSharedSpaces = settingsRepository::setBiometricProtectSharedSpaces,
                    onToggleAutoSyncEncryptedPdf = { enabled ->
                        settingsRepository.setAutoSyncEncryptedPdfToStorage(enabled)
                        if (enabled) {
                            scope.launch {
                                encryptedPdfSyncManager.syncPendingNow()
                            }
                        }
                    },
                    onSyncEncryptedPdfsNow = {
                        scope.launch {
                            encryptedPdfSyncManager.syncPendingNow()
                        }
                    },
                    onOpenBiometricDeviceEnroll = {
                        BiometricAuthHelper.openBiometricEnrollSettings(context)
                    },
                    onLockVaultNow = lockVaultNow,
                    onRequestReminders = requestRemindersAction,
                    onOpenIdentityVerification = {
                        verifySensitiveAccess(
                            "توثيق الهوية والبيانات الحساسة",
                            "تحقق بالبصمة أو الوجه لفتح خزنة الهوية"
                        ) {
                            navController.navigate(IdentityVerificationRoute)
                        }
                    },
                    onOpenSecurityCenter = { navController.navigate(SecurityCenterRoute) },
                    onSignOut = {
                        GoogleAuthHelper.signOut(credentialManager = credentialManager, scope = scope)
                    },
                    onBack = { navController.popBackStack() }
                )
            }
        }

        securityUiState.activeQrChallenge?.let { ch ->
            securityUiState.activeQrUri?.let { uri ->
                DynamicQrChallengeDialog(
                    challenge = ch,
                    qrUri = uri,
                    qrBitmap = securityUiState.activeQrBitmap,
                    onRegenerate = {
                        if (ch.purposeEnum == QrChallengePurpose.AGREEMENT_AUTHENTICITY) {
                            val targetContract = homeUiState.allContracts.firstOrNull { it.id == ch.targetContractId }
                            if (targetContract != null) {
                                securityCenterViewModel.createContractAuthenticityProofAndQr(targetContract)
                            } else {
                                securityCenterViewModel.createQrChallenge(
                                    purpose = QrChallengePurpose.AGREEMENT_AUTHENTICITY,
                                    targetContractId = ch.targetContractId,
                                    agreementSnapshotHash = ch.agreementSnapshotHash,
                                    agreementVersion = ch.agreementVersion,
                                    authenticityRefCode = ch.authenticityRefCode
                                )
                            }
                        } else {
                            securityCenterViewModel.createQrChallenge(
                                purpose = ch.purposeEnum ?: QrChallengePurpose.AGREEMENT_INVITATION,
                                targetContractId = ch.targetContractId,
                                targetSessionId = ch.targetSessionId,
                                targetInviteCode = ch.targetInviteCode,
                                agreementSnapshotHash = ch.agreementSnapshotHash,
                                agreementVersion = ch.agreementVersion,
                                authenticityRefCode = ch.authenticityRefCode
                            )
                        }
                    },
                    onRevoke = securityCenterViewModel::revokeActiveQrChallenge,
                    onDismiss = securityCenterViewModel::dismissActiveQrChallenge
                )
            }
        }

        if (securityUiState.qrScannerOpen) {
            SecureQrScannerDialog(
                onQrDetected = securityCenterViewModel::inspectQrRaw,
                onDismiss = securityCenterViewModel::dismissQrScanner
            )
        }

        (securityUiState.inspectedQrResult as? QrConsumeValidationResult.Valid)?.let { valid ->
            val purpose = valid.payload.purpose
            val allowRecoveryForQr = false
            val cachedGrantMatchesQr = secureIdSdk.sessionSecurityManager.peekValidServerStrongAuthGrant()?.let { g ->
                (allowRecoveryForQr || g.authMethod != "RECOVERY_CODE") &&
                    g.boundAction == "QR_CONSUME" &&
                    g.boundTargetId == valid.payload.challengeHash
            } == true
            QrActionConfirmationDialog(
                validationResult = valid,
                hasFreshAuth = cachedGrantMatchesQr,
                isBusy = securityUiState.isBusy,
                onRequestFreshAuthAndConsume = {
                    if (!purpose.requiresFreshAuthToConsume) {
                        securityCenterViewModel.consumeInspectedQrChallenge(
                            onJoinContract = openProtectedContractDetail,
                            onOpenContract = openProtectedContractDetail
                        )
                    } else {
                        requestStrongAuth(
                            "تأكيد مصادقة قوية لتحدي QR",
                            purpose.labelAr,
                            allowRecoveryForQr,
                            StrongAuthGrantBinding(
                                action = "QR_CONSUME",
                                targetId = valid.payload.challengeHash,
                                challengeHash = valid.payload.challengeHash,
                                sessionId = secureIdSdk.sessionSecurityManager.currentSessionId
                            )
                        ) { grant ->
                            securityCenterViewModel.consumeInspectedQrChallenge(
                                strongAuthGrantId = grant.grantId,
                                onJoinContract = openProtectedContractDetail,
                                onOpenContract = openProtectedContractDetail
                            )
                        }
                    }
                },
                onDismiss = securityCenterViewModel::clearInspectedQr
            )
        }

        pendingStrongAuthRequest?.let { req ->
            val hasFido2 = securityUiState.passkeys.any {
                it.active && it.mode == PasskeyMode.FIDO2_RP_CONFIGURED.wireValue
            }
            val hasTotp = securityUiState.totpEnabled && securityUiState.totpServerBacked
            val hasRecovery = securityUiState.recoveryState.remainingCount > 0 && securityUiState.isRpConfigured
            StrongAuthVerificationDialog(
                title = req.title,
                subtitle = req.subtitle,
                isRpConfigured = securityUiState.isRpConfigured,
                hasFido2Passkey = hasFido2,
                hasServerTotp = hasTotp,
                hasServerRecovery = hasRecovery,
                allowRecoveryCode = req.allowRecoveryCode,
                isBusy = strongAuthBusy,
                errorMessage = strongAuthError,
                onVerifyPasskey = {
                    val activity = fragmentActivity ?: context
                    strongAuthBusy = true
                    strongAuthError = null
                    scope.launch {
                        val res = securityCenterViewModel.verifyStrongAuthWithPasskey(activity, req.binding)
                        strongAuthBusy = false
                        res.onSuccess { grant ->
                            pendingStrongAuthRequest = null
                            req.onGranted(grant)
                        }.onFailure { err ->
                            strongAuthError = err.localizedMessage ?: "فشل التحقق بمفتاح المرور."
                        }
                    }
                },
                onVerifyTotp = { code ->
                    strongAuthBusy = true
                    strongAuthError = null
                    scope.launch {
                        val res = securityCenterViewModel.verifyStrongAuthWithTotp(code, req.binding)
                        strongAuthBusy = false
                        res.onSuccess { grant ->
                            pendingStrongAuthRequest = null
                            req.onGranted(grant)
                        }.onFailure { err ->
                            strongAuthError = err.localizedMessage ?: "رمز TOTP غير صحيح أو مستخدم مسبقًا."
                        }
                    }
                },
                onVerifyRecoveryCode = { code ->
                    strongAuthBusy = true
                    strongAuthError = null
                    scope.launch {
                        val res = securityCenterViewModel.verifyStrongAuthWithRecovery(code, req.binding)
                        strongAuthBusy = false
                        res.onSuccess { grant ->
                            pendingStrongAuthRequest = null
                            req.onGranted(grant)
                        }.onFailure { err ->
                            strongAuthError = err.localizedMessage ?: "رمز الاسترداد غير صالح أو مستخدم مسبقًا."
                        }
                    }
                },
                onOpenSecurityCenter = {
                    pendingStrongAuthRequest = null
                    navController.navigate(SecurityCenterRoute)
                },
                onDismiss = {
                    if (!strongAuthBusy) {
                        pendingStrongAuthRequest = null
                        strongAuthError = null
                    }
                }
            )
        }

        if (securityUiState.authenticityDialogOpen) {
            AgreementAuthenticityCheckerDialog(
                isBusy = securityUiState.isBusy,
                result = securityUiState.authenticityResult,
                report = securityUiState.authenticityReport,
                selectedDocumentName = securityUiState.authenticitySelectedDocName,
                selectedDocumentSha256 = securityUiState.authenticitySelectedDocSha256,
                errorMessage = securityUiState.authenticitySearchError,
                onVerifyRef = securityCenterViewModel::lookupAuthenticity,
                onSelectDocument = { uri, ref ->
                    securityCenterViewModel.selectAuthenticityDocument(context, uri, ref)
                },
                onClearDocument = securityCenterViewModel::clearSelectedAuthenticityDocument,
                onDismiss = securityCenterViewModel::dismissAuthenticityChecker
            )
        }

        confirmingDeepLink?.let { link ->
            val summaryAr = when (link) {
                is SanitizedDeepLink.JoinInvite -> "الانضمام إلى اتفاقية عبر رمز الدعوة: ${link.inviteCode}"
                is SanitizedDeepLink.OpenContract -> "فتح تفاصيل الاتفاقية رقم: ${link.contractId}"
                is SanitizedDeepLink.OpenSpace -> "فتح المساحة المشتركة رقم: ${link.spaceId}"
                is SanitizedDeepLink.VerifyAuthenticity -> "التحقق من مرجع الأصالة: ${link.refCode}"
                is SanitizedDeepLink.InspectQrChallenge -> "فحص وتأكيد تحدي رمز QR الأمني"
            }
            val verifiedHostLabel = BuildConfig.SECURE_ID_RP_HOST.ifBlank { "النطاق الموثق للتطبيق" }
            val schemeNotice = if (!link.isVerifiedAppLink) {
                "\n\nتحذير أمني: هذا الطلب ورد عبر رابط مخصص خارجي (etafaqna://) وليس عبر ($verifiedHostLabel). لا تتابع إلا إذا كنت تثق بمصدر الرابط."
            } else {
                ""
            }
            AlertDialog(
                onDismissRequest = { confirmingDeepLink = null },
                title = {
                    Text(
                        text = if (!link.isVerifiedAppLink) {
                            "تنبيه أمان — رابط خارجي مخصص"
                        } else {
                            "تأكيد فتح الرابط"
                        }
                    )
                },
                text = {
                    Text(text = "$summaryAr$schemeNotice")
                },
                confirmButton = {
                    Button(
                        onClick = {
                            confirmingDeepLink = null
                            when (link) {
                                is SanitizedDeepLink.JoinInvite -> {
                                    contractsViewModel.joinByInviteCodeDirect(link.inviteCode) { contractId ->
                                        openProtectedContractDetail(contractId)
                                    }
                                }
                                is SanitizedDeepLink.OpenContract -> openProtectedContractDetail(link.contractId)
                                is SanitizedDeepLink.OpenSpace -> openProtectedSharedSpace(link.spaceId)
                                is SanitizedDeepLink.VerifyAuthenticity -> {
                                    securityCenterViewModel.openAuthenticityChecker(link.refCode, link.presentedHash)
                                }
                                is SanitizedDeepLink.InspectQrChallenge -> {
                                    securityCenterViewModel.inspectQrRaw(link.rawUri)
                                }
                            }
                        }
                    ) {
                        Text("متابعة")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { confirmingDeepLink = null }) {
                        Text("إلغاء")
                    }
                }
            )
        }

        val showVaultLockOverlay = biometricGateActive && !isVaultUnlocked
        BackHandler(enabled = showVaultLockOverlay) {
            // Keep archive protected while locked.
        }

        AnimatedVisibility(
            visible = showVaultLockOverlay,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(220))
        ) {
            val firebaseUser = Firebase.auth.currentUser
            BiometricVaultLockScreen(
                userName = homeUiState.userProfile?.displayName?.takeIf { it.isNotBlank() }
                    ?: firebaseUser?.displayName.orEmpty(),
                userEmail = homeUiState.userProfile?.email?.takeIf { it.isNotBlank() }
                    ?: firebaseUser?.email.orEmpty(),
                statusError = biometricError,
                autoPromptKey = biometricPromptKey,
                onRequestBiometricUnlock = requestVaultUnlock,
                onSignOut = {
                    GoogleAuthHelper.signOut(credentialManager = credentialManager, scope = scope)
                }
            )
        }
    }
}
