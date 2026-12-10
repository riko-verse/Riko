package com.rikodev.business.book.android.feature.ai_gateway

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.rikodev.business.book.android.R
import com.rikodev.business.book.android.app.navigation.PhasePlaceholder

@Composable
fun AiGatewayScreen() {
    PhasePlaceholder(
        title = stringResource(R.string.ai_title),
        body = stringResource(R.string.ai_phase_body),
        phase = stringResource(R.string.ai_phase_badge),
    )
}
