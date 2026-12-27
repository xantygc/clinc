package com.xantygc.gastos.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.xantygc.gastos.R
import com.xantygc.gastos.ui.theme.GastosTheme

/** Inicio provisional: solo demuestra que las capas están conectadas. */
@Composable
fun HomeScreen(state: HomeUiState) {
    Scaffold { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.displaySmall)
            when (state) {
                HomeUiState.Loading -> Unit
                HomeUiState.Settled -> Text(stringResource(R.string.home_settled))
                HomeUiState.Unsettled -> Text(stringResource(R.string.home_unsettled))
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun HomeScreenPreview() {
    GastosTheme { HomeScreen(HomeUiState.Settled) }
}
