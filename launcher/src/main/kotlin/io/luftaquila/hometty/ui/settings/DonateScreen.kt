package io.luftaquila.hometty.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.luftaquila.hometty.resources.R as TextR
import io.luftaquila.hometty.ui.Header
import io.luftaquila.hometty.ui.HomeViewModel

@Composable
fun DonateScreen(model: HomeViewModel) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize()) {
        Header(context.getString(TextR.string.donate_title), model::back)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
            Text(
                context.getString(TextR.string.donate_headline),
                Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp),
                style = MaterialTheme.typography.headlineSmall,
            )
            Text(
                context.getString(TextR.string.donate_desc),
                Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 8.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            StoreDonations()
            SectionLabel("GitHub")
            SettingsLink("GitHub Sponsors", "github.com/sponsors/luftaquila") {
                model.device.open("https://github.com/sponsors/luftaquila")
            }
        }
    }
}
