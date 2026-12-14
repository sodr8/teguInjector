package com.lambda.teguinjector.ui.support

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.lambda.teguinjector.ui.component.DetailScaffold
import com.lambda.teguinjector.ui.component.Tile
import com.lambda.teguinjector.ui.component.TileLeading
import com.lambda.teguinjector.ui.component.TileText
import com.lambda.teguinjector.ui.component.readableGutter
import com.lambda.teguinjector.ui.component.tileGroup
import com.lambda.teguinjector.ui.theme.AppText
import com.lambda.teguinjector.ui.util.topEdgeFade
import com.lambda.teguinjector.ui.util.verticalScrollbar

private val ScrollbarGutter = 12.dp

private data class BundledLibrary(
    val name: String,
    val detail: String,
)

private val BundledLibraries =
    listOf(
        BundledLibrary("libxposed API & Service (102.0.0)", "Apache License 2.0"),
        BundledLibrary("Jetpack Compose & Material 3 Expressive", "Apache License 2.0"),
        BundledLibrary("AndroidX Navigation 3", "Apache License 2.0"),
        BundledLibrary("AndroidX Lifecycle & Core KTX", "Apache License 2.0"),
        BundledLibrary("libsu (com.github.topjohnwu.libsu)", "Apache License 2.0"),
        BundledLibrary("Kotlin Coroutines & Serialization", "Apache License 2.0"),
        BundledLibrary("HiddenApiBypass (org.lsposed.hiddenapibypass)", "Apache License 2.0"),
    )

@Composable
fun LicensesScreen(onBack: () -> Unit) {
    val listState = rememberLazyListState()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    DetailScaffold(
        title = stringResource(R.string.licenses),
        subtitle = { stringResource(R.string.licenses_summary) },
        onBack = onBack,
        contentPadding = PaddingValues(0.dp),
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScrollbar(listState)
                    .topEdgeFade(listState),
            contentPadding =
                PaddingValues(
                    start = readableGutter(),
                    end = readableGutter() + ScrollbarGutter,
                    top = 8.dp,
                    bottom = navBottom + 24.dp,
                ),
        ) {
            tileGroup(BundledLibraries, key = { it.name }) { library, shape ->
                Tile(shape = shape) {
                    TileLeading(Icons.Outlined.Description)
                    TileText(
                        title = library.name,
                        supporting = library.detail,
                        supportingStyle = AppText.meta,
                    )
                }
            }
        }
    }
}
