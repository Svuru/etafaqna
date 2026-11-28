package com.example

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.notifications.ReminderHelper
import com.example.ui.AgreementsViewModel
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.VerificationDemoScreen
import com.example.ui.theme.EtafaqnaTheme
import kotlinx.serialization.Serializable

@Serializable
object HomeRoute

@Serializable
object VerificationDemoRoute

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repository = (application as EtafaqnaApp).repository

        setContent {
            EtafaqnaTheme {
                val context = LocalContext.current
                val navController = rememberNavController()
                val viewModel: AgreementsViewModel = viewModel(
                    factory = AgreementsViewModel.Factory(repository)
                )
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                var remindersEnabled by remember {
                    mutableStateOf(ReminderHelper.hasNotificationPermission(context))
                }

                val notificationLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { granted ->
                    remindersEnabled = granted
                    if (granted) {
                        viewModel.showMessage(getString(R.string.toast_reminders_enabled))
                        viewModel.checkDueReminders(context)
                    } else {
                        viewModel.showMessage(getString(R.string.toast_reminders_denied))
                    }
                }

                LaunchedEffect(Unit) {
                    if (ReminderHelper.hasNotificationPermission(context)) {
                        viewModel.checkDueReminders(context)
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = HomeRoute
                ) {
                    composable<HomeRoute> {
                        HomeScreen(
                            uiState = uiState,
                            viewModel = viewModel,
                            remindersEnabled = remindersEnabled,
                            onRequestReminders = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    if (ReminderHelper.hasNotificationPermission(context)) {
                                        remindersEnabled = true
                                        viewModel.showMessage(getString(R.string.toast_reminders_enabled))
                                        viewModel.checkDueReminders(context)
                                    } else {
                                        notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                } else {
                                    remindersEnabled = ReminderHelper.hasNotificationPermission(context)
                                    if (remindersEnabled) {
                                        viewModel.showMessage(getString(R.string.toast_reminders_enabled))
                                        viewModel.checkDueReminders(context)
                                    } else {
                                        viewModel.showMessage(getString(R.string.toast_reminders_denied))
                                    }
                                }
                            },
                            onOpenVerificationDemo = {
                                navController.navigate(VerificationDemoRoute)
                            }
                        )
                    }

                    composable<VerificationDemoRoute> {
                        VerificationDemoScreen(
                            onBack = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
    }
}
