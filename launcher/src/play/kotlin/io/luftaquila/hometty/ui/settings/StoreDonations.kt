package io.luftaquila.hometty.ui.settings

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.widget.Toast
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import io.luftaquila.hometty.R
import io.luftaquila.hometty.platform.Products
import io.luftaquila.hometty.platform.Purchases

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface BillingEntryPoint {
    fun purchases(): Purchases
}

@Composable
internal fun StoreDonations() {
    val context = LocalContext.current
    val purchases = remember(context) {
        EntryPointAccessors.fromApplication(context, BillingEntryPoint::class.java).purchases()
    }
    val prices by purchases.prices.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { purchases.start() }
    LaunchedEffect(Unit) {
        purchases.events.collect { event ->
            val message =
                when (event) {
                    Purchases.Event.Thanks -> R.string.donate_thanks
                    Purchases.Event.Failed -> R.string.purchase_failed
                }
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }
    fun donate(productId: String) {
        val activity = context.activity() ?: return
        if (!purchases.launch(activity, productId))
            Toast.makeText(context, R.string.purchase_unavailable, Toast.LENGTH_LONG).show()
    }

    val options =
        listOf(
            R.string.donate_small to Products.DONATIONS[0],
            R.string.donate_medium to Products.DONATIONS[1],
            R.string.donate_large to Products.DONATIONS[2],
        )
    SectionLabel("Google Play")
    options.forEach { (label, id) ->
        val price = prices[id]
        PreferenceRow(
            context.getString(label),
            onClick = { donate(id) },
            trailing = {
                if (price != null)
                    Text(
                        price,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
            },
        )
    }
}

private fun Context.activity(): Activity? {
    var context: Context? = this
    while (context is ContextWrapper) {
        if (context is Activity) return context
        context = context.baseContext
    }
    return null
}
