package com.seenly.app.ui.recommendations

import androidx.compose.runtime.Composable
import com.seenly.app.ui.components.ProviderTitleSheet

/** Preview of a suggestion. Suggestions are never titles that are already in the library. */
@Composable
fun RecommendationDetailsSheet(
    state: RecommendationDeckUiState,
    onDismiss: () -> Unit,
    onAdd: () -> Unit,
    onDismissError: () -> Unit,
) {
    ProviderTitleSheet(
        item = state.selectedCard ?: return,
        details = state.selectedDetails,
        loading = state.selectedLoading,
        busy = state.busy,
        error = state.selectedError,
        libraryId = null,
        onAdd = onAdd,
        onOpenInLibrary = {},
        onDismissError = onDismissError,
        onDismiss = onDismiss,
    )
}
