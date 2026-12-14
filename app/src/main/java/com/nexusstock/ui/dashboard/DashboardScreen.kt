package com.nexusstock.ui.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nexusstock.data.model.Product
import com.nexusstock.ui.AppViewModelProvider
import com.nexusstock.ui.components.AdaptiveNumberText
import com.nexusstock.ui.components.NexusCard
import com.nexusstock.ui.components.formatCompact
import com.nexusstock.ui.components.formatCompactCurrency
import com.nexusstock.ui.components.formatCurrency
import com.nexusstock.ui.components.formatCurrencyNoCents
import com.nexusstock.ui.components.formatFull
import com.nexusstock.ui.theme.NexusWarning

@Composable
fun DashboardScreen(
    onOpenNexus: () -> Unit,
    onOpenProduct: (productId: Long) -> Unit,
    viewModel: DashboardViewModel = viewModel(factory = AppViewModelProvider.Factory)
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    // El resumen queda fijo arriba; solo la lista de reposición hace scroll.
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 20.dp, top = 20.dp, end = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column {
            Text(
                "NexusStock",
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                "Resumen de tu inventario",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatCard("Productos", state.totalProducts.toString(), Modifier.weight(1f))
            StatCard("Unidades", formatFull(state.totalUnits), Modifier.weight(1f), compactValue = formatCompact(state.totalUnits))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatCard(
                "Valor",
                formatCurrency(state.totalValue),
                Modifier.weight(1f),
                intermediateValue = formatCurrencyNoCents(state.totalValue),
                compactValue = formatCompactCurrency(state.totalValue)
            )
            StatCard("Stock bajo", state.lowStock.size.toString(), Modifier.weight(1f), highlight = state.lowStock.isNotEmpty())
        }
        NexusCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.AutoAwesome, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                Column(Modifier.padding(start = 12.dp).weight(1f)) {
                    Text("Nexus", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Gestiona tu inventario hablando",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Button(onClick = onOpenNexus, shape = RoundedCornerShape(12.dp)) { Text("Abrir") }
            }
        }
        if (state.lowStock.isNotEmpty()) {
            Text(
                "Necesitan reposición",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier
                    .padding(top = 8.dp)
                    .semantics { heading() }
            )
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(state.lowStock, key = { it.id }) { product ->
                    LowStockCard(product = product, onClick = { onOpenProduct(product.id) })
                }
            }
        }
    }
}

/** Producto por debajo del mínimo. Al pulsarlo se abre su editor en Inventario. */
@Composable
private fun LowStockCard(product: Product, onClick: () -> Unit) {
    NexusCard(
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                contentDescription =
                    "${product.name}: ${product.quantity} de ${product.minStock} unidades mínimas. Editar en Inventario"
            },
        onClick = onClick
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(product.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Text("${product.quantity} / ${product.minStock}", color = NexusWarning)
            Icon(
                Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp)
            )
        }
    }
}

@Composable
private fun StatCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    highlight: Boolean = false,
    compactValue: String = value,
    intermediateValue: String? = null
) {
    NexusCard(modifier) {
        Text(label.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        AdaptiveNumberText(
            full = value,
            compact = compactValue,
            intermediate = intermediateValue,
            style = MaterialTheme.typography.titleLarge,
            color = if (highlight) NexusWarning else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = "$label: $value" }
        )
    }
}
