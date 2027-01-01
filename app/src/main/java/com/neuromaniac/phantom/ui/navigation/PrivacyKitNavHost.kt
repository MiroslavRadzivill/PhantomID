package com.neuromaniac.phantom.ui.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.neuromaniac.phantom.R
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.neuromaniac.phantom.PrivacyKitApplication
import com.neuromaniac.phantom.ui.addapp.AddAppScreen
import com.neuromaniac.phantom.ui.apps.AppsScreen
import com.neuromaniac.phantom.ui.appspoof.AppSpoofScreen
import com.neuromaniac.phantom.ui.cloneprofile.CloneProfileScreen
import com.neuromaniac.phantom.ui.createprofile.CreateProfileScreen
import com.neuromaniac.phantom.ui.customdevice.CustomDeviceScreen
import com.neuromaniac.phantom.ui.devicetemplate.DeviceTemplateScreen
import com.neuromaniac.phantom.ui.identifiers.IdentifierRuleScreen
import com.neuromaniac.phantom.ui.identifiers.IdentifiersScreen
import com.neuromaniac.phantom.ui.launchoptions.LaunchOptionsScreen
import com.neuromaniac.phantom.ui.onboarding.OnboardingScreen
import com.neuromaniac.phantom.ui.profiles.AppProfilesScreen
import com.neuromaniac.phantom.ui.profiles.ProfileDetailsScreen
import com.neuromaniac.phantom.ui.profilestab.ProfilesTabScreen
import com.neuromaniac.phantom.ui.settings.AppearanceScreen
import com.neuromaniac.phantom.ui.settings.CustomHooksScreen
import com.neuromaniac.phantom.ui.settings.DeveloperSettingsScreen
import com.neuromaniac.phantom.ui.settings.SettingsScreen
import com.neuromaniac.phantom.ui.slots.SlotsScreen
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.basic.Scaffold

private data class BottomTab(val route: String, val labelRes: Int, val icon: androidx.compose.ui.graphics.vector.ImageVector)

private val bottomTabs = listOf(
    BottomTab(Routes.APPS, R.string.nav_apps, Icons.Filled.Apps),
    BottomTab(Routes.PROFILES, R.string.nav_profiles, Icons.Filled.Layers),
    BottomTab(Routes.SETTINGS, R.string.nav_settings, Icons.Filled.Settings),
)

@Composable
fun PrivacyKitNavHost(navController: NavHostController = rememberNavController()) {
    val context = LocalContext.current
    val application = context.applicationContext as PrivacyKitApplication
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.hierarchy?.firstOrNull { it.route in TOP_LEVEL_ROUTES }?.route
    val startDestination = Routes.APPS

    Scaffold(
        bottomBar = {
            if (currentRoute in TOP_LEVEL_ROUTES) {
                NavigationBar {
                    bottomTabs.forEach { tab ->
                        NavigationBarItem(
                            selected = currentRoute == tab.route,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = tab.icon,
                            label = stringResource(tab.labelRes),
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = startDestination,
            modifier = Modifier.padding(bottom = innerPadding.calculateBottomPadding()),
        ) {
            composable(Routes.ONBOARDING) {
                OnboardingScreen(
                    onContinue = {
                        scope.launch {
                            application.container.appPreferences.setHasSeenOnboarding(true)
                            navController.navigate(Routes.APPS) { popUpTo(Routes.ONBOARDING) { inclusive = true } }
                        }
                    },
                )
            }
            composable(Routes.APPS) {
                AppsScreen(
                    onAppClick = { packageName -> navController.navigate(Routes.appSpoof(packageName)) },
                )
            }
            composable(
                route = Routes.APP_SPOOF,
                arguments = listOf(navArgument("appId") { type = NavType.StringType }),
            ) { entry ->
                val appId = entry.arguments?.getString("appId").orEmpty()
                AppSpoofScreen(
                    appId = appId,
                    onBack = { navController.popBackStack() },
                    onOpenSlots = { navController.navigate(Routes.slots(appId)) },
                )
            }
            composable(
                route = Routes.SLOTS,
                arguments = listOf(navArgument("appId") { type = NavType.StringType }),
            ) { entry ->
                val appId = entry.arguments?.getString("appId").orEmpty()
                SlotsScreen(
                    appId = appId,
                    onBack = { navController.popBackStack() },
                )
            }
            composable(Routes.PROFILES) {
                ProfilesTabScreen(
                    onAppClick = { appId -> navController.navigate(Routes.appSpoof(appId)) },
                    onCreateProfile = { navController.navigate(Routes.ADD_APP) },
                )
            }
            composable(Routes.SETTINGS) {
                SettingsScreen(
                    onAppearanceClick = { navController.navigate(Routes.APPEARANCE) },
                    onDeveloperSettingsClick = { navController.navigate(Routes.DEVELOPER_SETTINGS) },
                )
            }
            composable(Routes.APPEARANCE) {
                AppearanceScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.DEVELOPER_SETTINGS) {
                DeveloperSettingsScreen(
                    onBack = { navController.popBackStack() },
                    onCustomHooksClick = { navController.navigate(Routes.CUSTOM_HOOKS) },
                )
            }
            composable(Routes.CUSTOM_HOOKS) {
                CustomHooksScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.ADD_APP) {
                AddAppScreen(
                    onBack = { navController.popBackStack() },
                    onAppSelected = { packageName ->
                        navController.popBackStack()
                        navController.navigate(Routes.createProfile(packageName))
                    },
                )
            }
            composable(
                route = Routes.APP_PROFILES,
                arguments = listOf(navArgument("appId") { type = NavType.StringType }),
            ) { entry ->
                val appId = entry.arguments?.getString("appId").orEmpty()
                AppProfilesScreen(
                    appId = appId,
                    onBack = { navController.popBackStack() },
                    onProfileClick = { profileId -> navController.navigate(Routes.profileDetails(profileId)) },
                    onCreateProfile = { id -> navController.navigate(Routes.createProfile(id)) },
                )
            }
            composable(
                route = Routes.PROFILE_DETAILS,
                arguments = listOf(navArgument("profileId") { type = NavType.LongType }),
            ) { entry ->
                val profileId = entry.arguments?.getLong("profileId") ?: return@composable
                ProfileDetailsScreen(
                    profileId = profileId,
                    onBack = { navController.popBackStack() },
                    onDeviceTemplateClick = { id -> navController.navigate(Routes.deviceTemplate(id)) },
                    onIdentifiersClick = { id -> navController.navigate(Routes.identifiers(id)) },
                    onAppsUsingProfileClick = { appId -> navController.navigate(Routes.appProfiles(appId)) },
                    onLaunchOptionsClick = { id -> navController.navigate(Routes.launchOptions(id)) },
                )
            }
            composable(
                route = Routes.LAUNCH_OPTIONS,
                arguments = listOf(navArgument("profileId") { type = NavType.LongType }),
            ) { entry ->
                val profileId = entry.arguments?.getLong("profileId") ?: return@composable
                LaunchOptionsScreen(profileId = profileId, onBack = { navController.popBackStack() })
            }
            composable(
                route = Routes.DEVICE_TEMPLATE,
                arguments = listOf(navArgument("profileId") { type = NavType.LongType }),
            ) { entry ->
                val profileId = entry.arguments?.getLong("profileId") ?: return@composable
                DeviceTemplateScreen(profileId = profileId, onBack = { navController.popBackStack() })
            }
            composable(
                route = Routes.IDENTIFIERS,
                arguments = listOf(navArgument("profileId") { type = NavType.LongType }),
            ) { entry ->
                val profileId = entry.arguments?.getLong("profileId") ?: return@composable
                IdentifiersScreen(
                    profileId = profileId,
                    onBack = { navController.popBackStack() },
                    onIdentifierClick = { id, key -> navController.navigate(Routes.identifierRule(id, key)) },
                )
            }
            composable(
                route = Routes.IDENTIFIER_RULE,
                arguments = listOf(
                    navArgument("profileId") { type = NavType.LongType },
                    navArgument("identifierKey") { type = NavType.StringType },
                ),
            ) { entry ->
                val profileId = entry.arguments?.getLong("profileId") ?: return@composable
                val identifierKey = entry.arguments?.getString("identifierKey") ?: return@composable
                IdentifierRuleScreen(profileId = profileId, identifierKey = identifierKey, onBack = { navController.popBackStack() })
            }
            composable(
                route = Routes.CREATE_PROFILE,
                arguments = listOf(navArgument("appId") { type = NavType.StringType }),
            ) { entry ->
                val appId = entry.arguments?.getString("appId").orEmpty()
                CreateProfileScreen(
                    appId = appId,
                    onBack = { navController.popBackStack() },
                    onProfileCreated = { profileId ->
                        navController.popBackStack()
                        navController.navigate(Routes.profileDetails(profileId))
                    },
                    onCloneExisting = { id -> navController.navigate(Routes.cloneProfile(id)) },
                    onCustomDevice = { id -> navController.navigate(Routes.customDevice(id)) },
                )
            }
            composable(
                route = Routes.CLONE_PROFILE,
                arguments = listOf(navArgument("appId") { type = NavType.StringType }),
            ) { entry ->
                val appId = entry.arguments?.getString("appId").orEmpty()
                CloneProfileScreen(
                    appId = appId,
                    onBack = { navController.popBackStack() },
                    onCloned = { profileId ->
                        navController.popBackStack()
                        navController.popBackStack()
                        navController.navigate(Routes.profileDetails(profileId))
                    },
                )
            }
            composable(
                route = Routes.CUSTOM_DEVICE,
                arguments = listOf(navArgument("appId") { type = NavType.StringType }),
            ) { entry ->
                val appId = entry.arguments?.getString("appId").orEmpty()
                CustomDeviceScreen(
                    appId = appId,
                    onBack = { navController.popBackStack() },
                    onCreated = { profileId ->
                        navController.popBackStack()
                        navController.popBackStack()
                        navController.navigate(Routes.profileDetails(profileId))
                    },
                )
            }
        }
    }
}
