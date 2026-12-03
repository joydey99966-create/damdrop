package com.damdrop.app.ui.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AddLink
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.damdrop.app.Prefs
import com.damdrop.app.R
import kotlinx.coroutines.launch

/**
 * Onboarding (integration prompt §4): 3 slides on first run.
 *
 * Slide 1 — what the app does (track any product's price).
 * Slide 2 — add a product (paste a link, tap the price).
 * Slide 3 — get alerts (drop / rise / target price).
 *
 * Skip is always available; Next moves through the slides; the last
 * slide shows Get Started, which marks onboarding done and calls
 * [onFinish].
 *
 * ASSUMPTIONS (verify at merge):
 * - Prefs is an object with fun setOnboardingDone(context: Context, done: Boolean)
 *   (Phase B added the onboardingDone getter/setter pair; exact names
 *   to be confirmed against the real Prefs).
 */
private data class OnboardingSlide(
    val icon: ImageVector,
    val titleRes: Int,
    val bodyRes: Int,
)

@Composable
fun OnboardingScreen(
    onFinish: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val slides = listOf(
        OnboardingSlide(
            icon = Icons.Filled.AccountBalanceWallet,
            titleRes = R.string.onboard_slide1_title,
            bodyRes = R.string.onboard_slide1_body,
        ),
        OnboardingSlide(
            icon = Icons.Filled.AddLink,
            titleRes = R.string.onboard_slide2_title,
            bodyRes = R.string.onboard_slide2_body,
        ),
        OnboardingSlide(
            icon = Icons.Filled.Notifications,
            titleRes = R.string.onboard_slide3_title,
            bodyRes = R.string.onboard_slide3_body,
        ),
    )
    val pagerState = rememberPagerState(pageCount = { slides.size })

    fun finish() {
        runCatching { Prefs.setOnboardingDone(context, true) }
        onFinish()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(onClick = { finish() }) {
                Text(stringResource(R.string.onboard_skip))
            }
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) { page ->
            val slide = slides[page]
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = slide.icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(32.dp),
                )
                Text(
                    text = stringResource(slide.titleRes),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = stringResource(slide.bodyRes),
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Page dots.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
        ) {
            for (i in slides.indices) {
                Box(
                    modifier = Modifier.padding(4.dp),
                ) {
                    Text(
                        text = if (i == pagerState.currentPage) "●" else "○",
                        color = if (i == pagerState.currentPage) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(16.dp))

        Button(
            onClick = {
                if (pagerState.currentPage == slides.lastIndex) {
                    finish()
                } else {
                    scope.launch {
                        pagerState.animateScrollToPage(pagerState.currentPage + 1)
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                if (pagerState.currentPage == slides.lastIndex) {
                    stringResource(R.string.onboard_get_started)
                } else {
                    stringResource(R.string.onboard_next)
                },
            )
        }
    }
}
