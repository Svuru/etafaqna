package com.example

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.data.ContractRepository
import com.example.notifications.ReminderHelper
import com.example.ui.ContractDetailViewModel
import com.example.ui.ContractsViewModel
import com.example.ui.auth.GoogleAuthHelper
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ContractDetailScreen
import com.example.ui.screens.ContractsHomeScreen
import com.example.ui.screens.IdentityVerificationScreen
import com.example.ui.screens.SharedSpaceScreen
import com.example.ui.theme.EtafaqnaTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.serialization.Serializable

@Serializable
object ContractsHomeRoute

@Serializable
data class ContractDetailRoute(val contractId: String)

@Serializable
data class SharedSpaceRoute(val spaceId: String)

@Serializable
object IdentityVerificationRoute

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repository = (application as EtafaqnaApp).contractRepository

        setContent {
            EtafaqnaTheme {
                AppContent(repository = repository)
            }
        }
    }
}

@Composable
private fun AppContent(repository: ContractRepository) {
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
            onAuthSuccess = { currentUser = Firebase.auth.currentUser }
        )
    } else {
        val uid = user.uid
        key(uid) {
            AuthenticatedNavHost(
                currentUserId = uid,
                repository = repository
            )
        }
    }
}

@Composable
private fun AuthenticatedNavHost(
    currentUserId: String,
    repository: ContractRepository
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val navController = rememberNavController()

    val contractsViewModel: ContractsViewModel = viewModel(
        key = "contracts_$currentUserId",
        factory = ContractsViewModel.Factory(currentUserId, repository)
    )
    val homeUiState by contractsViewModel.uiState.collectAsStateWithLifecycle()

    var remindersEnabled by remember {
        mutableStateOf(ReminderHelper.hasNotificationPermission(context))
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        remindersEnabled = granted
        if (granted) {
            contractsViewModel.showMessage(context.getString(R.string.toast_reminders_enabled))
            contractsViewModel.checkDueReminders(context)
        } else {
            contractsViewModel.showMessage(context.getString(R.string.toast_reminders_denied))
        }
    }

    LaunchedEffect(homeUiState.allContracts) {
        if (ReminderHelper.hasNotificationPermission(context)) {
            contractsViewModel.checkDueReminders(context)
        }
    }

    NavHost(
        navController = navController,
        startDestination = ContractsHomeRoute
    ) {
        composable<ContractsHomeRoute> {
            ContractsHomeScreen(
                currentUserId = currentUserId,
                uiState = homeUiState,
                viewModel = contractsViewModel,
                remindersEnabled = remindersEnabled,
                onRequestReminders = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        if (ReminderHelper.hasNotificationPermission(context)) {
                            remindersEnabled = true
                            contractsViewModel.showMessage(context.getString(R.string.toast_reminders_enabled))
                            contractsViewModel.checkDueReminders(context)
                        } else {
                            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    } else {
                        remindersEnabled = ReminderHelper.hasNotificationPermission(context)
                        if (remindersEnabled) {
                            contractsViewModel.showMessage(context.getString(R.string.toast_reminders_enabled))
                            contractsViewModel.checkDueReminders(context)
                        } else {
                            contractsViewModel.showMessage(context.getString(R.string.toast_reminders_denied))
                        }
                    }
                },
                onOpenContractDetail = { contractId ->
                    navController.navigate(ContractDetailRoute(contractId))
                },
                onOpenSharedSpace = { spaceId ->
                    navController.navigate(SharedSpaceRoute(spaceId))
                },
                onOpenIdentityVerification = {
                    navController.navigate(IdentityVerificationRoute)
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
                    repository = repository
                )
            )
            val detailUiState by detailViewModel.uiState.collectAsStateWithLifecycle()

            ContractDetailScreen(
                currentUserId = currentUserId,
                uiState = detailUiState,
                viewModel = detailViewModel,
                onOpenIdentityVerification = {
                    navController.navigate(IdentityVerificationRoute)
                },
                onOpenSharedSpace = { spaceId ->
                    navController.navigate(SharedSpaceRoute(spaceId))
                },
                onBack = { navController.popBackStack() }
            )
        }

        composable<SharedSpaceRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<SharedSpaceRoute>()
            SharedSpaceScreen(
                spaceId = route.spaceId,
                currentUserId = currentUserId,
                uiState = homeUiState,
                viewModel = contractsViewModel,
                onOpenContractDetail = { contractId ->
                    navController.navigate(ContractDetailRoute(contractId))
                },
                onBack = { navController.popBackStack() }
            )
        }

        composable<IdentityVerificationRoute> {
            IdentityVerificationScreen(
                currentUserId = currentUserId,
                userProfile = homeUiState.userProfile,
                repository = repository,
                onBack = { navController.popBackStack() }
            )
        }
    }
}
