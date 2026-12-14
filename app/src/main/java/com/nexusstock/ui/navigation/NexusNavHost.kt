package com.nexusstock.ui.navigation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.nexusstock.data.model.Product
import com.nexusstock.ui.chat.ChatScreen
import com.nexusstock.ui.components.GridBackground
import com.nexusstock.ui.dashboard.DashboardScreen
import com.nexusstock.ui.inventory.InventoryScreen
import com.nexusstock.ui.inventory.NO_PRODUCT
import com.nexusstock.ui.inventory.PRODUCT_ID_ARG

enum class Screen(val route: String, val label: String, val icon: ImageVector) {
    Dashboard("dashboard", "Inicio", Icons.Outlined.Dashboard),
    Inventory("inventory", "Inventario", Icons.Outlined.Inventory2),
    Nexus("nexus", "Nexus", Icons.Outlined.AutoAwesome);

    /** Ruta de Inventario que abre directamente el editor del producto indicado. */
    fun productRoute(productId: Long) = "$route?$PRODUCT_ID_ARG=$productId"
}

@Composable
fun NexusApp(navController: NavHostController = rememberNavController()) {
    val backStack by navController.currentBackStackEntryAsState()
    // Se quitan los argumentos (?productId=...) para comparar con la ruta de cada pestaña.
    val currentRoute = backStack?.destination?.route?.substringBefore('?')
    // Producto que el inventario quiere abrir en el chat; Nexus lo recoge al mostrarse.
    var productForChat by remember { mutableStateOf<Product?>(null) }

    fun navigate(screen: Screen) = navController.navigate(screen.route) {
        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }

    Scaffold(
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        bottomBar = {
            Column {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                NavigationBar(containerColor = MaterialTheme.colorScheme.background, tonalElevation = 0.dp) {
                    Screen.entries.forEach { screen ->
                        NavigationBarItem(
                            selected = currentRoute == screen.route,
                            onClick = { navigate(screen) },
                            icon = { Icon(screen.icon, contentDescription = screen.label) },
                            label = { Text(screen.label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        )
                    }
                }
            }
        }
    ) { padding ->
        GridBackground {
            NavHost(
                navController = navController,
                startDestination = Screen.Dashboard.route,
                // Consumir los insets del Scaffold evita que imePadding() vuelva a sumar la barra inferior.
                modifier = Modifier.padding(padding).consumeWindowInsets(padding)
            ) {
                composable(Screen.Dashboard.route) {
                    DashboardScreen(
                        onOpenNexus = { navigate(Screen.Nexus) },
                        onOpenProduct = { productId ->
                            // Sin restoreState: se crea una entrada nueva de Inventario con el id del producto.
                            navController.navigate(Screen.Inventory.productRoute(productId)) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                            }
                        }
                    )
                }
                composable(
                    route = "${Screen.Inventory.route}?$PRODUCT_ID_ARG={$PRODUCT_ID_ARG}",
                    arguments = listOf(
                        navArgument(PRODUCT_ID_ARG) {
                            type = NavType.LongType
                            defaultValue = NO_PRODUCT
                        }
                    )
                ) {
                    InventoryScreen(onOpenInChat = { product ->
                        productForChat = product
                        navigate(Screen.Nexus)
                    })
                }
                composable(Screen.Nexus.route) {
                    ChatScreen(product = productForChat, onProductConsumed = { productForChat = null })
                }
            }
        }
    }
}
