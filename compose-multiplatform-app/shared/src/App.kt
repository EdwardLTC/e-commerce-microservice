package edward.ecommerce.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeContentPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import edward.ecommerce.app.core.session.SessionManager
import edward.ecommerce.app.core.storage.InMemoryTokenStore
import edward.ecommerce.app.core.storage.SecureTokenStore
import edward.ecommerce.app.core.ui.EcommerceTheme
import edward.ecommerce.app.core.ui.LoadingPanel
import edward.ecommerce.app.core.ui.spacing
import edward.ecommerce.app.data.local.LocalCartRepository
import edward.ecommerce.app.data.remote.GatewayHttpClient
import edward.ecommerce.app.data.repository.RemoteAccountRepository
import edward.ecommerce.app.data.repository.RemoteCatalogRepository
import edward.ecommerce.app.data.repository.RemoteOrderRepository
import edward.ecommerce.app.domain.repository.CartLocalDataSource
import edward.ecommerce.app.domain.repository.InMemoryCartDataSource
import edward.ecommerce.app.domain.usecase.AddCartItemUseCase
import edward.ecommerce.app.domain.usecase.FindOrderInHistoryUseCase
import edward.ecommerce.app.domain.usecase.GetCartUseCase
import edward.ecommerce.app.domain.usecase.GetOrdersUseCase
import edward.ecommerce.app.domain.usecase.LoadCurrentProfileUseCase
import edward.ecommerce.app.domain.usecase.LoginUseCase
import edward.ecommerce.app.domain.usecase.LogoutUseCase
import edward.ecommerce.app.domain.usecase.RemoveCartItemUseCase
import edward.ecommerce.app.domain.usecase.RegisterAccountUseCase
import edward.ecommerce.app.domain.usecase.SubmitCheckoutUseCase
import edward.ecommerce.app.domain.usecase.UpdateCartQuantityUseCase
import edward.ecommerce.app.presentation.account.AccountScreen
import edward.ecommerce.app.presentation.auth.AccountViewModel
import edward.ecommerce.app.presentation.auth.AuthScreen
import edward.ecommerce.app.presentation.cart.CartScreen
import edward.ecommerce.app.presentation.cart.CartViewModel
import edward.ecommerce.app.presentation.catalog.CatalogScreen
import edward.ecommerce.app.presentation.catalog.ProductDetailsScreen
import edward.ecommerce.app.presentation.orders.OrderDetailsScreen
import edward.ecommerce.app.presentation.orders.OrderDetailsViewModel
import edward.ecommerce.app.presentation.orders.OrderHistoryScreen
import edward.ecommerce.app.presentation.orders.OrderHistoryViewModel

private enum class ShopperDestination(val route: String, val label: String) {
    SignIn("sign-in", "Sign in"),
    Catalog("catalog", "Catalog"),
    Cart("cart", "Cart"),
    Account("account", "Account"),
    Orders("orders", "Orders"),
}

@Composable
fun App(tokenStore: SecureTokenStore, cartDataSource: CartLocalDataSource) {
    EcommerceTheme {
        val navController = rememberNavController()
        val backStackEntry = navController.currentBackStackEntryAsState()
        val currentRoute = backStackEntry.value?.destination?.route
        val sessionManager = remember(tokenStore) { SessionManager(tokenStore) }
        val gateway = remember(sessionManager) { GatewayHttpClient(sessionManager) }
        val accountRepository = remember(gateway, sessionManager) {
            RemoteAccountRepository(gateway, sessionManager)
        }
        val catalogRepository = remember(gateway) { RemoteCatalogRepository(gateway) }
        val cartRepository = remember(cartDataSource) { LocalCartRepository(cartDataSource) }
        val orderRepository = remember(gateway) { RemoteOrderRepository(gateway) }
        val accountViewModel: AccountViewModel = viewModel {
            AccountViewModel(
                registerAccount = RegisterAccountUseCase(accountRepository),
                login = LoginUseCase(accountRepository),
                loadCurrentProfile = LoadCurrentProfileUseCase(accountRepository),
                logoutAccount = LogoutUseCase(accountRepository),
            )
        }
        val accountState by accountViewModel.state.collectAsStateWithLifecycle()
        val cartViewModel: CartViewModel = viewModel {
            CartViewModel(
                getCart = GetCartUseCase(cartRepository),
                addCartItem = AddCartItemUseCase(cartRepository),
                updateCartQuantity = UpdateCartQuantityUseCase(cartRepository),
                removeCartItem = RemoveCartItemUseCase(cartRepository),
                submitCheckout = SubmitCheckoutUseCase(cartRepository, orderRepository),
            )
        }
        val cartState by cartViewModel.state.collectAsStateWithLifecycle()
        val orderHistoryViewModel: OrderHistoryViewModel = viewModel {
            OrderHistoryViewModel(GetOrdersUseCase(orderRepository))
        }
        val orderHistoryState by orderHistoryViewModel.state.collectAsStateWithLifecycle()

        LaunchedEffect(accountState.profile?.id) {
            orderHistoryViewModel.clear()
        }

        LaunchedEffect(accountState.isCheckingSession, accountState.profile, currentRoute) {
            if (accountState.isCheckingSession) return@LaunchedEffect
            if (accountState.profile != null && currentRoute == ShopperDestination.SignIn.route) {
                navController.navigate(ShopperDestination.Catalog.route) {
                    popUpTo(ShopperDestination.SignIn.route) { inclusive = true }
                    launchSingleTop = true
                }
            } else if (accountState.profile == null && currentRoute != null &&
                currentRoute != ShopperDestination.SignIn.route
            ) {
                navController.navigate(ShopperDestination.SignIn.route) {
                    popUpTo(navController.graph.id) { inclusive = true }
                    launchSingleTop = true
                }
            }
        }

        Scaffold(
            modifier = Modifier.safeContentPadding(),
            bottomBar = {
                if (accountState.profile != null && currentRoute != ShopperDestination.SignIn.route) {
                    NavigationBar {
                        listOf(
                            ShopperDestination.Catalog,
                            ShopperDestination.Cart,
                            ShopperDestination.Account,
                            ShopperDestination.Orders,
                        ).forEach { destination ->
                            NavigationBarItem(
                                selected = currentRoute == destination.route,
                                onClick = { navController.navigate(destination.route) { launchSingleTop = true } },
                                icon = { Text(destination.label.take(1)) },
                                label = { Text(destination.label) },
                            )
                        }
                    }
                }
            },
        ) { contentPadding ->
            NavHost(
                navController = navController,
                startDestination = ShopperDestination.SignIn.route,
                modifier = Modifier.padding(contentPadding),
            ) {
                composable(ShopperDestination.SignIn.route) {
                    AuthScreen(
                        state = accountState,
                        onSignIn = accountViewModel::signIn,
                        onRegister = accountViewModel::register,
                        onRetrySession = accountViewModel::restoreSession,
                    )
                }
                composable(ShopperDestination.Catalog.route) {
                    if (accountState.profile != null) {
                        CatalogScreen(catalogRepository) { productId ->
                            navController.navigate("product/$productId")
                        }
                    } else {
                        LoadingPanel("Checking your account", Modifier.fillMaxSize())
                    }
                }
                composable("product/{productId}") { entry ->
                    val productId = entry.arguments?.getString("productId")
                    if (accountState.profile != null && productId != null) {
                        ProductDetailsScreen(
                            productId = productId,
                            repository = catalogRepository,
                            cartState = cartState,
                            onAddToCart = cartViewModel::add,
                            onBack = navController::popBackStack,
                        )
                    } else {
                        LoadingPanel("Checking your account", Modifier.fillMaxSize())
                    }
                }
                composable(ShopperDestination.Account.route) {
                    if (accountState.profile != null) {
                        AccountScreen(
                            state = accountState,
                            onSignOut = accountViewModel::signOut,
                            onRetry = accountViewModel::restoreSession,
                        )
                    } else {
                        LoadingPanel("Checking your account", Modifier.fillMaxSize())
                    }
                }
                composable(ShopperDestination.Cart.route) {
                    if (accountState.profile != null) CartScreen(cartViewModel)
                }
                composable(ShopperDestination.Orders.route) {
                    if (accountState.profile != null) {
                        OrderHistoryScreen(orderHistoryViewModel) { orderId ->
                            navController.navigate("order-details/$orderId")
                        }
                    }
                }
                composable("order-details/{orderId}") { entry ->
                    val orderId = entry.arguments?.getString("orderId")
                    if (accountState.profile != null && orderId != null) {
                        val orderDetailsViewModel: OrderDetailsViewModel = viewModel(key = orderId) {
                            OrderDetailsViewModel(orderId, FindOrderInHistoryUseCase())
                        }
                        OrderDetailsScreen(
                            viewModel = orderDetailsViewModel,
                            orders = orderHistoryState.orders,
                            onBack = navController::popBackStack,
                        )
                    } else {
                        LoadingPanel("Checking your account", Modifier.fillMaxSize())
                    }
                }
            }
        }
    }
}

@Composable
private fun FoundationScreen(title: String) {
    Column(
        modifier = Modifier.fillMaxSize().padding(MaterialTheme.spacing.large),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("E-commerce", style = MaterialTheme.typography.headlineMedium)
        Text(title, style = MaterialTheme.typography.titleLarge)
    }
}

@Preview
@Composable
private fun AppPreview() {
    App(InMemoryTokenStore(), InMemoryCartDataSource())
}

