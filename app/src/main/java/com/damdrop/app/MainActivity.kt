package com.damdrop.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.damdrop.app.data.ProductRepository
import com.damdrop.app.ui.add.AddScreen
import com.damdrop.app.ui.add.BarcodeScannerScreen
import com.damdrop.app.ui.alerts.AlertsScreen
import com.damdrop.app.ui.alerts.AlertsViewModel
import com.damdrop.app.ui.buylist.BuyListScreen
import com.damdrop.app.ui.buylist.BuyListViewModel
import com.damdrop.app.ui.crossshop.CrossShopScreen
import com.damdrop.app.ui.crossshop.CrossShopViewModel
import com.damdrop.app.ui.components.DamDropBottomNav
import com.damdrop.app.ui.detail.DetailScreen
import com.damdrop.app.ui.home.HomeScreen
import com.damdrop.app.ui.onboarding.OnboardingScreen
import com.damdrop.app.ui.saleevents.SaleEventsScreen
import com.damdrop.app.ui.saleevents.SaleEventsViewModel
import com.damdrop.app.ui.settings.SettingsScreen
import com.damdrop.app.ui.stats.StatsScreen
import com.damdrop.app.ui.stats.StatsViewModel
import com.damdrop.app.ui.theme.DamDropTheme
import com.damdrop.app.ui.theme.ThemeMode
import com.damdrop.app.ui.theme.isDarkNow
import com.damdrop.app.ui.wishlist.WishlistScreen
import com.damdrop.app.ui.wishlist.WishlistViewModel
import java.util.Locale

/**
 * MainActivity (Phase C rewrite).
 *
 * Keeps the v1 behaviour (locale via attachBaseContext + recreate,
 * notification permission, theme override, widget/notification deep
 * links via EXTRA_PRODUCT_ID / EXTRA_OPEN_ADD) and adds:
 *
 * - Share-to-add (Phase A intent-filters): ACTION_SEND text/plain and
 *   ACTION_VIEW http/https open Add with the shared URL. While the app
 *   is running the URL is delivered through compose state (no recreate);
 *   on a cold start it is handled by the launch LaunchedEffect.
 * - Onboarding as the start destination until Prefs.onboardingDone.
 * - The 7 new Phase C routes: stats, wishlist, alerts, buylist,
 *   saleevents (incl. coupons), onboarding, crossshop/{productId}.
 * - Vibrant theme via [ThemeMode] (the theme pack's enum) mapped from
 *   the stored Prefs.theme string — no new Prefs key needed.
 *
 * The screens' ViewModels take [ProductRepository] (or Application +
 * repository) in their constructors, so they are built with the
 * [vmFactory] helper below.
 */
class MainActivity : ComponentActivity() {

    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    /** Shared URL from ACTION_SEND / ACTION_VIEW while the app is running. */
    private val sharedUrlState = mutableStateOf<String?>(null)

    /** In-app language (Bangla/English) without AppCompat. Applied immediately via recreate(). */
    override fun attachBaseContext(newBase: Context) {
        val lang = Prefs.language(newBase)
        val ctx = if (lang == "en" || lang == "bn") {
            val config = Configuration(newBase.resources.configuration)
            config.setLocale(Locale(lang))
            newBase.createConfigurationContext(config)
        } else newBase
        super.attachBaseContext(ctx)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        val launchLink = parseDeepLink(intent)
        val startDestination = if (!Prefs.onboardingDone(this)) "onboarding" else "home"

        setContent {
            val context = LocalContext.current
            var themeOverride by remember { mutableStateOf(Prefs.theme(this@MainActivity)) }
            var scheduleStart by remember { mutableStateOf(Prefs.themeScheduleStart(context)) }
            var scheduleEnd by remember { mutableStateOf(Prefs.themeScheduleEnd(context)) }

            // Effective theme mode: SCHEDULE is resolved to DARK/LIGHT based on
            // the schedule window; other modes pass through unchanged.
            var effectiveThemeMode by remember {
                val mode = when (themeOverride) {
                    "light" -> ThemeMode.LIGHT
                    "dark" -> ThemeMode.DARK
                    "schedule" -> ThemeMode.SCHEDULE
                    else -> ThemeMode.SYSTEM
                }
                val initial = if (mode == ThemeMode.SCHEDULE) {
                    val now = java.time.LocalDateTime.now(java.time.ZoneId.systemDefault())
                    val nowMinutes = now.hour * 60 + now.minute
                    if (isDarkNow(nowMinutes, scheduleStart, scheduleEnd)) ThemeMode.DARK else ThemeMode.LIGHT
                } else {
                    mode
                }
                mutableStateOf(initial)
            }

            // Re-evaluate every minute while in schedule mode so the theme
            // flips live when the window starts or ends while the app is open.
            LaunchedEffect(themeOverride, scheduleStart, scheduleEnd) {
                if (themeOverride == "schedule") {
                    while (true) {
                        delay(60_000)
                        val now = java.time.LocalDateTime.now(java.time.ZoneId.systemDefault())
                        val nowMinutes = now.hour * 60 + now.minute
                        effectiveThemeMode = if (isDarkNow(nowMinutes, scheduleStart, scheduleEnd)) ThemeMode.DARK else ThemeMode.LIGHT
                    }
                }
            }

            // Status-bar icons follow the effective theme on every screen (F8):
            // dark icons on light (cream), light icons on dark (plum).
            LaunchedEffect(effectiveThemeMode) {
                val isDark = effectiveThemeMode == ThemeMode.DARK
                WindowCompat.getInsetsController(window, window.decorView)?.let { controller ->
                    controller.isAppearanceLightStatusBars = !isDark
                }
            }

            DamDropTheme(themeMode = effectiveThemeMode) {
                val nav = rememberNavController()
                val sharedUrl by sharedUrlState

                // Cold-start deep link (widget / notification / share).
                LaunchedEffect(Unit) {
                    when (launchLink) {
                        is DeepLink.Product -> nav.navigate("product/${launchLink.id}")
                        is DeepLink.Add -> nav.navigate("add")
                        is DeepLink.AddWithUrl -> nav.navigate("add?url=${Uri.encode(launchLink.url)}")
                        is DeepLink.BuyList -> nav.navigate("buylist")
                        null -> Unit
                    }
                }
                // Share received while the app is already running.
                LaunchedEffect(sharedUrl) {
                    val url = sharedUrl ?: return@LaunchedEffect
                    sharedUrlState.value = null
                    nav.navigate("add?url=${Uri.encode(url)}")
                }

                NavHost(navController = nav, startDestination = startDestination) {
                    composable("home") {
                        PrimaryNavScaffold(nav) {
                        HomeScreen(
                            onAddProduct = { nav.navigate("add") },
                            onAddProductWithUrl = { url -> nav.navigate("add?url=${Uri.encode(url)}") },
                            onOpenProduct = { id -> nav.navigate("product/$id") },
                            onReselectPrice = { id -> nav.navigate("reselect/$id") },
                            onOpenSettings = { nav.navigate("settings") },
                            onOpenStats = { nav.navigate("stats") },
                            onOpenAlerts = { nav.navigate("alerts") },
                            onOpenBuyList = { nav.navigate("buylist") },
                        )
                        }
                    }
                    composable(
                        route = "add?url={url}",
                        arguments = listOf(
                            navArgument("url") {
                                type = NavType.StringType
                                nullable = true
                                defaultValue = null
                            },
                        ),
                    ) { entry ->
                        AddScreen(
                            initialUrl = entry.arguments?.getString("url"),
                            onScanBarcode = { nav.navigate("scan") },
                            onCancel = { nav.popBackStack() },
                            onProductSaved = { id -> nav.popBackStack(); nav.navigate("product/$id") },
                            onOpenDuplicateProduct = { id -> nav.popBackStack(); nav.navigate("product/$id") },
                        )
                    }
                    composable("scan") {
                        BarcodeScannerScreen(
                            onBack = { nav.popBackStack() },
                            onUrlScanned = { url ->
                                nav.navigate("add?url=${Uri.encode(url)}") {
                                    popUpTo("scan") { inclusive = true }
                                }
                            },
                            onShopSearch = { searchUrl ->
                                nav.navigate("add?url=${Uri.encode(searchUrl)}") {
                                    popUpTo("scan") { inclusive = true }
                                }
                            },
                        )
                    }
                    composable(
                        route = "reselect/{${Constants.RESELECT_PRODUCT_ID_ARG}}",
                        arguments = listOf(navArgument(Constants.RESELECT_PRODUCT_ID_ARG) { type = NavType.LongType }),
                    ) { entry ->
                        val id = entry.arguments?.getLong(Constants.RESELECT_PRODUCT_ID_ARG) ?: return@composable
                        AddScreen(
                            reselectProductId = id,
                            onCancel = { nav.popBackStack() },
                            onProductSaved = { saved -> nav.popBackStack(); nav.navigate("product/$saved") },
                            onOpenDuplicateProduct = { id -> nav.popBackStack(); nav.navigate("product/$id") },
                        )
                    }
                    composable(
                        route = "product/{id}",
                        arguments = listOf(navArgument("id") { type = NavType.LongType }),
                    ) { entry ->
                        val id = entry.arguments?.getLong("id") ?: return@composable
                        DetailScreen(
                            productId = id,
                            onBack = { nav.popBackStack() },
                            onReselectPrice = { pid -> nav.navigate("reselect/$pid") },
                            onOpenCrossShop = { pid -> nav.navigate("crossshop/$pid") },
                            onOpenSaleEvents = { nav.navigate("saleevents") },
                            onAddProduct = { nav.navigate("add") },
                        )
                    }
                    composable("settings") {
                        SettingsScreen(
                            onBack = { nav.popBackStack() },
                            onThemeChanged = { themeOverride = it },
                            onOpenStats = { nav.navigate("stats") },
                            onOpenWishlist = { nav.navigate("wishlist") },
                            onOpenAlerts = { nav.navigate("alerts") },
                            onOpenBuyList = { nav.navigate("buylist") },
                            onOpenSaleEvents = { nav.navigate("saleevents") },
                        )
                    }
                    composable("stats") {
                        PrimaryNavScaffold(nav) {
                        val repository = ProductRepository.getInstance(applicationContext)
                        val vm: StatsViewModel = viewModel(
                            factory = vmFactory { StatsViewModel(repository) },
                        )
                        StatsScreen(
                            viewModel = vm,
                            onBack = { nav.popBackStack() },
                            onAddProduct = { nav.navigate("add") },
                            onProductClick = { id -> nav.navigate("product/$id") },
                        )
                        }
                    }
                    composable("wishlist") {
                        PrimaryNavScaffold(nav) {
                        val repository = ProductRepository.getInstance(applicationContext)
                        val vm: WishlistViewModel = viewModel(
                            factory = vmFactory { WishlistViewModel(application, repository) },
                        )
                        WishlistScreen(
                            viewModel = vm,
                            onBack = { nav.popBackStack() },
                            onAddProduct = { nav.navigate("add") },
                            onProductClick = { id -> nav.navigate("product/$id") },
                        )
                        }
                    }
                    composable("alerts") {
                        PrimaryNavScaffold(nav) {
                        val repository = ProductRepository.getInstance(applicationContext)
                        val vm: AlertsViewModel = viewModel(
                            factory = vmFactory { AlertsViewModel(repository) },
                        )
                        AlertsScreen(
                            viewModel = vm,
                            onBack = { nav.popBackStack() },
                            onProductClick = { id -> nav.navigate("product/$id") },
                        )
                        }
                    }
                    composable("buylist") {
                        PrimaryNavScaffold(nav) {
                        val repository = ProductRepository.getInstance(applicationContext)
                        val vm: BuyListViewModel = viewModel(
                            factory = vmFactory { BuyListViewModel(repository) },
                        )
                        BuyListScreen(
                            viewModel = vm,
                            onBack = { nav.popBackStack() },
                            onViewProducts = { nav.popBackStack() },
                            onProductClick = { id -> nav.navigate("product/$id") },
                        )
                        }
                    }
                    composable("saleevents") {
                        val repository = ProductRepository.getInstance(applicationContext)
                        val vm: SaleEventsViewModel = viewModel(
                            factory = vmFactory { SaleEventsViewModel(application, repository) },
                        )
                        SaleEventsScreen(
                            viewModel = vm,
                            onBack = { nav.popBackStack() },
                        )
                    }
                    composable(
                        route = "crossshop/{productId}",
                        arguments = listOf(navArgument("productId") { type = NavType.LongType }),
                    ) { entry ->
                        val productId = entry.arguments?.getLong("productId") ?: return@composable
                        val repository = ProductRepository.getInstance(applicationContext)
                        val vm: CrossShopViewModel = viewModel(
                            factory = vmFactory { CrossShopViewModel(application, productId, repository) },
                        )
                        val productState = remember(productId) {
                            mutableStateOf<com.damdrop.app.data.Product?>(null)
                        }
                        LaunchedEffect(productId) {
                            productState.value = repository.getProduct(productId)
                        }
                        val product = productState.value
                        if (product != null) {
                            CrossShopScreen(
                                product = product,
                                viewModel = vm,
                                onBack = { nav.popBackStack() },
                                // Manual link = add the competitor link as a
                                // tracked product; the next search matches it.
                                onManualLink = { nav.navigate("add") },
                            )
                        }
                    }
                    composable("onboarding") {
                        OnboardingScreen(
                            onFinish = {
                                nav.navigate("home") {
                                    popUpTo("onboarding") { inclusive = true }
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val pid = intent.getLongExtra(Constants.EXTRA_PRODUCT_ID, -1L)
        val add = intent.getBooleanExtra(Constants.EXTRA_OPEN_ADD, false)
        val buyList = intent.getBooleanExtra(Constants.EXTRA_OPEN_BUY_LIST, false)
        if (pid > 0L || add || buyList) {
            // Widget / notification tap: v1 behaviour (recreate applies it).
            recreate()
            return
        }
        // Share received while running: navigate without recreating.
        val shared = extractSharedUrl(intent)
        if (shared != null) sharedUrlState.value = shared
    }

    private fun parseDeepLink(intent: Intent?): DeepLink? {
        if (intent == null) return null
        val pid = intent.getLongExtra(Constants.EXTRA_PRODUCT_ID, -1L)
        if (pid > 0L) return DeepLink.Product(pid)
        if (intent.getBooleanExtra(Constants.EXTRA_OPEN_ADD, false)) return DeepLink.Add
        if (intent.getBooleanExtra(Constants.EXTRA_OPEN_BUY_LIST, false)) return DeepLink.BuyList
        val shared = extractSharedUrl(intent)
        if (shared != null) return DeepLink.AddWithUrl(shared)
        return null
    }

    /**
     * The URL from a share intent. ACTION_SEND text may carry surrounding
     * words — the first http(s) URL wins. ACTION_VIEW carries the URL in
     * the intent data. Non-product URLs are returned as-is; Add validates
     * them (isProductUrl) before opening the page.
     */
    private fun extractSharedUrl(intent: Intent): String? {
        return when (intent.action) {
            Intent.ACTION_SEND -> {
                if (intent.type?.startsWith("text/") != true) return null
                val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
                if (text.isEmpty()) return null
                URL_REGEX.find(text)?.value?.trimEnd('.', ',', ')', ']', '!', '?')
                    ?: text.takeIf { it.startsWith("http://") || it.startsWith("https://") }
            }
            Intent.ACTION_VIEW -> {
                val data = intent.dataString?.trim().orEmpty()
                data.takeIf { it.startsWith("http://") || it.startsWith("https://") }
            }
            else -> null
        }
    }

    private sealed interface DeepLink {
        data class Product(val id: Long) : DeepLink
        data object Add : DeepLink
        data class AddWithUrl(val url: String) : DeepLink
        data object BuyList : DeepLink
    }

    companion object {
        private val URL_REGEX = Regex("https?://\\S+")
    }
}

/**
 * Persistent bottom nav (v4 demo §2) on the five primary screens. Content is
 * padded above the bar so nothing is ever hidden; tapping the current tab
 * re-navigates with launchSingleTop which also scrolls its content to top.
 */
@Composable
private fun PrimaryNavScaffold(nav: NavHostController, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().padding(bottom = 80.dp)) { content() }
        Box(Modifier.fillMaxWidth().align(Alignment.BottomCenter)) {
            DamDropBottomNav(
                currentRoute = nav.currentBackStackEntry?.destination?.route ?: "home",
                onNavigate = { route ->
                    val alreadySelected = nav.currentBackStackEntry?.destination?.route == route
                    nav.navigate(route) {
                        // Re-selecting the current tab recreates the destination,
                        // which scrolls its content back to the top.
                        if (alreadySelected) popUpTo(route) { inclusive = true }
                        else popUpTo("home") { inclusive = false }
                        launchSingleTop = true
                    }
                },
            )
        }
    }
}

/** Factory for ViewModels that take the repository (or Application + repository). */
private fun <T : ViewModel> vmFactory(create: () -> T): ViewModelProvider.Factory =
    object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <M : ViewModel> create(modelClass: Class<M>): M = create() as M
    }
